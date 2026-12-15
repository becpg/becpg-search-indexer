#!/usr/bin/env python3
"""Recall@k bench of the entity search: lexical, k-NN and hybrid (RRF) on the OpenSearch content index.

Queries file: one JSON object per line,
    {"query": "tomato pizza without gluten", "expected": ["workspace://SpacesStore/<uuid>", ...]}
Blank lines and lines starting with '#' are ignored.

The k-NN and hybrid modes embed each query through becpg-ai (POST /internal/ai/embed, service token), L2-normalise the
vector like the indexer and the repository, and query the 'emb' field. The hybrid mode fuses the lexical and k-NN
rankings with reciprocal rank fusion (score = sum of 1 / (rank_constant + rank)), as the repository does, after putting
first the documents whose code, ERP code or EAN equals the query.

The bench reads the index directly: no permission filter is applied, so run it with an administrator view of the data.

Example:
    ./recall-bench.py --opensearch http://localhost:9200 --index alfresco --queries queries.jsonl \
        --ai-url http://localhost:8085 --ai-token "$AI_INTERNAL_TOKEN" --k 10 --tenant _DEFAULT_
"""

import argparse
import base64
import json
import math
import sys
import urllib.request

LEXICAL_FIELDS = ["cm%3Aname^3", "bcpg%3Acode^3", "bcpg%3AerpCode^3", "bcpg%3AlegalName^2", "cm%3Atitle^2",
                  "cm%3Adescription", "bcpg%3AproductComments"]
ENTITY_TYPES = ["bcpg:finishedProduct", "bcpg:semiFinishedProduct", "bcpg:localSemiFinishedProduct", "bcpg:rawMaterial",
                "bcpg:packagingMaterial", "bcpg:packagingKit", "bcpg:resourceProduct", "bcpg:supplier", "bcpg:client",
                "bcpg:productSpecification"]
EXACT_FIELDS = ["bcpg%3Acode", "bcpg%3AerpCode", "bcpg%3AeanCode"]
NODE_REF_PREFIX = "workspace://SpacesStore/"
DEFAULT_RANK_CONSTANT = 60
MODES = ("lexical", "knn", "hybrid")


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--opensearch", required=True, help="OpenSearch base URL")
    parser.add_argument("--index", default="alfresco", help="content index or alias")
    parser.add_argument("--user", default="", help="OpenSearch basic auth user:password, if any")
    parser.add_argument("--queries", required=True, help="queries file (JSON lines)")
    parser.add_argument("--ai-url", default="", help="becpg-ai base URL, required for knn and hybrid")
    parser.add_argument("--ai-token", default="", help="becpg-ai service token (ai.internal.auth.token)")
    parser.add_argument("--k", type=int, default=10, help="recall cut-off")
    parser.add_argument("--depth", type=int, default=50, help="hits read per mode before fusion")
    parser.add_argument("--rank-constant", type=int, default=DEFAULT_RANK_CONSTANT, help="RRF rank constant")
    parser.add_argument("--tenant", default="", help="TENANT value to filter on (_DEFAULT_ for the default domain)")
    parser.add_argument("--types", default=",".join(ENTITY_TYPES), help="comma-separated entity types searched")
    parser.add_argument("--modes", default=",".join(MODES), help="comma-separated modes among " + ", ".join(MODES))
    args = parser.parse_args()
    args.types = [entity_type.strip() for entity_type in args.types.split(",") if entity_type.strip()]
    return args


def http_json(url, body, headers):
    request = urllib.request.Request(url, data=json.dumps(body).encode("utf-8"), method="POST")
    request.add_header("Content-Type", "application/json")
    for name, value in headers.items():
        request.add_header(name, value)
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.loads(response.read().decode("utf-8"))


def opensearch_headers(args):
    if not args.user:
        return {}
    return {"Authorization": "Basic " + base64.b64encode(args.user.encode("utf-8")).decode("ascii")}


def base_filters(args):
    filters = [{"term": {"ALIVE": True}}, {"terms": {"TYPE": args.types}}]
    if args.tenant:
        filters.append({"term": {"TENANT": args.tenant}})
    return filters


def search_ids(args, query):
    body = {"size": args.depth, "_source": False, "query": query}
    answer = http_json(args.opensearch.rstrip("/") + "/" + args.index + "/_search", body, opensearch_headers(args))
    return [hit["_id"] for hit in answer["hits"]["hits"]]


def lexical_ids(args, text):
    query = {"bool": {"must": [{"simple_query_string": {"query": text, "fields": LEXICAL_FIELDS,
                                                        "default_operator": "and"}}],
                      "filter": base_filters(args)}}
    return search_ids(args, query)


def exact_ids(args, text):
    should = [{"term": {field: text}} for field in EXACT_FIELDS]
    query = {"bool": {"should": should, "minimum_should_match": 1, "filter": base_filters(args)}}
    return search_ids(args, query)


def embed(args, text):
    headers = {"Authorization": args.ai_token} if args.ai_token else {}
    answer = http_json(args.ai_url.rstrip("/") + "/internal/ai/embed", {"texts": [text]}, headers)
    vector = answer["vectors"][0]
    norm = math.sqrt(sum(component * component for component in vector))
    return [component / norm for component in vector] if norm else vector


def knn_ids(args, text):
    knn = {"vector": embed(args, text), "k": args.depth}
    filters = base_filters(args)
    if filters:
        knn["filter"] = {"bool": {"filter": filters}}
    return search_ids(args, {"knn": {"emb": knn}})


def reciprocal_rank_fusion(rankings, rank_constant):
    scores = {}
    for ranking in rankings:
        for rank, doc_id in enumerate(ranking, start=1):
            scores[doc_id] = scores.get(doc_id, 0.0) + 1.0 / (rank_constant + rank)
    return [doc_id for doc_id, _ in sorted(scores.items(), key=lambda item: (-item[1], item[0]))]


def hybrid_ids(args, text):
    fused = reciprocal_rank_fusion([lexical_ids(args, text), knn_ids(args, text)], args.rank_constant)
    exact = exact_ids(args, text)
    return exact + [doc_id for doc_id in fused if doc_id not in exact]


def recall_at_k(found, expected, k):
    if not expected:
        return None
    return len(set(found[:k]) & expected) / len(expected)


def read_queries(path):
    queries = []
    with open(path, encoding="utf-8") as lines:
        for line in lines:
            line = line.strip()
            if line and not line.startswith("#"):
                entry = json.loads(line)
                expected = {ref[len(NODE_REF_PREFIX):] if ref.startswith(NODE_REF_PREFIX) else ref for ref in entry["expected"]}
                queries.append((entry["query"], expected))
    return queries


def main():
    args = parse_args()
    modes = [mode.strip() for mode in args.modes.split(",") if mode.strip()]
    runners = {"lexical": lexical_ids, "knn": knn_ids, "hybrid": hybrid_ids}
    if any(mode not in runners for mode in modes):
        sys.exit("Unknown mode in " + args.modes)
    if any(mode != "lexical" for mode in modes) and not args.ai_url:
        sys.exit("--ai-url is required for the knn and hybrid modes")
    totals = {mode: [] for mode in modes}
    for text, expected in read_queries(args.queries):
        row = []
        for mode in modes:
            recall = recall_at_k(runners[mode](args, text), expected, args.k)
            if recall is not None:
                totals[mode].append(recall)
                row.append("%s=%.2f" % (mode, recall))
        print("%-50s %s" % (text[:50], " ".join(row)))
    print()
    for mode in modes:
        values = totals[mode]
        mean = sum(values) / len(values) if values else 0.0
        print("recall@%d %-8s %.3f (%d queries)" % (args.k, mode, mean, len(values)))


if __name__ == "__main__":
    main()
