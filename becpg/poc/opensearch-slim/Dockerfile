# OpenSearch without the bundled plugins: the Alfresco index only uses built-in analysis (stemmer, stop,
# word_delimiter_graph, multiplexer), and every plugin costs heap, threads and system indices. The
# performance analyzer plugin also starts a second JVM. Vectors will bring opensearch-knn back.
FROM opensearchproject/opensearch:2.19.1
RUN for i in 1 2 3 4 5; do \
      for p in $(bin/opensearch-plugin list); do bin/opensearch-plugin remove --purge "$p" >/dev/null 2>&1 || true; done; \
    done; \
    test -z "$(bin/opensearch-plugin list)"
