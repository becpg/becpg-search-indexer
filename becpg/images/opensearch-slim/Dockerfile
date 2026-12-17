# OpenSearch without the bundled plugins: the Alfresco index only uses built-in analysis (stemmer, stop,
# word_delimiter_graph, multiplexer), and every plugin costs heap, threads and system indices. The
# performance analyzer plugin also starts a second JVM.
#
# KEEP_PLUGINS keeps some of them, space separated: "opensearch-knn" for the entity vectors (L7, becpg/docs/vectors.md),
# built as becpg-opensearch-slim:<version>-knn. The k-NN graphs live off-heap: give the container room above the heap.
FROM opensearchproject/opensearch:2.19.9
ARG KEEP_PLUGINS=""
RUN for i in 1 2 3 4 5; do \
      for p in $(bin/opensearch-plugin list); do \
        case " ${KEEP_PLUGINS} " in *" $p "*) ;; *) bin/opensearch-plugin remove --purge "$p" >/dev/null 2>&1 || true ;; esac; \
      done; \
    done; \
    test "$(bin/opensearch-plugin list | sort | tr '\n' ' ' | sed 's/ $//')" = "$(echo ${KEEP_PLUGINS} | tr ' ' '\n' | sort | tr '\n' ' ' | sed 's/ $//')"
