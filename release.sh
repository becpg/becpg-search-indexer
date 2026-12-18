#!/bin/bash
# Release of becpg-search-indexer (#35261), run from master once the release review is GO.
#
# The Maven version stays the upstream Alfresco one (5.11.0-A.x-SNAPSHOT): renumbering every module would
# conflict at each upstream merge. The beCPG release number lives in _VERSION of cloudbuild.delivery.yaml:
#
#   1. tag the current commit with _VERSION (e.g. 1.0.0) and push that tag only: the upstream tags
#      (5.x.y, 5.x.y-A.n) are in the local history and must never reach origin;
#   2. the tag starts the delivery build (trigger becpg-search-indexer-delivery), which publishes
#      becpg-search-indexer:<version> and becpg-opensearch:<OpenSearch version>-<version>;
#   3. append the release block to CHANGELOG.md, raise _VERSION to the next build, commit and push.
#
# Numbering: <major>.<minor>.<build>. The build is raised by this script; a new major or minor (a new
# upstream base or a breaking change of the index) is set by hand in cloudbuild.delivery.yaml.
# The beCPG majors stay below 5 so that a release tag never looks like an upstream one: the delivery
# trigger only fires on ^[0-4]\.[0-9]+\.[0-9]+$.

set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")"

BRANCH=master
REMOTE=origin
DELIVERY=cloudbuild.delivery.yaml

if [[ "$(git branch --show-current)" != "${BRANCH}" ]]; then
  echo "Release from ${BRANCH} only (current: $(git branch --show-current))" >&2
  exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo "The working tree has uncommitted changes" >&2
  exit 1
fi

git fetch "${REMOTE}" "${BRANCH}"
if [[ "$(git rev-parse HEAD)" != "$(git rev-parse "${REMOTE}/${BRANCH}")" ]]; then
  echo "${BRANCH} differs from ${REMOTE}/${BRANCH}: push or pull first" >&2
  exit 1
fi

SCM_TAG=$(sed -n 's/^  _VERSION: *\([0-9][0-9.]*\)$/\1/p' "${DELIVERY}")
if [[ ! "${SCM_TAG}" =~ ^[0-4]\.[0-9]+\.[0-9]+$ ]]; then
  echo "_VERSION of ${DELIVERY} is '${SCM_TAG}', expected <major>.<minor>.<build> with a major below 5" >&2
  exit 1
fi
if git rev-parse -q --verify "refs/tags/${SCM_TAG}" > /dev/null; then
  echo "Tag ${SCM_TAG} already exists" >&2
  exit 1
fi

# Previous beCPG release: the latest reachable tag of the beCPG numbering. The first release has none and
# lists the commits since the last upstream tag of the history.
PREVIOUS_SCM_TAG=$(git describe --tags --abbrev=0 --match '[0-4].*' --exclude '*-*' HEAD 2>/dev/null \
  || git describe --tags --abbrev=0 HEAD 2>/dev/null || true)

if [[ -n "${PREVIOUS_SCM_TAG}" ]]; then
  CHANGES=$(git log --no-merges --pretty="* %s" "${PREVIOUS_SCM_TAG}..HEAD")
else
  echo "No previous tag found, listing the whole history"
  CHANGES=$(git log --no-merges --pretty="* %s" HEAD)
fi
CUR_CHANGE_DATE=$(LC_ALL=C date)

git tag -a "${SCM_TAG}" -m "[Release] becpg-search-indexer ${SCM_TAG}"
git push "${REMOTE}" "refs/tags/${SCM_TAG}"

last_digit="${SCM_TAG##*.}"
NEXT_SCM_TAG="${SCM_TAG%.*}.$((last_digit + 1))"

echo "**********************************************************"
echo "🎁 Release notes : ${SCM_TAG} (previous: ${PREVIOUS_SCM_TAG:-none})"
echo "**********************************************************"
printf '%s\n' "${CHANGES}"

printf '\n## [ %s ] - %s\n\n%s\n\n' "${SCM_TAG}" "${CUR_CHANGE_DATE}" "${CHANGES}" >> CHANGELOG.md

sed -i "s/^  _VERSION: ${SCM_TAG}$/  _VERSION: ${NEXT_SCM_TAG}/" "${DELIVERY}"

git add "${DELIVERY}" CHANGELOG.md
git commit -m "[skip ci][Release]: Update CHANGELOG.md for ${SCM_TAG} release"
git push "${REMOTE}" "${BRANCH}"
