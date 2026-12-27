#!/usr/bin/env sh
set -eu

workflow_dir="${1:-.github/workflows}"
status=0

for file in "$workflow_dir"/*.yml "$workflow_dir"/*.yaml; do
  [ -f "$file" ] || continue
  unpinned="$(grep -nE '^[[:space:]]*-?[[:space:]]*uses:[[:space:]]*[^[:space:]]+@' "$file" \
    | grep -vE '@[0-9a-f]{40}([[:space:]]|$|#)' || true)"
  if [ -n "$unpinned" ]; then
    echo "error: unpinned GitHub Action reference(s) in $file:" >&2
    printf '%s\n' "$unpinned" >&2
    status=1
  fi
done

if [ "$status" -ne 0 ]; then
  exit 1
fi
echo "actions sha pinning ok"
