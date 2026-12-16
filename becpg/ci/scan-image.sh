#!/usr/bin/env bash
# Scans a pushed image with Artifact Analysis on-demand scanning and prints its vulnerabilities.
#
#   becpg/ci/scan-image.sh <image reference> [<severities that fail the build>]
#
# The second argument is a comma separated list (e.g. CRITICAL or CRITICAL,HIGH); empty, the scan only
# reports. The service account of the build needs roles/ondemandscanning.admin.
set -euo pipefail

if [[ $# -lt 1 || $# -gt 2 ]]; then
  echo "Usage: $0 <image reference> [<severities that fail the build>]" >&2
  exit 1
fi
IMAGE=$1
FAIL_ON=${2:-}
LOCATION=${SCAN_LOCATION:-europe}

echo "Scanning ${IMAGE}"
SCAN=$(gcloud artifacts docker images scan "${IMAGE}" --remote --location="${LOCATION}" \
  --format='value(response.scan)')

gcloud artifacts docker images list-vulnerabilities "${SCAN}" --location="${LOCATION}" \
  --format='table(vulnerability.effectiveSeverity:label=SEVERITY, vulnerability.cvssScore:label=CVSS, noteName.basename():label=CVE, vulnerability.packageIssue[0].affectedPackage:label=PACKAGE, vulnerability.packageIssue[0].affectedVersion.fullName:label=INSTALLED, vulnerability.packageIssue[0].fixedVersion.fullName:label=FIXED)'

SEVERITIES=$(gcloud artifacts docker images list-vulnerabilities "${SCAN}" --location="${LOCATION}" \
  --format='value(vulnerability.effectiveSeverity)')
echo "Summary for ${IMAGE}:"
for severity in CRITICAL HIGH MEDIUM LOW; do
  printf '  %-8s %s\n' "${severity}" "$(grep -c "^${severity}$" <<< "${SEVERITIES}" || true)"
done

if [[ -n "${FAIL_ON}" ]]; then
  IFS=',' read -r -a blocking <<< "${FAIL_ON}"
  for severity in "${blocking[@]}"; do
    if grep -q "^${severity}$" <<< "${SEVERITIES}"; then
      echo "${IMAGE} has ${severity} vulnerabilities: the build fails (blocking severities: ${FAIL_ON})" >&2
      exit 2
    fi
  done
fi
