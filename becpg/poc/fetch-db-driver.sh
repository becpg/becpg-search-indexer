#!/usr/bin/env bash
# Downloads the MySQL JDBC driver mounted into the indexer container (see docker-compose.yml).
set -euo pipefail

MYSQL_CONNECTOR_VERSION=9.1.0
DRIVER_DIR="$(dirname "${BASH_SOURCE[0]}")/db-drivers"
DRIVER_JAR="mysql-connector-j-${MYSQL_CONNECTOR_VERSION}.jar"

mkdir -p "${DRIVER_DIR}"
curl -sfL -o "${DRIVER_DIR}/${DRIVER_JAR}" \
  "https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/${MYSQL_CONNECTOR_VERSION}/${DRIVER_JAR}"
echo "Driver downloaded to ${DRIVER_DIR}/${DRIVER_JAR}"
