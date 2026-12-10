#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

echo "1. Checking §8 forbidden UI constructs..."
if grep -rnE "\bCanvas\b|drawBehind|drawWithContent|AndroidView|Layout\(" app/src/main/kotlin; then
  echo "ERROR: Forbidden UI construct found in app/src/main/kotlin"
  exit 1
fi
if find app/src/main/res -path "*/layout/*.xml" | grep -q .; then
  echo "ERROR: Forbidden XML layout found"
  exit 1
fi

echo "2. Checking PolyForm Noncommercial license headers..."
missing=0
while IFS= read -r -d '' f; do
  if ! head -n 4 "$f" | grep -q "PolyForm Noncommercial License 1.0.0"; then
    echo "Missing license header: $f"
    missing=1
  fi
done < <(find fediverse-kit content-kit summarization-kit app -not -path '*/build/*' -type f \( -name '*.kt' -o -name '*.java' \) -print0)
[[ "$missing" -eq 0 ]]

echo "3. Checking parity with iOS shared/..."
"$SCRIPT_DIR/check-parity.sh"

echo "All Android audits passed!"
