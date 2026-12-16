#!/usr/bin/env python3
"""End-to-end check of the semantic search on the becpg_sem copy (#35261).

Runs each query of a file through GET /becpg/remote/ai/search of the repository in the asked modes (lexical, hybrid,
semantic, and semantic on embedding aspects) and prints the first names of each ranking as a Markdown table, with
the time of each call.

    REPO_URL=http://127.0.0.1:8085/alfresco BENCH_PASSWORD=... ./e2e.py queries.txt [type] [top]

A mode is written mode or mode:aspect1,aspect2 in MODES (default "lexical hybrid semantic").
"""

import base64
import json
import os
import sys
import time
import urllib.parse
import urllib.request

REPO_URL = os.environ.get("REPO_URL", "http://127.0.0.1:8085/alfresco")
USER = os.environ.get("BENCH_USER", "admin")
PASSWORD = os.environ["BENCH_PASSWORD"]
MODES = os.environ.get("MODES", "lexical hybrid semantic").split()


def search(query, mode, entity_type, top):
    name, _, aspects = mode.partition(":")
    params = {"query": query, "mode": name, "maxResults": str(top), "fields": "cm:name"}
    if entity_type:
        params["type"] = entity_type
    if aspects:
        params["aspects"] = aspects
    url = REPO_URL + "/service/becpg/remote/ai/search?" + urllib.parse.urlencode(params)
    request = urllib.request.Request(url)
    token = base64.b64encode(f"{USER}:{PASSWORD}".encode()).decode()
    request.add_header("Authorization", "Basic " + token)
    start = time.monotonic()
    with urllib.request.urlopen(request, timeout=60) as response:
        body = json.load(response)
    elapsed = int((time.monotonic() - start) * 1000)
    names = [item.get("cm:name") or item.get("name") or item.get("nodeRef", "?") for item in body.get("items", [])]
    return body.get("mode", "?"), names, elapsed


def main():
    queries_file = sys.argv[1] if len(sys.argv) > 1 else "queries.txt"
    entity_type = sys.argv[2] if len(sys.argv) > 2 else "bcpg:rawMaterial"
    top = int(sys.argv[3]) if len(sys.argv) > 3 else 5
    with open(queries_file, encoding="utf-8") as handle:
        queries = [line.strip() for line in handle if line.strip() and not line.startswith("#")]
    for query in queries:
        print(f"\n### {query}\n")
        print("| mode asked | mode run | ms | first results |")
        print("|---|---|---|---|")
        for mode in MODES:
            try:
                run, names, elapsed = search(query, mode, entity_type, top)
                print(f"| {mode} | {run} | {elapsed} | {' ; '.join(names) or '-'} |")
            except Exception as error:  # report and go on with the next mode
                print(f"| {mode} | error | - | {error} |")


if __name__ == "__main__":
    main()
