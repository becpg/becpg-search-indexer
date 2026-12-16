#!/usr/bin/env bash
# Builds the three beCPG images of the indexer (#35261), used by cloudbuild.yaml and cloudbuild.delivery.yaml.
#
#   becpg/ci/build-images.sh <registry> <indexer tag> <opensearch tag>
#
# Run from the repository root, after `mvn -P docker-image install`, which stages the Alfresco distribution
# image (Dockerfile, application jar, licenses) under target/classes/docker/batch-indexing.
#
#   <registry>/becpg-search-indexer:<indexer tag>     becpg/images/indexer/Dockerfile on top of the distribution
#   <registry>/becpg-opensearch:<opensearch tag>      becpg/images/opensearch/Dockerfile (SaaS cells: security,
#                                                     Index Management, repository-gcs)
#   <registry>/becpg-opensearch-slim:<opensearch tag> becpg/images/opensearch-slim/Dockerfile (on-premise: no plugin)
#
# The distribution image itself is only an intermediate layer: it is tagged locally and never pushed.
set -euo pipefail

if [[ $# -ne 3 ]]; then
  echo "Usage: $0 <registry> <indexer tag> <opensearch tag>" >&2
  exit 1
fi
REGISTRY=$1
INDEXER_TAG=$2
OPENSEARCH_TAG=$3

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

DIST_DIR=alfresco-elasticsearch-batch-indexing-distribution/target/classes/docker/batch-indexing
if [[ ! -f "${DIST_DIR}/Dockerfile" ]]; then
  echo "No distribution Dockerfile in ${DIST_DIR}: run mvn -P docker-image install first" >&2
  exit 1
fi
DIST_IMAGE="becpg-search-indexer-distribution:${INDEXER_TAG}"

# --pull refreshes the base images, so every build picks up the security updates of its base.
docker build --pull -t "${DIST_IMAGE}" "${DIST_DIR}"
docker build \
  --build-arg "INDEXER_IMAGE=${DIST_IMAGE}" \
  -t "${REGISTRY}/becpg-search-indexer:${INDEXER_TAG}" \
  -f becpg/images/indexer/Dockerfile becpg
docker build --pull \
  -t "${REGISTRY}/becpg-opensearch:${OPENSEARCH_TAG}" \
  becpg/images/opensearch
docker build --pull \
  -t "${REGISTRY}/becpg-opensearch-slim:${OPENSEARCH_TAG}" \
  becpg/images/opensearch-slim
