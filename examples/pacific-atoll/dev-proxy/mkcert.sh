#!/usr/bin/env bash
# examples/pacific-atoll/dev-proxy/mkcert.sh — generate a
# locally-trusted dev cert for the single dev subdomain
# (loopback-resolving) and write the resolved paths to
# `paths.local` (gitignored; nginx.conf includes it at the
# top of the http {} context).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CERT_FILE="${SCRIPT_DIR}/cert.pem"
KEY_FILE="${SCRIPT_DIR}/cert-key.pem"

cd "${SCRIPT_DIR}"

mkcert -cert-file "${CERT_FILE}" -key-file "${KEY_FILE}" \
    dev.archipelago-architecture.com \
    localhost \
    127.0.0.1

cat > "${SCRIPT_DIR}/paths.local" <<EOF
ssl_certificate     ${CERT_FILE};
ssl_certificate_key ${KEY_FILE};
EOF

echo
echo "Wrote ${CERT_FILE}"
echo "Wrote ${SCRIPT_DIR}/paths.local:"
cat "${SCRIPT_DIR}/paths.local"
