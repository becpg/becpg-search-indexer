#!/usr/bin/env bash
# Growing a cell from one node to three (#35261, docs/opensearch.md of becpg-saas, "Passer une cellule à trois
# nœuds"): node 0 starts in single-node mode and holds an index, then restarts with the multi-node discovery
# while nodes 1 and 2 join; the index must survive and get its replica. Destroys the bench volumes first.
#
#   BENCH_ADMIN_PASSWORD=... ./scale-test.sh
set -euo pipefail
cd "$(dirname "$0")"
: "${BENCH_ADMIN_PASSWORD:?export BENCH_ADMIN_PASSWORD}"
PROJECT=becpg_osha
URL=https://localhost:19200

api() {
    curl -sS --fail-with-body --cacert certs/ca.crt -u "admin:${BENCH_ADMIN_PASSWORD}" -H "Content-Type: application/json" "$@"
}

wait_nodes() {
    local nodes="$1"
    for _ in $(seq 1 60); do
        if api "${URL}/_cluster/health?wait_for_status=green&wait_for_nodes=${nodes}&timeout=5s" 2>/dev/null | grep -q '"status":"green"'; then
            return 0
        fi
        sleep 5
    done
    return 1
}

docker compose -p "${PROJECT}" down -v >/dev/null 2>&1
OPENSEARCH_CONFIG=opensearch-single.yml docker compose -p "${PROJECT}" up -d becpg-opensearch-0 >/dev/null 2>&1
wait_nodes 1 || { echo "FAIL single node not green"; exit 1; }
api -X PUT "${URL}/_index_template/becpg" -d '{"index_patterns":["becpg-*"],"priority":1,"template":{"settings":{"index.auto_expand_replicas":"0-1"}}}' >/dev/null
api -X POST "${URL}/becpg-scale/_doc?refresh=true" -d '{"cm:name":"before scale-out"}' >/dev/null
echo "PASS single node green with becpg-scale"

docker compose -p "${PROJECT}" up -d --force-recreate becpg-opensearch-0 becpg-opensearch-1 becpg-opensearch-2 >/dev/null 2>&1
wait_nodes 3 || { echo "FAIL three nodes not green after the scale-out"; exit 1; }
[[ "$(api "${URL}/becpg-scale/_count" | grep -o '"count":[0-9]*')" == '"count":1' ]] || { echo "FAIL document lost"; exit 1; }
api "${URL}/_cat/shards/becpg-scale?h=prirep,state,node"
echo "PASS node 0 left single-node mode with its data, nodes 1 and 2 joined, replica allocated"
