#!/usr/bin/env bash
set -euo pipefail
OUT="${1:-local-secrets/jwt}"
mkdir -p "$OUT"
if [[ -e "$OUT/private_key.pem" || -e "$OUT/public_key.pem" ]]; then echo "Refusing to replace existing keys" >&2; exit 1; fi
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$OUT/private_key.pem"
openssl rsa -in "$OUT/private_key.pem" -pubout -out "$OUT/public_key.pem"
chmod 600 "$OUT/private_key.pem"
echo "Created development keys in $OUT (do not commit)"
