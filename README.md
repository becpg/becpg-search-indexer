# beCPG Search Indexer

[![License](https://img.shields.io/badge/license-LGPL--3.0-blue.svg)](LICENSE.txt)

The search indexer of [beCPG](https://github.com/becpg/becpg-community), the open source PLM for food,
beverage and cosmetics. From beCPG 26.3 it keeps the beCPG repository indexed in
[OpenSearch](https://opensearch.org/), which replaces Apache Solr as the default search engine.

It is a fork of [Alfresco Community Search](https://github.com/Alfresco/alfresco-community-search)
(LGPL v3), the Elasticsearch/OpenSearch indexer of Alfresco Community Edition, extended for the beCPG
entities. The upstream documentation is kept in [README-ALFRESCO.md](README-ALFRESCO.md).

## What beCPG adds

- **Data lists nested on their entity**: composition, packaging, nutrients, allergens... are indexed with
  the product, so a search can match a data list line; a line change updates the entity in place.
- **Pre-computed closures**: where-used, collections and specifications, with a durable backlog for the
  large cascades ([becpg/docs/datalists-closures.md](becpg/docs/datalists-closures.md)).
- **Multilingual properties** indexed in every locale they hold.
- **Association and data list labels** in the entity text.
- **Several repositories per indexer** (one index per instance), with a small admin UI
  ([becpg/docs/multi-instance.md](becpg/docs/multi-instance.md)).
- **Entity vectors** (optional, off by default) for the hybrid search and the similar products of beCPG
  ([becpg/docs/vectors.md](becpg/docs/vectors.md)).

The beCPG code lives in `becpg-search-indexer-extensions` (package `fr.becpg.search.indexer`). The few
upstream files it changes carry a `beCPG:` comment.

## Images

Each release publishes, readable without an account:

| Image | Content |
|---|---|
| `europe-docker.pkg.dev/becpg-314807/becpg-docker-public/becpg-search-indexer:<version>` | the indexer, with the MySQL driver and the beCPG configuration (`becpg/images/indexer`) |
| `europe-docker.pkg.dev/becpg-314807/becpg-docker-public/becpg-opensearch-slim:<OpenSearch version>` | OpenSearch without its bundled plugins, the one the indexer is validated with (`becpg/images/opensearch-slim`) |

Versions are listed in [CHANGELOG.md](CHANGELOG.md).

## Running it

- **With beCPG Community**: `./run.sh build_start` of [becpg-community](https://github.com/becpg/becpg-community)
  starts OpenSearch and the indexer next to the repository; `./run.sh reindex` rewrites the whole index.
- **On an existing beCPG installation**: follow [becpg/onprem/README.md](becpg/onprem/README.md), which adds
  OpenSearch and the indexer next to the beCPG `docker-compose.yml` and switches the repository from Solr.

## Building

Java 21 and Maven, then Docker for the images:

```bash
./mvnw -P docker-image install
becpg/ci/build-images.sh <registry> <indexer tag> <opensearch tag>
```

The unit tests run with the build; the integration tests need Docker (Testcontainers).

## Licence

LGPL v3, like the upstream project: see [LICENSE.txt](LICENSE.txt) and [LICENSE-GPL-3.0.txt](LICENSE-GPL-3.0.txt).
Third-party components are listed in [ATTRIBUTION-NOTICE.MD](ATTRIBUTION-NOTICE.MD) and
[becpg/NOTICE.md](becpg/NOTICE.md); the licensing review is in [becpg/LICENSING.md](becpg/LICENSING.md).
"Alfresco" and "OpenSearch" are trademarks of their owners; this project is not an official product of either.

## Contributing

Issues and pull requests are welcome; see the
[contributing guide](https://github.com/becpg/.github/blob/main/CONTRIBUTING.md) and the
[security policy](https://github.com/becpg/.github/blob/main/SECURITY.md). Generic fixes to the upstream
modules are also offered to Alfresco Community Search.
