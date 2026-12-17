# beCPG image of the indexer (#35261): the distribution image plus the MySQL driver, fetched at build time as the
# beCPG core image does, and the beCPG files read from /opt/becpg. Build context: becpg/.
#   docker build --build-arg INDEXER_IMAGE=<distribution image> \
#     -t europe-docker.pkg.dev/becpg-314807/becpg-docker/becpg-search-indexer:<version> -f becpg/images/indexer/Dockerfile becpg
ARG INDEXER_IMAGE
FROM ${INDEXER_IMAGE}
ARG MYSQL_CONNECTOR=9.1.0
# /opt/db-drivers is a VOLUME of the base image, where build changes do not persist: the driver goes to
# /opt/becpg/lib, which PropertiesLauncher reads through LOADER_PATH.
RUN mkdir -p /opt/becpg/lib && curl -sfL -o /opt/becpg/lib/mysql-connector-j-${MYSQL_CONNECTOR}.jar \
      https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/${MYSQL_CONNECTOR}/mysql-connector-j-${MYSQL_CONNECTOR}.jar
# The upstream base image is pinned to a digest whose system packages are no longer patched: bring them up to
# date so the delivery scan does not fail on fixed vulnerabilities (ca-certificates, openssl, krb5...).
RUN dnf -y upgrade --refresh && dnf clean all && rm -rf /var/cache/dnf
ENV LOADER_PATH=/opt/becpg/lib
COPY poc/config/ /opt/becpg/
# The SaaS pods run as 1000; the distribution image declares no user.
USER 1000
