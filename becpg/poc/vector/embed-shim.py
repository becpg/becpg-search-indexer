"""Stand-in of POST /internal/ai/embed (becpg-ai) backed by a local Ollama model, for the vector search POC.

Request {"texts": [...], "kind": "document"|"query"} -> {"model", "dimension", "vectors"}. The optional "kind" adds the
task prefix the model was trained with (embeddinggemma: "title: none | text: " / "task: search result | query: "),
which becpg-ai does not send today; EMBED_PREFIX=0 turns it off.
"""
import json
import os
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

OLLAMA = os.environ.get("OLLAMA_URL", "http://ollama:11434")
MODEL = os.environ.get("EMBED_MODEL", "embeddinggemma")
TOKEN = os.environ.get("EMBED_TOKEN", "")
PREFIX = os.environ.get("EMBED_PREFIX", "1") == "1"
PREFIXES = {"document": "title: none | text: ", "query": "task: search result | query: "}
MAX_BATCH = 64


def embed(texts):
    body = json.dumps({"model": MODEL, "input": texts, "truncate": True}).encode()
    request = urllib.request.Request(OLLAMA + "/api/embed", body, {"content-type": "application/json"})
    with urllib.request.urlopen(request, timeout=300) as response:
        return json.load(response)["embeddings"]


class Handler(BaseHTTPRequestHandler):
    # Keep-alive like becpg-ai: the repository HTTP client reuses its pooled connections, which an HTTP/1.0 server
    # closes after each answer ("failed to respond" on every other call)
    protocol_version = "HTTP/1.1"

    def do_POST(self):
        if self.path != "/internal/ai/embed":
            return self.reply(404, {"error": "not found"})
        if TOKEN and self.headers.get("Authorization") != TOKEN:
            return self.reply(401, {"error": "unauthorized"})
        payload = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
        texts = payload.get("texts") or []
        if not texts or len(texts) > MAX_BATCH or any(not t or not t.strip() for t in texts):
            return self.reply(400, {"error": "invalid batch"})
        prefix = PREFIXES.get(payload.get("kind", "document"), "") if PREFIX else ""
        try:
            vectors = embed([prefix + t for t in texts])
        except Exception as e:  # provider failure, as becpg-ai answers it
            return self.reply(502, {"error": str(e)})
        self.reply(200, {"model": "ollama:" + MODEL, "dimension": len(vectors[0]), "vectors": vectors})

    def reply(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, fmt, *args):
        pass


ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
