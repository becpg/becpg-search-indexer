#!/usr/bin/env python3
"""Computes the vectors of the entities of the POC index through the embedding endpoint and writes them as the indexer
does (L2-normalised, partial update, emb_model and emb_hash).

usage: backfill.py base|rich [types=bcpg:rawMaterial,...]
  base -> field emb_base (L7 default text), rich -> field emb (enriched text)
"""
import hashlib
import json
import math
import os
import sys
import time
import urllib.request

from oslib import call, scroll
from textlib import ENC, base_text, references, rich_text

OS = os.environ.get("OS_URL", "http://localhost:9204")
EMBED = os.environ.get("EMBED_URL", "http://localhost:8097/internal/ai/embed")
TOKEN = os.environ.get("EMBED_TOKEN", "poc-token")
INDEX = "becpg"
VARIANT = sys.argv[1] if len(sys.argv) > 1 and __name__ == "__main__" else "rich"
TYPES = (sys.argv[2] if len(sys.argv) > 2 else "bcpg:rawMaterial,bcpg:finishedProduct,bcpg:semiFinishedProduct,"
         "bcpg:packagingMaterial,bcpg:supplier").split(",")
FIELD = {"base": "emb_base", "rich": "emb"}.get(VARIANT, "emb")
BATCH = 32


def knn_field():
    return {"type": "knn_vector", "dimension": 768, "method": {
        "name": "hnsw", "engine": "faiss", "space_type": "innerproduct",
        "parameters": {"m": 16, "ef_construction": 128, "encoder": {"name": "sq", "parameters": {"type": "fp16"}}}}}


def embed(texts, kind="document"):
    body = json.dumps({"texts": texts, "kind": kind}).encode()
    req = urllib.request.Request(EMBED, body, {"content-type": "application/json", "Authorization": TOKEN})
    with urllib.request.urlopen(req, timeout=600) as r:
        return json.load(r)


def normalise(v):
    n = math.sqrt(sum(x * x for x in v))
    return [x / n for x in v] if n else None


def mget(ids, fields):
    if not ids:
        return {}
    res = call(OS, "POST", f"/{INDEX}/_mget", {"docs": [{"_id": i, "_source": fields} for i in ids]})
    return {d["_id"]: d["_source"] for d in res["docs"] if d.get("found")}


def resolve_targets(sources):
    ids = set().union(*(references(s) for s in sources)) if sources else set()
    label_fields = [ENC(f) for f in ("bcpg:legalName", "bcpg:charactName", "bcpg:lkvValue", "bcpg:lvValue", "cm:title",
                                     "cm:name", "cm:description", "bcpg:ingTypeV2")]
    targets = {}
    ids = list(ids)
    for i in range(0, len(ids), 500):
        targets.update(mget(ids[i:i + 500], label_fields))
    # second hop: technological function of the ingredients
    functions = {t.get(ENC("bcpg:ingTypeV2")) for t in targets.values() if isinstance(t.get(ENC("bcpg:ingTypeV2")), str)}
    function_docs = mget(functions, label_fields)
    from textlib import label
    for t in targets.values():
        f = t.get(ENC("bcpg:ingTypeV2"))
        if isinstance(f, str) and label(function_docs.get(f)) not in (None, "/"):
            t["_function"] = label(function_docs.get(f))
    return targets


def main():
    call(OS, "PUT", f"/{INDEX}/_mapping", {"properties": {
        FIELD: knn_field(), FIELD + "_model": {"type": "keyword"}, FIELD + "_hash": {"type": "keyword", "index": False},
        FIELD + "_text": {"type": "keyword", "index": False}}})

    query = {"bool": {"filter": [{"terms": {"TYPE": TYPES}}]}}
    if os.environ.get("ONLY_USED") == "1":
        # only the characteristics used by the raw materials (ingredient lists), not yet vectorised
        used = set()
        for hit in scroll(OS, INDEX, {"term": {"TYPE": "bcpg:rawMaterial"}}, source=["dl_ingList"]):
            used.update(references(hit["_source"]))
        query["bool"]["filter"].append({"ids": {"values": sorted(used)}})
        query["bool"]["must_not"] = [{"exists": {"field": FIELD}}]
    docs = list(scroll(OS, INDEX, query))
    print(len(docs), "entities", file=sys.stderr)
    started, written, chars, empty = time.time(), 0, 0, 0
    for i in range(0, len(docs), BATCH):
        chunk = docs[i:i + BATCH]
        sources = [d["_source"] for d in chunk]
        targets = resolve_targets(sources) if VARIANT == "rich" else {}
        pending = []
        for d in chunk:
            text = rich_text(d["_source"], targets) if VARIANT == "rich" else base_text(d["_source"])
            if text:
                pending.append((d["_id"], text))
            else:
                empty += 1
        if not pending:
            continue
        answer = embed([t for _, t in pending])
        lines = []
        for (doc_id, text), vector in zip(pending, answer["vectors"]):
            unit = normalise(vector)
            if unit is None:
                continue
            lines.append(json.dumps({"update": {"_index": INDEX, "_id": doc_id}}))
            lines.append(json.dumps({"doc": {FIELD: unit, FIELD + "_model": answer["model"],
                                             FIELD + "_hash": hashlib.sha256(text.encode()).hexdigest(), FIELD + "_text": text}}))
            chars += len(text)
        res = call(OS, "POST", "/_bulk", "\n".join(lines) + "\n", ndjson=True)
        assert not res["errors"]
        written += len(lines) // 2
    elapsed = time.time() - started
    call(OS, "POST", f"/{INDEX}/_refresh")
    print(json.dumps({"variant": VARIANT, "written": written, "empty": empty, "seconds": round(elapsed, 1),
                      "per_second": round(written / elapsed, 1), "avg_chars": round(chars / max(written, 1))}))


if __name__ == "__main__":
    main()
