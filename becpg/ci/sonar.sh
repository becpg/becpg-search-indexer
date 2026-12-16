#!/usr/bin/env bash
# Runs the SonarQube analysis with the properties of sonar-project.properties (#35261).
#
#   SONAR_LOGIN=<token> becpg/ci/sonar.sh [<extra maven arguments>...]
#
# The Maven scanner ignores sonar-project.properties, and the root pom is the upstream Alfresco parent:
# each property of the file is passed as -D<key>=<value> so that the project keeps its beCPG key.
# Run after the build, which leaves the compiled classes, the test reports and the JaCoCo reports.
# The upstream parent declares no Sonar plugin, so the scanner is called by its full coordinates.
set -euo pipefail

SONAR_PLUGIN=org.sonarsource.scanner.maven:sonar-maven-plugin:5.9.0.7382:sonar
cd "$(dirname "${BASH_SOURCE[0]}")/../.."

if [[ -z "${SONAR_LOGIN:-}" ]]; then
  echo "SONAR_LOGIN is not set" >&2
  exit 1
fi

properties=()
while IFS= read -r line || [[ -n "${line}" ]]; do
  case "${line}" in
    '' | '#'*) continue ;;
  esac
  properties+=("-D${line}")
done < sonar-project.properties

mvn -B -ntp "${SONAR_PLUGIN}" "${properties[@]}" \
  -Dsonar.host.url="${SONAR_HOST_URL:-https://sonar.becpg.fr}" \
  -Dsonar.token="${SONAR_LOGIN}" \
  "$@"
