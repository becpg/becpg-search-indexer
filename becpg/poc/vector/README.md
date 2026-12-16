# Vector search POC (L7)

Side stack `becpg_vec` next to the dev copy (`becpg_devcopy`), which it only reads. No data leaves the host: the
embedding model runs in Ollama on the CPU, behind `embed-shim.py`, a stand-in of `POST /internal/ai/embed` of becpg-ai
(same request, answer and token header; it adds the task prefixes of embeddinggemma, which becpg-ai does not send).

```
docker compose -f docker-compose.vector.yml up -d
docker compose -f docker-compose.vector.yml exec ollama ollama pull embeddinggemma
python3 copy-entities.py                       # entity and characteristic documents of the dev copy, index.knn: true
python3 backfill.py base bcpg:rawMaterial      # emb_base: L7 text (text fields only)
python3 backfill.py rich bcpg:rawMaterial      # emb: text enriched with the labels (same rules as EntityLabelEnricher)
python3 compare.py > results-rm.md             # lexical / k-NN L7 / k-NN enriched / hybrid RRF on queries.txt
python3 compare.py queries-expanded.txt        # the same queries rewritten by an agent
python3 diag.py "épaississant naturel" thicken # k-NN scores and rank of the entities whose text has a marker
python3 dupes.py                               # nearest neighbour of each raw material, pairs by cosine threshold
docker compose -f docker-compose.vector.yml down -v
```

Ports (127.0.0.1 only): OpenSearch 9204, Ollama 11435, embedding endpoint 8097. `OS_URL`, `EMBED_URL`, `EMBED_TOKEN`
override the defaults of the scripts. The Python scripts mirror the indexer contract (L2-normalised vectors, `emb`,
`emb_model`, `emb_hash`) so that the stack can be fed by the indexer itself (`becpg.embedding.enabled=true`,
`becpg.embedding.ai-url=http://embed:8080`, then the `embed-backfill` admin action) once it runs against a database.
