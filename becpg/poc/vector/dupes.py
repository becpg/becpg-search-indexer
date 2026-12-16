#!/usr/bin/env python3
"""Candidate duplicates of raw materials: each entity's nearest neighbour on the enriched vector (doc-to-doc k-NN),
counted by cosine threshold and compared with the duplicates a lexical rule finds (same normalised name)."""
import collections
import json
import re
import sys

from oslib import call, scroll
from textlib import ENC

OS = "http://localhost:9204"
FIELD = sys.argv[1] if len(sys.argv) > 1 else "emb"
FILTER = [{"term": {"TYPE": "bcpg:rawMaterial"}}, {"term": {"ALIVE": True}}]
docs = list(scroll(OS, "becpg", {"bool": {"filter": FILTER}}, source=[FIELD, ENC("cm:name"), ENC("bcpg:code"), "emb_text"]))
norm = lambda n: re.sub(r"\s*\(\d+\)$|\W+", " ", (n or "").lower()).strip()
by_name = collections.Counter(norm(d["_source"].get(ENC("cm:name"))) for d in docs)
pairs = {}
for d in docs:
    v = d["_source"].get(FIELD)
    if not v:
        continue
    res = call(OS, "POST", "/becpg/_search", {"size": 2, "_source": [ENC("cm:name"), "emb_text"],
               "query": {"knn": {FIELD: {"vector": v, "k": 2, "filter": {"bool": {"filter": FILTER, "must_not": [{"ids": {"values": [d["_id"]]}}]}}}}}})
    for h in res["hits"]["hits"][:1]:
        cosine = h["_score"] - 1 if h["_score"] >= 1 else 1 - 1 / h["_score"]
        key = tuple(sorted((d["_id"], h["_id"])))
        pairs[key] = (cosine, d["_source"].get(ENC("cm:name")), h["_source"].get(ENC("cm:name")),
                      d["_source"].get("emb_text") == h["_source"].get("emb_text"))
print("raw materials", len(docs), "| same normalised name groups >1:", sum(1 for c in by_name.values() if c > 1))
for threshold in (0.99, 0.97, 0.95, 0.90):
    sel = [p for p in pairs.values() if p[0] >= threshold]
    print(f"cosine >= {threshold}: {len(sel)} pairs, identical text {sum(p[3] for p in sel)}, "
          f"different names {sum(norm(p[1]) != norm(p[2]) for p in sel)}")
print("examples of different names, cosine >= 0.95:")
for p in sorted((p for p in pairs.values() if p[0] >= 0.95 and norm(p[1]) != norm(p[2])), reverse=True)[:12]:
    print(f"  {p[0]:.3f}  {p[1][:45]!r}  ~  {p[2][:45]!r}")
