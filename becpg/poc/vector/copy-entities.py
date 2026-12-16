#!/usr/bin/env python3
"""Copies the entity and characteristic documents of the dev copy index (read only) into the POC cluster, in an index
created with the same mapping and analysis plus index.knn: true (a static setting: the index must be created with it).

usage: copy-entities.py [source=http://localhost:9202] [target=http://localhost:9204]
"""
import json
import sys

from oslib import call, scroll

SOURCE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:9202"
TARGET = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:9204"
INDEX = "becpg"
ENTITY_TYPES = ["bcpg:rawMaterial", "bcpg:finishedProduct", "bcpg:semiFinishedProduct", "bcpg:localSemiFinishedProduct",
                "bcpg:packagingMaterial", "bcpg:packagingKit", "bcpg:resourceProduct", "bcpg:supplier", "bcpg:client",
                "bcpg:productSpecification"]
# Targets of the associations and data list rows whose labels the enriched text reads
CHARACT_TYPES = ["bcpg:ing", "bcpg:ingTypeItem", "bcpg:linkedValue", "bcpg:listValue", "bcpg:labelClaim", "bcpg:allergen",
                 "bcpg:geoOrigin", "bcpg:bioOrigin", "bcpg:plant", "bcpg:nut", "bcpg:physicoChem"]

source_index = next(iter(call(SOURCE, "GET", f"/{INDEX}")))
definition = call(SOURCE, "GET", f"/{INDEX}")[source_index]
settings = definition["settings"]["index"]
new_settings = {"index": {"knn": True, "number_of_shards": 1, "number_of_replicas": 0,
                          "mapping": settings.get("mapping", {}), "analysis": settings.get("analysis", {})}}
try:
    call(TARGET, "DELETE", f"/{INDEX}")
except RuntimeError:
    pass
call(TARGET, "PUT", f"/{INDEX}", {"settings": new_settings, "mappings": definition["mappings"]})

batch, total = [], 0
query = {"bool": {"filter": [{"terms": {"TYPE": ENTITY_TYPES + CHARACT_TYPES}}, {"term": {"ALIVE": True}}]}}
for hit in scroll(SOURCE, INDEX, query):
    batch.append(json.dumps({"index": {"_index": INDEX, "_id": hit["_id"]}}))
    batch.append(json.dumps(hit["_source"]))
    if len(batch) >= 2000:
        res = call(TARGET, "POST", "/_bulk", "\n".join(batch) + "\n", ndjson=True)
        assert not res["errors"], [i for i in res["items"] if "error" in i["index"]][:2]
        total += len(batch) // 2
        batch = []
if batch:
    res = call(TARGET, "POST", "/_bulk", "\n".join(batch) + "\n", ndjson=True)
    assert not res["errors"], [i for i in res["items"] if "error" in i["index"]][:2]
    total += len(batch) // 2
call(TARGET, "POST", f"/{INDEX}/_refresh")
print("copied", total, "documents")
