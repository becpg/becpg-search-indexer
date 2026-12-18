# OpenSearch of a SaaS cell (#35261): the security plugin, Index Management (Snapshot Management) and its job
# scheduler, k-NN for the entity vectors of the hybrid search, plus repository-gcs for the snapshots. The other
# bundled plugins cost heap, threads and system indices. The k-NN graphs live off-heap: the container keeps room
# above the heap (OPENSEARCH_MEM twice OPENSEARCH_HEAP in becpg-saas).
#   docker build -t europe-docker.pkg.dev/becpg-314807/becpg-docker/becpg-opensearch:2.19.9 becpg/images/opensearch
FROM opensearchproject/opensearch:2.19.9
RUN for i in 1 2 3 4 5; do \
      for p in $(bin/opensearch-plugin list); do \
        case "$p" in \
          opensearch-security|opensearch-index-management|opensearch-job-scheduler|opensearch-knn) ;; \
          *) bin/opensearch-plugin remove --purge "$p" >/dev/null 2>&1 || true ;; \
        esac; \
      done; \
    done; \
    bin/opensearch-plugin install --batch repository-gcs; \
    test "$(bin/opensearch-plugin list | wc -l)" -eq 5
