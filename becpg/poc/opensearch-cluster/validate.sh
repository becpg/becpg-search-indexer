#!/usr/bin/env bash
# Checks of the 3-node TLS bench (#35261): HTTPS with the cell CA and hostname verification, cluster formed over
# TLS transport, replicas spread, survival of one node down, and, with --indexer, a one-shot reindexByIds of the
# becpg-search-indexer image over HTTPS with the PKCS12 truststore (reads the database of becpg_devcopy, writes
# only to the bench).
#
#   BENCH_ADMIN_PASSWORD=... ./validate.sh [--indexer]
set -euo pipefail
cd "$(dirname "$0")"
: "${BENCH_ADMIN_PASSWORD:?export BENCH_ADMIN_PASSWORD}"
PROJECT=becpg_osha
URL=https://localhost:19200

api() {
    curl -sS --fail-with-body --cacert certs/ca.crt -u "admin:${BENCH_ADMIN_PASSWORD}" -H "Content-Type: application/json" "$@"
}

pass() { printf 'PASS %s\n' "$*"; }
fail() { printf 'FAIL %s\n' "$*"; exit 1; }

wait_status() {
    local wanted="$1" nodes="$2"
    for _ in $(seq 1 60); do
        # wait_for_status=yellow is also met by green.
        if api "${URL}/_cluster/health?wait_for_status=${wanted}&wait_for_nodes=${nodes}&timeout=5s" 2>/dev/null \
            | grep -qE "\"status\":\"(${wanted}|green)\""; then
            return 0
        fi
        sleep 5
    done
    return 1
}

wait_status green 3 || fail "cluster not green with 3 nodes"
pass "cluster green, 3 nodes joined over TLS transport (nodes_dn CN=becpg-opensearch,O=beCPG)"
api "${URL}/_cat/nodes?h=name,cluster_manager&s=name"

if curl -sS -o /dev/null --max-time 5 "http://localhost:19200/" 2>/dev/null; then
    fail "plain HTTP answered"
fi
pass "plain HTTP refused"
if curl -sS -o /dev/null --max-time 5 -u "admin:${BENCH_ADMIN_PASSWORD}" "${URL}/" 2>/dev/null; then
    fail "HTTPS accepted without the CA"
fi
pass "HTTPS needs the cell CA (no public trust)"
if curl -sS -o /dev/null --max-time 5 --cacert certs/ca.crt --resolve "wrong-name:19200:127.0.0.1" -u "admin:${BENCH_ADMIN_PASSWORD}" "https://wrong-name:19200/" 2>/dev/null; then
    fail "hostname not checked"
fi
pass "hostname verified against the SAN"

api -X PUT "${URL}/_index_template/becpg" -d '{"index_patterns":["becpg-*"],"priority":1,"template":{"settings":{"index.auto_expand_replicas":"0-1"}}}' >/dev/null
api -X DELETE "${URL}/becpg-bench?ignore_unavailable=true" >/dev/null
api -X PUT "${URL}/becpg-bench" >/dev/null
api -X POST "${URL}/becpg-bench/_doc?refresh=true" -d '{"cm:name":"bench"}' >/dev/null
wait_status green 3 || fail "becpg-bench not green"
api "${URL}/_cat/shards/becpg-bench?h=index,shard,prirep,state,node"
[[ "$(api "${URL}/_cat/shards/becpg-bench?h=prirep" | sort | tr -d '\n ')" == "pr" ]] || fail "expected one primary and one replica"
pass "template auto_expand_replicas 0-1: one primary and one replica on two nodes"

docker compose -p "${PROJECT}" stop becpg-opensearch-2 >/dev/null
sleep 10
wait_status yellow 2 || fail "cluster lost with one node down"
[[ "$(api "${URL}/becpg-bench/_count" | grep -o '"count":[0-9]*')" == '"count":1' ]] || fail "document not readable with one node down"
pass "one node down: cluster manager elected among two, data still readable"
docker compose -p "${PROJECT}" start becpg-opensearch-2 >/dev/null
wait_status green 3 || fail "node 2 did not rejoin"
pass "node 2 rejoined, cluster green"

[[ "${1:-}" == "--indexer" ]] || exit 0

# Database, repository URL, shared secret and mounted files (JDBC driver, beCPG lists) of the running devcopy
# indexer; the values are never printed.
envfile="$(mktemp)"
trap 'rm -f "${envfile}"' EXIT
docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' "${DEVCOPY_INDEXER:-becpg_devcopy-becpg-search-indexer-1}" \
    | grep -E '^(SPRING_DATASOURCE_(URL|USERNAME|PASSWORD)|ALFRESCO_REPOSITORY_URL|ALFRESCO_CONTENT_TRANSFORM_SHAREDSECRET|ALFRESCO_ACCEPTEDCONTENTMEDIATYPESCACHE_BASEURL|ALFRESCO_REINDEX_PREFIXESFILE|BECPG_INDEXING_EXCLUDEDTYPESFILE)=' > "${envfile}"
chmod 600 "${envfile}"
# The indexer waits for an index carrying the repository mapping: the one of the devcopy index, read-only.
docker exec "${DEVCOPY_OPENSEARCH:-becpg_devcopy-opensearch-1}" curl -sS "localhost:9200/becpg" \
    | python3 -c 'import json, sys
index = next(iter(json.load(sys.stdin).values()))
analysis = index["settings"]["index"].get("analysis", {})
limit = index["settings"]["index"].get("mapping", {})
print(json.dumps({"settings": {"index": {"analysis": analysis, "mapping": limit}}, "mappings": index["mappings"]}))' > certs/bench-index.json
api -X DELETE "${URL}/becpg-indexer-bench?ignore_unavailable=true" >/dev/null
api -X PUT "${URL}/becpg-indexer-bench" --data-binary @certs/bench-index.json >/dev/null
# On both networks: the devcopy database and repository, and the bench node by a name of its certificate.
docker rm -f becpg-osha-reindex >/dev/null 2>&1 || true
docker create --name becpg-osha-reindex --network "${DEVCOPY_NETWORK:-becpg_devcopy_default}" --env-file "${envfile}" \
    --volumes-from "${DEVCOPY_INDEXER:-becpg_devcopy-becpg-search-indexer-1}:ro" \
    -v "$(pwd)/certs/truststore.p12:/etc/becpg-indexer/ca/truststore.p12:ro" \
    -e JAVA_OPTS="-Xmx512m -Djavax.net.ssl.trustStore=/etc/becpg-indexer/ca/truststore.p12 -Djavax.net.ssl.trustStoreType=PKCS12 -Djavax.net.ssl.trustStorePassword=$(cat certs/truststore-password)" \
    -e SPRING_ELASTICSEARCH_URIS=https://becpg-opensearch-0:9200 -e SPRING_ELASTICSEARCH_USERNAME=admin \
    -e SPRING_ELASTICSEARCH_PASSWORD="${BENCH_ADMIN_PASSWORD}" -e ELASTICSEARCH_INDEXNAME=becpg-indexer-bench \
    -e ALFRESCO_REINDEX_DEADLETTER_INDEXNAME=becpg-indexer-bench-dlq -e BECPG_ADMIN_ENABLED=false \
    -e ALFRESCO_REINDEX_JOBNAME=reindexByIds -e ALFRESCO_REINDEX_FROMID=0 -e ALFRESCO_REINDEX_TOID=2000 \
    -e ALFRESCO_REINDEX_PAGESIZE=200 -e ALFRESCO_REINDEX_BATCHSIZE=100 \
    "${INDEXER_IMAGE:-becpg/becpg-search-indexer:poc}" >/dev/null
docker network connect "${PROJECT}_bench" becpg-osha-reindex
status=0
docker start -a becpg-osha-reindex > indexer-run.log 2>&1 || status=$?
docker rm -f becpg-osha-reindex >/dev/null
[[ "${status}" -eq 0 ]] || { tail -40 indexer-run.log; fail "one-shot indexer run failed"; }
count="$(api "${URL}/becpg-indexer-bench/_count" | grep -o '"count":[0-9]*' | cut -d: -f2)"
[[ "${count:-0}" -gt 0 ]] || { tail -40 indexer-run.log; fail "the indexer wrote nothing"; }
pass "becpg-search-indexer one-shot reindexByIds over HTTPS with the PKCS12 truststore: ${count} documents"
