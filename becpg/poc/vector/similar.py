#!/usr/bin/env python3
"""Similar raw materials of one raw material, two ways: the enriched text vector (doc-to-doc k-NN) and the composition
(weighted Jaccard on the ingredient list: sum of min(%) / sum of max(%) over the ingredients)."""
import sys

from oslib import call, scroll
from textlib import ENC

OS = "http://localhost:9204"
NAME = sys.argv[1]
FILTER = [{"term": {"TYPE": "bcpg:rawMaterial"}}, {"term": {"ALIVE": True}}]
ING, QTY = ENC("bcpg:ingListIng"), ENC("bcpg:ingListQtyPerc")


def composition(src):
    comp = {}
    for row in src.get("dl_ingList") or []:
        if row.get(ING) and (row.get("bcpg%3AdepthLevel") or 1) == 1:
            comp[row[ING]] = comp.get(row[ING], 0) + (row.get(QTY) or 0)
    return comp


ref = call(OS, "POST", "/becpg/_search", {"size": 1, "query": {"bool": {"filter": FILTER, "must": [
    {"match_phrase": {ENC("cm:name"): NAME}}]}}})["hits"]["hits"][0]
src = ref["_source"]
print("reference:", src.get(ENC("cm:name")), "| ingredients:", len(composition(src)))
res = call(OS, "POST", "/becpg/_search", {"size": 8, "_source": [ENC("cm:name")], "query": {"knn": {"emb": {
    "vector": src["emb"], "k": 8, "filter": {"bool": {"filter": FILTER, "must_not": [{"ids": {"values": [ref["_id"]]}}]}}}}}})
print("by text vector:")
for h in res["hits"]["hits"]:
    print(f"  cos {h['_score'] - 1:.3f}  {h['_source'].get(ENC('cm:name'))}")
mine = composition(src)
scores = []
for hit in scroll(OS, "becpg", {"bool": {"filter": FILTER}}, source=[ENC("cm:name"), "dl_ingList"]):
    if hit["_id"] == ref["_id"]:
        continue
    other = composition(hit["_source"])
    keys = set(mine) | set(other)
    if mine and other:
        j = sum(min(mine.get(k, 0), other.get(k, 0)) for k in keys) / max(sum(max(mine.get(k, 0), other.get(k, 0)) for k in keys), 1e-9)
        scores.append((j, hit["_source"].get(ENC("cm:name"))))
print("by composition (weighted Jaccard):")
for j, name in sorted(scores, reverse=True)[:8]:
    print(f"  {j:.3f}  {name}")
