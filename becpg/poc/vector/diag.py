#!/usr/bin/env python3
"""Scores of the k-NN hits of a query and rank of the entities whose enriched text contains a marker."""
import sys
q, marker = sys.argv[1], sys.argv[2].lower()
sys.argv = sys.argv[:1]
from compare import embed_query, call, FILTER, ENC
v = embed_query(q)
for field in ("emb_base", "emb"):
    res = call("http://localhost:9204", "POST", "/becpg/_search", {"size": 1000, "_source": [ENC("cm:name"), "emb_text"],
               "query": {"knn": {field: {"vector": v, "k": 1000, "filter": FILTER}}}})
    hits = res["hits"]["hits"]
    print(field, "top:", [(h["_source"].get(ENC("cm:name"), "?")[:30], round(h["_score"], 3)) for h in hits[:6]])
    ranks = [(i + 1, round(h["_score"], 3), h["_source"].get(ENC("cm:name"), "?")[:40]) for i, h in enumerate(hits)
             if marker in (h["_source"].get("emb_text") or "").lower()]
    print(field, len(ranks), "with marker, best ranks:", ranks[:6])
