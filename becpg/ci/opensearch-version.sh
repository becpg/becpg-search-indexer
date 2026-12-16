#!/usr/bin/env bash
# Prints the OpenSearch version of becpg/images/opensearch/Dockerfile (the tag of its FROM line).
# The becpg-opensearch image is tagged <OpenSearch version>-<release>, e.g. 2.19.1-1.0.0: the OpenSearch
# version stays readable in the becpg-saas channel, and each delivery gets its own immutable tag.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
version=$(sed -n 's#^FROM opensearchproject/opensearch:\([0-9][0-9.]*\)$#\1#p' becpg/images/opensearch/Dockerfile)
if [[ -z "${version}" ]]; then
  echo "No 'FROM opensearchproject/opensearch:<version>' line in becpg/images/opensearch/Dockerfile" >&2
  exit 1
fi
slim=$(sed -n 's#^FROM opensearchproject/opensearch:\([0-9][0-9.]*\)$#\1#p' becpg/images/opensearch-slim/Dockerfile)
if [[ "${slim}" != "${version}" ]]; then
  echo "becpg/images/opensearch-slim/Dockerfile is on OpenSearch '${slim}', becpg/images/opensearch/Dockerfile on '${version}': align them" >&2
  exit 1
fi
echo "${version}"
