"""Small OpenSearch helpers of the vector search POC (standard library only)."""
import json
import urllib.error
import urllib.request


def call(base, method, path, body=None, ndjson=False):
    data = None
    headers = {}
    if body is not None:
        data = body.encode() if isinstance(body, str) else json.dumps(body).encode()
        headers["content-type"] = "application/x-ndjson" if ndjson else "application/json"
    request = urllib.request.Request(base + path, data, headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=600) as response:
            return json.load(response)
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"{method} {path}: {e.code} {e.read().decode()[:500]}") from e


def scroll(base, index, query, source=True, size=1000):
    res = call(base, "POST", f"/{index}/_search?scroll=5m", {"size": size, "query": query, "_source": source})
    while res["hits"]["hits"]:
        yield from res["hits"]["hits"]
        res = call(base, "POST", "/_search/scroll", {"scroll": "5m", "scroll_id": res["_scroll_id"]})
