#!/usr/bin/env bash
# Runs integration test methods one by one through the beCPG test webscript and prints one line per method.
set -u
export LC_ALL=C
BASE=${BASE:-http://localhost:8081/alfresco/service}
while read -r m; do
  [ -z "$m" ] && continue
  start=$(date +%s.%N)
  out=$(curl -s -u admin:becpg --max-time 900 "$BASE/testing/test.xml?clazz=${m//#/%23}")
  end=$(date +%s.%N)
  res=$(echo "$out" | grep -o "<result>[A-Z]*</result>" | head -1 | sed 's/<[^>]*>//g')
  msg=$(echo "$out" | grep -o "<message>[^<]*</message>" | head -1 | sed 's/<[^>]*>//g' | cut -c1-200)
  printf "%s\t%s\t%.1f\t%s\n" "${res:-NONE}" "$m" "$(echo "$end - $start" | bc)" "$msg"
done
