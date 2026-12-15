#!/usr/bin/env bash
# Runs the same search measures on a running stack: the search ITs, a query latency sample and the resources.
#   measure.sh <label> <repository base url> <compose project> <index size command>
set -u
export LC_ALL=C
LABEL=$1; REPO=$2; PROJECT=$3; INDEX_SIZE_CMD=$4
DIR=$(cd "$(dirname "$0")" && pwd)
OUT=/tmp/measure_$LABEL
mkdir -p "$OUT"

echo "fr.becpg.test.repo.security.SecurityServiceIT#testDefaultReadOnly" | BASE=$REPO/service "$DIR/run_its.sh" > "$OUT/init.tsv"
start=$(date +%s)
BASE=$REPO/service "$DIR/run_its.sh" < "$DIR/search_methods2.txt" > "$OUT/its.tsv"
echo "its_total_s $(( $(date +%s) - start ))" > "$OUT/summary.txt"
echo "its_success $(grep -c '^SUCCESS' "$OUT/its.tsv") / $(wc -l < "$OUT/its.tsv")" >> "$OUT/summary.txt"

# Query latency: each query 30 times through the beCPG webscripts and the public search API (Lucene, always the index)
lat() {
  local name=$1 url=$2 body=${3:-}
  for i in $(seq 1 30); do
    if [ -n "$body" ]; then
      curl -s -o /dev/null -w "%{time_total}\n" -u admin:becpg -H "Content-Type: application/json" -X POST "$url" -d "$body"
    else
      curl -s -o /dev/null -w "%{time_total}\n" -u admin:becpg "$url"
    fi
  done | sort -n | awk -v n="$name" '{a[NR]=$1} END {printf "%s p50=%.0fms p95=%.0fms\n", n, a[int(NR*0.5)]*1000, a[int(NR*0.95)]*1000}'
}
API=$REPO/api/-default-/public/search/versions/1/search
{
  lat search_term_MP "$REPO/service/becpg/search?site=&term=MP*&tag=&maxResults=251&sort=&query=&repo=true&metadataFields=bcpg_legalName"
  lat search_term_produit "$REPO/service/becpg/search?site=&term=produit&tag=&maxResults=251&sort=&query=&repo=true&metadataFields=bcpg_legalName"
  lat autocomplete_product "$REPO/service/becpg/autocomplete/product?q=ra"
  lat autocomplete_nut "$REPO/service/becpg/autocomplete/targetassoc/associations/bcpg:nut?q=pro"
  lat lucene_type "$API" '{"query":{"query":"TYPE:\"bcpg:finishedProduct\"","language":"lucene"},"paging":{"maxItems":50}}'
  lat lucene_text "$API" '{"query":{"query":"TEXT:\"produit\"","language":"lucene"},"paging":{"maxItems":50}}'
  lat lucene_path "$API" '{"query":{"query":"PATH:\"/app:company_home/cm:System//*\"","language":"lucene"},"paging":{"maxItems":50}}'
} >> "$OUT/summary.txt"

docker stats --no-stream --format "{{.Name}} {{.MemUsage}} {{.CPUPerc}}" | grep "^$PROJECT" >> "$OUT/summary.txt"
echo "index $(eval "$INDEX_SIZE_CMD")" >> "$OUT/summary.txt"
cat "$OUT/summary.txt"
