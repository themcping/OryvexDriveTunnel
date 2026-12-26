#!/usr/bin/env sh
set -eu

if [ "$#" -ne 1 ]; then
  echo "Usage: sh deploy/scripts/encode_exit_b64.sh path/to/exit.json" >&2
  exit 1
fi

FILE="$1"
if [ ! -f "$FILE" ] || [ ! -s "$FILE" ]; then
  echo "error: file not found or empty: $FILE" >&2
  exit 1
fi

base64 < "$FILE" | tr -d '\r\n'
printf '\n'
