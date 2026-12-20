#!/bin/bash
# Create the key that signs the kit releases (the one install.sh / install.ps1 verify).
#   bash dev/release/release-keygen.sh [private-key-directory]
# - Private key: ECDSA P-256, encrypted with a passphrase, written OUTSIDE the repo
#   (default ~/.zenhome-release/release-signing.key). Keep it out of git, CI and the cloud.
#   Back it up: without it, no release can ever be signed for this public key again.
# - Public key: install/remote/release-key.pem (committed). It is copied into the installers when packaging.
# Replacing the public key forces users to re-read the README: only do it if the private key leaks.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DIR="${1:-$HOME/.zenhome-release}"
PUB="$ROOT/install/remote/release-key.pem"

case "$(cd "$(dirname "$DIR")" 2>/dev/null && pwd)/$(basename "$DIR")" in
    "$ROOT"|"$ROOT"/*) echo "Refused: the private key must not be inside the repo ($DIR)." >&2; exit 1 ;;
esac
if [ -e "$DIR/release-signing.key" ]; then echo "Already present: $DIR/release-signing.key (nothing is overwritten)." >&2; exit 1; fi
if [ -e "$PUB" ]; then echo "A public key already exists: $PUB (nothing is overwritten)." >&2; exit 1; fi

umask 077
mkdir -p "$DIR"
chmod 700 "$DIR"
echo "Choose a strong passphrase: it protects the private key."
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -aes-256-cbc -out "$DIR/release-signing.key"
chmod 600 "$DIR/release-signing.key"
openssl pkey -in "$DIR/release-signing.key" -pubout -out "$PUB"
chmod 644 "$PUB"
echo
echo "Private key: $DIR/release-signing.key   (back it up offline)"
echo "Public key: install/remote/release-key.pem"
echo "Fingerprint: $(openssl pkey -pubin -in "$PUB" -outform DER | openssl dgst -sha256 | sed 's/^.*= //')"
