#!/usr/bin/env bash
# Cell CA and node certificate of the 3-node TLS bench (#35261), made with the same openssl calls as
# 'becpg opensearch certs' in becpg-saas: ECDSA P-256 CA, one node certificate CN=becpg-opensearch,O=beCPG shared by
# every node, PKCS12 truststore of the CA for the Java clients.
#
#   BENCH_ADMIN_PASSWORD=... ./make-certs.sh    writes certs/ and internal_users.yml (ca.key stays here: a bench CA)
set -euo pipefail
: "${BENCH_ADMIN_PASSWORD:?export BENCH_ADMIN_PASSWORD}"
cd "$(dirname "$0")"
mkdir -p certs
chmod 700 certs
cd certs
[[ -e ca.key ]] || openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out ca.key
openssl req -x509 -new -key ca.key -sha256 -days 30 -subj "/O=beCPG/CN=beCPG search CA bench" \
    -addext "basicConstraints=critical,CA:TRUE,pathlen:0" -addext "keyUsage=critical,keyCertSign,cRLSign" -out ca.crt
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out node.key
openssl req -new -key node.key -subj "/O=beCPG/CN=becpg-opensearch" -out node.csr
printf 'subjectAltName=%s\nbasicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyAgreement\nextendedKeyUsage=serverAuth,clientAuth\n' \
    "DNS:becpg-opensearch,DNS:becpg-opensearch-0,DNS:becpg-opensearch-1,DNS:becpg-opensearch-2,DNS:localhost,IP:127.0.0.1" > node.ext
openssl x509 -req -in node.csr -CA ca.crt -CAkey ca.key -CAcreateserial -days 30 -sha256 -extfile node.ext -out node.crt 2>/dev/null
openssl verify -CAfile ca.crt node.crt
rm -f truststore.p12 node.csr node.ext
head -c 18 /dev/urandom | od -An -tx1 | tr -d ' \n' > truststore-password
keytool -importcert -noprompt -alias becpg-cell-ca-1 -file ca.crt -keystore truststore.p12 -storetype PKCS12 \
    -storepass:file truststore-password >/dev/null 2>&1
cd ..
# The admin account, hashed by the security plugin of the image (BENCH_ADMIN_PASSWORD).
docker run --rm -e BENCH_ADMIN_PASSWORD "${OPENSEARCH_IMAGE:-opensearchproject/opensearch:2.19.1}" \
    /usr/share/opensearch/plugins/opensearch-security/tools/hash.sh -env BENCH_ADMIN_PASSWORD 2>/dev/null | tail -n 1 > certs/admin-hash
printf '_meta:\n  type: "internalusers"\n  config_version: 2\nadmin:\n  hash: "%s"\n  reserved: true\n' "$(cat certs/admin-hash)" > internal_users.yml
rm -f certs/admin-hash
cd certs
# Rootless Docker maps the image users to sub-uids: read access for all, on a bench only.
chmod 644 ./*.crt node.key truststore.p12 truststore-password
chmod 644 ../internal_users.yml ../roles_mapping.yml ../opensearch.yml
