#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
OTHER_REPO="${1:-$(cd "$REPO_ROOT/.." && pwd)/silvertape-app-ios}"

if [[ ! -d "$OTHER_REPO/shared" ]]; then
  echo "Sibling repo not found at $OTHER_REPO (skipping local diff; CI fetches main)."
  exit 0
fi

diff -ru "$REPO_ROOT/shared" "$OTHER_REPO/shared"
echo "Parity check passed: shared/ matches $OTHER_REPO/shared."
