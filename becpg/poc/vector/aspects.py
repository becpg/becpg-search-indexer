#!/usr/bin/env python3
"""Nested aspect vectors: splits the enriched text of each raw material into aspects (identity, composition, claims),
writes emb_aspects [{aspect, emb}] and checks how a nested k-NN behaves with the parent filters (type, alive) and an
aspect filter.

usage: aspects.py write | aspects.py query "<text>" [aspect]
"""
import json
import math
import sys

from oslib import call, scroll
from backfill import embed, normalise
from textlib import ENC

OS = "http://localhost:9204"
ASPECTS = {"identity": ("name:", "title:", "legalName:", "pluralLegalName:", "code:", "erpCode:", "description:",
                        "productComments:", "family:", "subfamily:", "suppliers:", "origin:"),
           "composition": ("ingredients:", "ingredient functions:"),
           "claims": ("claims:",)}
FILTER = [{"term": {"TYPE": "bcpg:rawMaterial"}}, {"term": {"ALIVE": True}}]


def split(text):
    parts = {}
    for line in text.splitlines():
        for aspect, prefixes in ASPECTS.items():
            if line.startswith(prefixes):
                parts.setdefault(aspect, []).append(line)
    return {a: "\n".join(l) for a, l in parts.items()}


if sys.argv[1] == "write":
    call(OS, "PUT", "/becpg/_mapping", {"properties": {"emb_aspects": {"type": "nested", "properties": {
        "aspect": {"type": "keyword"},
        "emb": {"type": "knn_vector", "dimension": 768, "method": {"name": "hnsw", "engine": "faiss",
                "space_type": "innerproduct", "parameters": {"m": 16, "ef_construction": 128,
                "encoder": {"name": "sq", "parameters": {"type": "fp16"}}}}}}}}})
    docs = list(scroll(OS, "becpg", {"bool": {"filter": FILTER}}, source=["emb_text"]))
    for i in range(0, len(docs), 16):
        chunk = [(d["_id"], split(d["_source"].get("emb_text") or "")) for d in docs[i:i + 16]]
        texts = [(doc_id, a, t) for doc_id, parts in chunk for a, t in parts.items()]
        if not texts:
            continue
        vectors = []
        for j in range(0, len(texts), 64):
            vectors += embed([t for _, _, t in texts[j:j + 64]])["vectors"]
        by_doc = {}
        for (doc_id, aspect, _), v in zip(texts, vectors):
            by_doc.setdefault(doc_id, []).append({"aspect": aspect, "emb": normalise(v)})
        lines = []
        for doc_id, items in by_doc.items():
            lines += [json.dumps({"update": {"_index": "becpg", "_id": doc_id}}), json.dumps({"doc": {"emb_aspects": items}})]
        res = call(OS, "POST", "/_bulk", "\n".join(lines) + "\n", ndjson=True)
        assert not res["errors"], res["items"][0]
    call(OS, "POST", "/becpg/_refresh")
    print("written", len(docs))
else:
    text = sys.argv[2]
    aspect = sys.argv[3] if len(sys.argv) > 3 else None
    mode = sys.argv[4] if len(sys.argv) > 4 else "outer"
    sys.argv = sys.argv[:1]
    from compare import embed_query  # noqa: E402
    v = embed_query(text)
    knn = {"emb_aspects.emb": {"vector": v, "k": 50}}
    inner_filters = [{"term": {"emb_aspects.aspect": aspect}}] if aspect else []
    if mode == "inner":
        # parent filters inside the k-NN filter: efficient filtering if OpenSearch joins them to the parents
        inner_filters += FILTER
    if inner_filters:
        knn["emb_aspects.emb"]["filter"] = {"bool": {"filter": inner_filters}}
    # parent filters outside the nested query
    body = {"size": 8, "_source": [ENC("cm:name")], "query": {"bool": {"filter": FILTER, "must": [
        {"nested": {"path": "emb_aspects", "score_mode": "max", "query": {"knn": knn},
                    "inner_hits": {"size": 1, "_source": ["emb_aspects.aspect"]}}}]}}}
    res = call(OS, "POST", "/becpg/_search", body)
    print(f"« {text} » aspect={aspect or 'all'} ({res['took']} ms, {res['hits']['total']['value']} hits)")
    for h in res["hits"]["hits"]:
        inner = h["inner_hits"]["emb_aspects"]["hits"]["hits"][0]["_source"]["aspect"]
        print(f"  {h['_score']:.3f} [{inner}] {h['_source'].get(ENC('cm:name'))}")
