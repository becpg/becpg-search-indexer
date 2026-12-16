#!/usr/bin/env python3
"""Runs the queries of queries.txt against the POC index in four modes and prints the top results side by side:
lexical (multi_match on the text fields, the role of the AFTS TEXT search), k-NN on the L7 default text (emb_base),
k-NN on the enriched text (emb) and hybrid (reciprocal rank fusion of lexical and enriched k-NN, as
HybridEntitySearchService: 1 / (60 + rank) on the top 50 of each).

usage: compare.py [queries.txt] [type=bcpg:rawMaterial] [top=5] > results.md
"""
import json
import os
import sys
import time
import urllib.request

from oslib import call
from textlib import ENC

OS = os.environ.get("OS_URL", "http://localhost:9204")
EMBED = os.environ.get("EMBED_URL", "http://localhost:8097/internal/ai/embed")
TOKEN = os.environ.get("EMBED_TOKEN", "poc-token")
QUERIES = sys.argv[1] if len(sys.argv) > 1 else "queries.txt"
TYPE = sys.argv[2] if len(sys.argv) > 2 else "bcpg:rawMaterial"
TOP = int(sys.argv[3]) if len(sys.argv) > 3 else 5
K, RANK_CONSTANT = 50, 60
FILTER = {"bool": {"filter": [{"term": {"TYPE": TYPE}}, {"term": {"ALIVE": True}}]}}
TEXT_FIELDS = [ENC(f) for f in ("cm:name", "cm:title", "bcpg:legalName", "bcpg:code", "bcpg:erpCode", "cm:description",
                                "bcpg:productComments")]
SHOW = [ENC("cm:name"), ENC("bcpg:legalName"), "emb_text"]


def embed_query(text):
    body = json.dumps({"texts": [text], "kind": "query"}).encode()
    req = urllib.request.Request(EMBED, body, {"content-type": "application/json", "Authorization": TOKEN})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.load(r)["vectors"][0]


def search(body):
    started = time.perf_counter()
    res = call(OS, "POST", "/becpg/_search", {"size": K, "_source": SHOW, **body})
    return [(h["_id"], h["_source"]) for h in res["hits"]["hits"]], (time.perf_counter() - started) * 1000


def lexical(q):
    return search({"query": {"bool": {"must": [{"multi_match": {"query": q, "fields": TEXT_FIELDS}}], **FILTER["bool"]}}})


def knn(field, vector):
    return search({"query": {"knn": {field: {"vector": vector, "k": K, "filter": FILTER}}}})


def rrf(*rankings):
    scores, sources = {}, {}
    for ranking in rankings:
        for rank, (doc_id, src) in enumerate(ranking, start=1):
            scores[doc_id] = scores.get(doc_id, 0) + 1 / (RANK_CONSTANT + rank)
            sources[doc_id] = src
    return [(i, sources[i]) for i in sorted(scores, key=scores.get, reverse=True)]


def describe(src):
    name = (src.get(ENC("bcpg:legalName")) or src.get(ENC("cm:name")) or "?")
    name = name[0] if isinstance(name, list) else name
    text = src.get("emb_text") or ""
    functions = next((l.split(": ", 1)[1] for l in text.splitlines() if l.startswith("ingredient functions")), "")
    return f"{name[:60]}" + (f" _({functions[:50]})_" if functions else "")


def main():
    print(f"# Recherche vectorielle : comparaison des modes ({TYPE}, top {TOP})\n")
    timings = {"lexical": [], "knn": [], "embed": []}
    for line in open(QUERIES, encoding="utf-8"):
        q = line.strip()
        if not q or q.startswith("#"):
            continue
        started = time.perf_counter()
        vector = embed_query(q)
        timings["embed"].append((time.perf_counter() - started) * 1000)
        lex, t_lex = lexical(q)
        base, _ = knn("emb_base", vector)
        rich, t_knn = knn("emb", vector)
        timings["lexical"].append(t_lex)
        timings["knn"].append(t_knn)
        hybrid = rrf(lex, rich)
        print(f"## « {q} »\n")
        print("| # | Plein texte | k-NN texte L7 | k-NN texte enrichi | Hybride (RRF) |\n|---|---|---|---|---|")
        for i in range(TOP):
            cells = [describe(r[i][1]) if i < len(r) else "" for r in (lex, base, rich, hybrid)]
            print(f"| {i + 1} | " + " | ".join(c.replace("|", "/") for c in cells) + " |")
        print(f"\n_{len(lex)} résultats plein texte (top {K})_\n")
    med = lambda xs: round(sorted(xs)[len(xs) // 2], 1)
    print(f"Latences médianes (ms) : embedding de la requête {med(timings['embed'])}, plein texte {med(timings['lexical'])}, "
          f"k-NN filtré {med(timings['knn'])}")


if __name__ == "__main__":
    main()
