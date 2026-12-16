#!/usr/bin/env python3
"""Hybrid in the structured sense: a semantic part (k-NN on the entity text) plus exact constraints on the nested data
lists, in one OpenSearch request. Example: wheat flours ranked by their climate change impact (dl_lcaList).

usage: structured.py "<text>" <lca characteristic node ref> [k=50]
"""
import sys

sys.argv, ARGS = sys.argv[:1], sys.argv[1:]
from compare import embed_query, call, ENC

TEXT, LCA = ARGS[0], ARGS[1]
K = int(ARGS[2]) if len(ARGS) > 2 else 50
VALUE = "dl_lcaList." + ENC("bcpg:lcaListValue")
ROW = {"bool": {"filter": [{"term": {"dl_lcaList." + ENC("bcpg:lcaListLca"): LCA}}, {"exists": {"field": VALUE}}]}}
FILTER = {"bool": {"filter": [{"term": {"TYPE": "bcpg:rawMaterial"}}, {"term": {"ALIVE": True}},
                              {"nested": {"path": "dl_lcaList", "query": ROW}}]}}
body = {
    "size": 50,
    "_source": [ENC("cm:name")],
    "query": {"knn": {"emb": {"vector": embed_query(TEXT), "k": K, "filter": FILTER}}},
    # keep the k nearest, then order them by the impact; scores kept to drop the distant ones below
    "track_scores": True,
    "sort": [{VALUE: {"order": "asc", "mode": "min", "nested": {"path": "dl_lcaList", "filter": ROW}}}],
}
res = call("http://localhost:9204", "POST", "/becpg/_search", body)
hits = res["hits"]["hits"]
# relative cut: keep what is within DELTA of the best score (absolute scores depend on the model)
DELTA = float(ARGS[3]) if len(ARGS) > 3 else 1.0
best = max((h["_score"] for h in hits), default=0)
res["hits"]["hits"] = [h for h in hits if h["_score"] >= best - DELTA]
print(f"« {TEXT} », raw materials with a climate change value, nearest {K} then lowest impact first ({res['took']} ms):")
for h in res["hits"]["hits"]:
    print(f"  {h['sort'][0]:8.3f} kg CO2 eq/kg  score {h['_score'] or 0:.3f}  {h['_source'].get(ENC('cm:name'))}")
