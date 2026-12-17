# Entity vectors and hybrid search (L7)

Package `fr.becpg.search.indexer.embedding` (indexer), endpoint `POST /internal/ai/embed` (becpg-ai), hybrid AI search
in the repository (`fr.becpg.repo.search.hybrid`, becpg 26.3). **Everything is off by default**: with the default
configuration no bean of the package exists, the step writer is not decorated, the index mapping is not touched, becpg-ai
is never called and the repository sends exactly the same requests as before.

## Index contract

On the document of an entity (one of `becpg.embedding.entity-types`):

| Field | Mapping | Content |
|---|---|---|
| `emb` | `knn_vector`, dimension `becpg.embedding.dimension` (768), `method: hnsw`, `engine: faiss`, `space_type: innerproduct`, `m` 16, `ef_construction` 128, `encoder: sq / fp16` | L2-normalised vector of the consolidated text |
| `emb_model` | `keyword` | model that computed the vector, as answered by becpg-ai (`google_ai_gemini:gemini-embedding-2`) |
| `emb_hash` | `keyword`, not indexed | SHA-256 of the consolidated text |

The vectors are normalised on both sides (indexer and repository), so the inner product is the cosine similarity: it is
the space every Faiss version of OpenSearch 2.x supports. The `fp16` scalar quantisation (Faiss SQ, OpenSearch 2.13+)
halves the memory of the graph for a recall loss below one point on text embeddings; OpenSearch 2.19 has no int8
quantisation for Faiss (int8 exists for the Lucene engine only), so fp16 is the default (`becpg.embedding.encoder=none`
keeps 32-bit floats).

### Texts per aspect (default: `becpg.embedding.text-source=repository`)

The repository builds the texts: `POST <alfresco.repository.url>/service/api/solr/becpg/embedding-texts`
`{"nodeRefs": [...]}` (under `/api/solr`, so the repository checks the search shared secret, header
`X-Alfresco-Search-Secret` = `alfresco.content.transform.sharedSecret`) answers one text per **aspect** of each entity.
The aspects are configured per instance on the AI publication channel (`becpg-ai`), key `embedding` of
`bp:pubChannelConfig`: a pack by business (`food` by default, `cosmetic`, `none`) whose aspects the instance replaces,
adds to or disables, with the locales of the texts:

```json
"embedding": { "pack": "cosmetic", "locales": ["fr", "en"],
  "aspects": [ { "name": "sensory", "types": ["bcpg:finishedProduct"],
                 "lists": [ { "list": "bcpg:organoList", "fields": ["bcpg:organoListOrgano", "bcpg:organoListValue"] } ] } ],
  "disabledAspects": ["claims"] }
```

An aspect names entity fields and data list columns, `assoc|property` for a property of an association target (the
function of an ingredient), with `sort`, `max` and `when` on the rows; any type, list or field of the instance models,
client models included. The `food` pack: `identity` (names, description, hierarchy, suppliers), `composition`
(ingredients with their function and origin, compositions), `sensory` (`bcpg:organoList`), `claims` (claims held,
voluntary allergens). Numbers (costs, nutrients, LCA) are left to the data list filters: a text embedding does not
compare numbers.

The indexer writes:

| Field | Content |
|---|---|
| `emb` | vector of the whole text (the aspect texts one after the other, cut at `max-text-length`): similar entities, search on every aspect |
| `emb_aspects` | nested, `{aspect: keyword, emb: knn_vector}` per aspect: search on one aspect |
| `emb_hash` | fingerprint of every text: a change of one aspect, or of the channel configuration, gives new vectors |

becpg-ai receives the whole text and the aspect texts of a batch in requests of at most 64 texts. Changing the aspects
on the channel then running `embed-backfill` recomputes only the entities whose texts changed.

`becpg.embedding.text-source=index` (or no `alfresco.repository.url`) keeps the texts read from the indexed document,
below, with no aspect.

### Consolidated text (`text-source=index`)

One line per property that has a value, `<localName>: <values>`, in the configured order, cut at
`becpg.embedding.max-text-length` characters. Default fields (`becpg.embedding.text-fields`):

| Property | Why |
|---|---|
| `cm:name`, `cm:title` | what users type first |
| `bcpg:legalName`, `bcpg:pluralLegalName` | the regulatory name, often the most descriptive one |
| `bcpg:code`, `bcpg:erpCode` | identifiers: a query naming them lands close to the entity (the repository also puts an exact match first) |
| `cm:description`, `bcpg:productComments` | free text describing the product or partner |

Then the **labels** the document only holds as node references (`becpg.embedding.label-sources`), one line per
source, read from the target documents of the same index (one `mget` per batch, a second one for the qualifier):

| Source (default) | Line |
|---|---|
| `bcpg:productHierarchy1/label=family`, `bcpg:productHierarchy2/label=subfamily` | family and subfamily labels |
| `bcpg:suppliers/label=suppliers`, `bcpg:geoOrigin/label=origin` | supplier names, origins |
| `dl_ingList/bcpg:ingListIng/label=ingredients/sort=bcpg:ingListQtyPerc` | ingredients, largest quantity first, each with its technological function (`bcpg:ingTypeV2` of the ingredient, `label-qualifier-field`) and the start of its description (`label-description-field`, 160 characters) |
| `dl_labelClaimList/bcpg:lclLabelClaim/label=claims/when=bcpg:lclClaimValue=true` | claims held |

followed by a `functions:` line with the distinct functions. A target label is the first of `label-fields`
(`bcpg:legalName`, `bcpg:charactName`, `bcpg:lkvValue`, `bcpg:lvValue`, `cm:title`, `cm:name`); at most `label-max-values`
(15) labels per line. An empty `label-sources` vectorises the text fields only.

Why: on the dev copy (3 280 raw materials), 11.6 % have a description, 27.6 % a legal name and 4.6 % comments, so the
text of most raw materials is a name and a code; 56 % have an ingredient list, and 90 % of the 28 657 ingredients carry
a function (thickener, emulsifier, preservative...). The enriched text averages 159 characters against 85. The
fingerprint covers the whole text, so a renamed ingredient or hierarchy value reaches the vector of an entity at its
next change or at the next backfill, not before.

Multilingual properties hold every locale in the document (`MultilingualIndexingConfiguration`), the value of the
preferred locale of `elasticsearch.localizedProperties.priority` first: the label reads that first value only. Associations and
list values are not in the text: the document holds node references, not labels. Values are read from the document the
upstream writers just indexed (one `mget`), never from the database.

## How it runs

1. A `writer` decoration lets the upstream writers (and the other beCPG decorations) index the chunk, then offers the ids
   of the created or updated documents of the entity types to a bounded, de-duplicating queue
   (`becpg.embedding.queue-capacity`). When the queue is full the step waits at most `becpg.embedding.offer-timeout-ms`
   (0 by default: never) and leaves the rest out, counted and logged: the lexical indexing is never slowed down by
   becpg-ai. A left-out entity gets its vector with its next change.
2. The `becpg-embedding` worker thread, before its first batch, checks that the cluster has the `opensearch-knn` plugin and
   that the content index has `index.knn: true`. When either is missing it logs **one ERROR**, empties and disables the
   queue and stops; the indexing goes on unchanged.
3. It then takes up to `becpg.embedding.batch-size` documents, maps the three fields once per concrete index (same
   registrar as the data lists: name + UUID checked every `identity-check-interval-ms`; a refused mapping disables the
   vectors), reads the text fields and `emb_hash`/`emb_model`, and sends to becpg-ai only the texts whose fingerprint
   changed, or whose vector comes from another model than the one becpg-ai last answered with.
4. The vectors are normalised and written with `doc` partial updates (no script).
5. A transient failure (search engine or becpg-ai unreachable, HTTP 5xx or 429) is retried up to
   `becpg.embedding.max-attempts` times, with a pause doubling from `initial-backoff-ms` to `max-backoff-ms`; a refusal
   (other 4xx, wrong count or dimension of vectors) is not retried. In both cases the entities keep their previous
   vector until their next change.

`embeddingBacklog` in `GET /becpg/api/v1/status` is the number of documents waiting (queue plus the batch in progress),
`null` when the vectors are disabled.

## becpg-ai endpoint

`POST /internal/ai/embed`, `{"texts": [...]}` → `{"model", "dimension", "vectors"}` (one vector per text, same order).
400 on an empty batch, more than `ai.internal.embed.max-batch-size` (64) texts, a blank text or a text longer than
`ai.internal.embed.max-text-length` (8192); 503 without embedding model; 502 when the provider fails. Authentication on
its own stateless chain: the service token `ai.internal.auth.token` as the whole `Authorization` header value (indexer),
or the user's beCPG ticket (`BECPG_TICKET`, repository). The model is
`fr.becpg.ai.embedding.TextEmbeddingService.model` (default `google_ai_gemini:gemini-embedding-2`), the dimension
`ai.internal.embed.dimension` (768), requested from the provider.

## Hybrid AI search (repository)

With `becpg.search.hybrid.enabled=true` and the Elasticsearch subsystem, `/becpg/remote/ai/search?query=<plain text>`
(no AFTS field syntax, no advanced criteria body) runs:

1. the lexical search exactly as before;
2. a k-NN search through the same subsystem path (`BeCPGQueryBuilder.andKnn`): the subsystem query (AFTS type and
   exclusions, permissions, alive and tenant filters) becomes the `filter` of the `knn` query, so the k-NN candidates are
   filtered by ACL, tenant and type inside the graph search (efficient filtering, not post-filtering);
3. a reciprocal rank fusion of both rankings (`1 / (rank-constant + rank)`), then the entities whose code, ERP code or
   EAN equals the query are put first.

The query vector comes from becpg-ai with the user's ticket. When becpg-ai cannot be reached, the lexical result is
returned unchanged.

## Settings

| Property | Default | |
|---|---|---|
| `becpg.embedding.enabled` | `false` | entity vectors |
| `becpg.embedding.ai-url` | empty | becpg-ai base URL |
| `becpg.embedding.ai-token` | empty | becpg-ai `ai.internal.auth.token` |
| `becpg.embedding.dimension` | 768 | must equal `ai.internal.embed.dimension` |
| `becpg.embedding.entity-types` | finished, semi-finished, local semi-finished, raw material, packaging material, packaging kit, resource, supplier, client, specification | |
| `becpg.embedding.text-source` | `repository` | `repository` (aspects of the AI channel) or `index` |
| `becpg.embedding.text-fields` | see above | `text-source=index` |
| `becpg.embedding.max-text-length` | 4000 | characters |
| `becpg.embedding.batch-size` | 32 | texts per becpg-ai request |
| `becpg.embedding.queue-capacity` | 20000 | documents waiting |
| `becpg.embedding.offer-timeout-ms` | 0 | back-pressure on the step when the queue is full |
| `becpg.embedding.poll-interval-ms` | 1000 | |
| `becpg.embedding.request-timeout-ms` | 30000 | |
| `becpg.embedding.max-attempts` | 5 | |
| `becpg.embedding.initial-backoff-ms` / `max-backoff-ms` | 1000 / 60000 | |
| `becpg.embedding.encoder` | `fp16` | `none` for 32-bit floats |
| `becpg.embedding.hnsw-m` / `hnsw-ef-construction` | 16 / 128 | |
| `becpg.embedding.identity-check-interval-ms` | 60000 | |

Repository (`alfresco-global.properties`): `becpg.search.hybrid.enabled=false`, `becpg.search.hybrid.k=50`,
`becpg.search.hybrid.rank-constant=60`, `becpg.search.hybrid.exact-match-fields=bcpg:code,bcpg:erpCode,bcpg:eanCode`;
the becpg-ai URL is the existing `beCPG.ai.serverUrl`.

## How to enable

1. **OpenSearch with the k-NN plugin.** The low-memory image `becpg/images/opensearch-slim` removes every plugin: the
   vectors cannot be used with it (the worker logs one ERROR and switches itself off). Build it with
   `--build-arg KEEP_PLUGINS=opensearch-knn` (tag `<version>-knn`): idle, with a 512 MB heap, it takes the same memory as
   the plugin-less image (751 against 749 MiB on bench-host); the graphs then take the native memory of the sizing below.
2. **`index.knn: true` on the content index.** It is a static setting and the repository creates the index, so install
   an index template **before** the index is created (on an existing index: recreate it and reindex):

   ```
   PUT _index_template/becpg-knn
   { "index_patterns": ["alfresco"], "priority": 500,
     "template": { "settings": { "index.knn": true } } }
   ```
3. **becpg-ai**: set `ai.internal.auth.token` (a long random secret) and check that the embedding model has a provider
   key; give the same token to the indexer (`becpg.embedding.ai-token`) with `becpg.embedding.ai-url`.
4. Indexer: `becpg.embedding.enabled=true`. Existing entities get their vector when they change; to give one to every
   entity without a reindex, run the admin action `embed-backfill` (`POST /becpg/api/v1/actions`
   `{"action": "embed-backfill"}`, admin role): it pages through the documents of the entity types and queues them,
   waiting for room instead of dropping; the fingerprint makes a second run cost one read per entity and no becpg-ai
   call. One run at a time (409 while one runs), 501 when the vectors are disabled.
5. Repository: `becpg.search.hybrid.enabled=true` (Elasticsearch subsystem only; ignored on Solr).
6. Measure with `becpg/poc/recall-bench.py` (lexical, knn, hybrid recall@k on a queries file) before switching on in
   production.

## Sizing

Faiss HNSW keeps the graph off-heap, in the k-NN native memory (`knn.memory.circuit_breaker.limit`, 50 % of the memory
left to the JVM by default). Estimate: `1.1 × (bytes per component × dimension + 8 × m) × documents`.

| Per 100 000 entities, 768 dimensions, m = 16 | Native memory | Disk (graph + `_source`) |
|---|---|---|
| fp16 (default) | about 185 MB | about 0.2 GB graph + about 0.4 GB of vectors in `_source` (compressed) |
| fp32 (`encoder=none`) | about 350 MB | about 0.35 GB graph + the same `_source` |

becpg-ai: one request per 32 changed entities; a full backfill of 100 000 entities is about 3 100 requests and, with
about 60 tokens per text, 6 million embedding tokens. These calls are not metered per user in becpg-ai (no user call
owns them).

## Dev copy POC (December 2026)

`becpg/poc/vector/` (README there): OpenSearch 2.19.1 with opensearch-knn, Ollama `embeddinggemma` (768 dimensions, CPU,
no data leaves the host) behind a stand-in of `/internal/ai/embed`, the entity and characteristic documents of the
dev copy, the two texts above and the four ranking modes. Measured on bench-host (16 cores, 6 given to Ollama):

| | |
|---|---|
| Vectors, 3 280 raw materials | 18 texts/s (L7 text, 85 characters), 13.5 texts/s (enriched, 159 characters) |
| Query | embedding 85 ms (CPU), filtered k-NN 5 to 25 ms, lexical 20 to 25 ms |

What it showed:

- k-NN wins where the words differ: another language (`Süßungsmittel` finds the sugars, lexical finds nothing), a
  typo, a near synonym (`source de protéines végétales`: pea and wheat proteins, lexical: spring water).
- The enriched text finds raw materials by the function of their ingredients (`émulsifiant`: an E471 named by its code).
- A subjective query (`plus onctueux`) fails in every mode: the pectins and thickeners rank 150 to 500. Entities whose
  text says nothing (`Essai`, `Raw material 1`) are close to every query, and the fusion brings them into the
  lexical results. Rewritten by an agent into functions and ingredients (`épaississant gélifiant texturant : pectine,
  amidon, gomme xanthane...`), the hybrid ranking is right. The reasoning belongs to the LLM (Chef, MCP client), the
  index brings the recall.
- Duplicates: 734 pairs of raw materials above a cosine of 0.95, mostly copies, versions and supplier variants:
  candidates to review, not a decision.

## Limits

- Field security rules: the vector mixes the text fields; the hybrid search applies the same "queried fields readable"
  filter as the lexical one, but a user who may not read `cm:description` can still find an entity through words of its
  description. Remove from `text-fields` any property protected by field security on an instance.
- A model change is detected after the first batch answered by the new model; until every entity has changed or been
  reindexed, vectors of two models coexist (compare `emb_model`).
- The bench reads the index directly (no permission filter).
