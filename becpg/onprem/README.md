# OpenSearch search on premise (#35261)

`docker-compose.search.yml` adds the OpenSearch search to a beCPG installation on premise: a low-memory
OpenSearch and the beCPG indexer in single-instance mode. It goes **next to** the beCPG `docker-compose.yml`
and does not change it.

| Service | Role | Exposure |
|---|---|---|
| `becpg-opensearch` | search index, without plugins (image `becpg-opensearch-slim`, built from `../images/opensearch-slim`) | no published port, `internal` network only |
| `becpg-search-indexer` | reads the beCPG database and writes the index | admin UI on `127.0.0.1:8095` only |

OpenSearch has neither the security plugin nor a published port: only the containers of the `internal` network
of the beCPG stack reach it. Never publish its port 9200.

Both images are public (`europe-docker.pkg.dev/becpg-314807/becpg-docker-public`): no account is needed to pull
them.

## Memory budget

Measured on the proof of concept, one instance, during the integration test campaign (data lists and closures
indexed):

| Stack | Memory used |
|---|---|
| OpenSearch + indexer | **1.70 GiB** |
| Solr (for comparison) | 1.54 GiB |

Default limits: 1536 MiB for OpenSearch (1 GiB heap), 768 MiB for the indexer (256 MiB heap), so 2.3 GiB to
reserve. A 768 MiB heap fits in memory (1.47 GiB) but trips the OpenSearch circuit breaker under load (50 HTTP
429 refusals during the tests, none with 1 GiB). Both JVMs give the freed native memory back to the system
(`TrimNativeHeapInterval`, `MALLOC_ARENA_MAX=2`). During the switch, Solr and OpenSearch run together: plan
both budgets until Solr is removed.

## Installation and switch

The repository creates the OpenSearch index when it starts, and the indexer waits for that index: installing
and switching go together. Until the first indexing ends, the beCPG search is incomplete: switch outside
business hours.

In the folder of the beCPG stack (the one of `docker-compose.yml`):

1. Copy `docker-compose.search.yml` into this folder, and append the lines of `.env.example` to the beCPG
   `.env`. Docker Compose only reads the `.env` of the project folder: they cannot live in a separate file.
   Generate the three secrets with `openssl rand -hex 24` and set `BECPG_SEARCH_INDEXER_VERSION`.
   `BECPG_DB_USER`, `BECPG_DB_PWD` and `SOLR_SHARED_SECRET` come from the existing `.env`. The beCPG image of
   the indexer carries the MySQL driver and the beCPG files it reads (`becpg/images/indexer` of this
   repository): nothing else to provide.

2. Append to `BECPG_EXTRA_PARAMS`, on the same line, the options of the last line of `.env.example`. They
   replace the `solr6` subsystem with `elasticsearch`, name the index `becpg`, enable the exact search
   (`=field:value`) on texts and keep the Solr tracking endpoints (`search.solrTrackingSupport.enabled=true`),
   whose models the indexer reads and which keep Solr up to date for a rollback.

3. Check the merged configuration, then start: the repository restarts with its new options, OpenSearch and
   the indexer start.

   ```bash
   docker compose -f docker-compose.yml -f docker-compose.search.yml config -q
   docker compose -f docker-compose.yml -f docker-compose.search.yml up -d
   ```

4. Follow the indexing in the admin UI (see "Administration"): the search is complete when the lag of the
   instance drops to zero. Then check an advanced search and a search by code in beCPG.

**Back to Solr**: remove the options from `BECPG_EXTRA_PARAMS` and run
`docker compose -f docker-compose.yml -f docker-compose.search.yml up -d becpg` again. The beCPG `solr` service
keeps following the repository while it runs: keep Solr during the trial period, then stop it
(`docker compose stop solr`) and remove the service once the switch is validated.

## Reindexing

Every command runs from the beCPG folder. Shortcut used below:

```bash
alias dcs='docker compose -f docker-compose.yml -f docker-compose.search.yml'
```

**In place, without downtime**: rewrites every node while the scheduler is paused, the index stays
searchable. From the admin UI (`admin` account, `reindex-from` action), or with curl, which asks for the
`BECPG_SEARCH_ADMIN_PASSWORD` password:

```bash
curl -sf -u admin -X POST -H 'Content-Type: application/json' \
  -d '{"action":"reindex-from","fromTime":1}' http://127.0.0.1:8095/becpg/api/v1/actions
```

**From empty** (damaged index, mapping change): the search is incomplete until the end.

```bash
dcs stop becpg-search-indexer
dcs exec becpg-opensearch curl -sf -X DELETE \
  "http://localhost:9200/becpg,becpg-archive,alfresco-reindex-state,alfresco-reindex-dead-letter"
dcs restart becpg          # the repository creates its indices again
dcs start becpg-search-indexer
```

## Backup: snapshots on disk

The snapshots go to the `becpg_opensearch_snapshots` volume, or to the host folder named by
`BECPG_SEARCH_SNAPSHOT_DIR` (preferably under the folder the server already backs up). The image does not
include Snapshot Management: the host crontab schedules them.

Declare the snapshot repository, once:

```bash
dcs exec becpg-opensearch curl -sf -X PUT http://localhost:9200/_snapshot/backup \
  -H 'Content-Type: application/json' \
  -d '{"type":"fs","settings":{"location":"/usr/share/opensearch/snapshots","compress":true}}'
```

Daily snapshot and removal after 14 days (crontab of the user who runs the stack, replace `<beCPG folder>`):

```cron
30 2 * * * cd <beCPG folder> && docker compose -f docker-compose.yml -f docker-compose.search.yml exec -T becpg-opensearch curl -sf -X PUT "http://localhost:9200/_snapshot/backup/becpg-$(date +\%F)?wait_for_completion=true" -H 'Content-Type: application/json' -d '{"indices":"*,-.*","include_global_state":false}' >/dev/null
45 2 * * * cd <beCPG folder> && docker compose -f docker-compose.yml -f docker-compose.search.yml exec -T becpg-opensearch curl -sf -X DELETE "http://localhost:9200/_snapshot/backup/becpg-$(date -d '14 days ago' +\%F)" >/dev/null
```

The state indices of the indexer are part of the snapshot: once restored, the indexer resumes from the
watermark of the snapshot and catches up with the transactions that happened since.

**Restore**:

```bash
dcs exec becpg-opensearch curl -sf "http://localhost:9200/_cat/snapshots/backup?v"
dcs stop becpg-search-indexer
dcs exec becpg-opensearch curl -sf -X DELETE \
  "http://localhost:9200/becpg,becpg-archive,alfresco-reindex-state,alfresco-reindex-dead-letter"
dcs exec becpg-opensearch curl -sf -X POST \
  "http://localhost:9200/_snapshot/backup/<snapshot>/_restore?wait_for_completion=true" \
  -H 'Content-Type: application/json' -d '{"indices":"*,-.*","include_global_state":false}'
dcs start becpg-search-indexer
```

If the snapshot is more than 24 hours old, rewrite from its date afterwards (`reindex-from` action with
`fromTime` in epoch milliseconds): the indexer does not go back further than 24 hours on its own.

Without a snapshot, a reindex from empty gives the same index, only slower: the beCPG database stays the source
of truth, and its backup is enough to rebuild the search.

## Administration

The indexer UI listens on `http://127.0.0.1:8095/becpg-admin/` of the server only. From a workstation:
`ssh -L 8095:127.0.0.1:8095 <server>`, then `http://localhost:8095/becpg-admin/`. Two accounts: `read`
(viewing) and `admin` (actions), with the passwords of the `.env`.

OpenSearch state:

```bash
dcs exec becpg-opensearch curl -sf "http://localhost:9200/_cluster/health?pretty"
dcs exec becpg-opensearch curl -sf "http://localhost:9200/_cat/indices?v"
```

## Notes

- The health check of the indexer relies on `curl` in the Alfresco base image.
