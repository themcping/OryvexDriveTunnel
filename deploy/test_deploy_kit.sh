#!/usr/bin/env sh
set -eu

ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
ENTRYPOINT="$ROOT/deploy/docker-entrypoint.sh"
ENCODER="$ROOT/deploy/scripts/encode_exit_b64.sh"

echo "[1/5] Checking shell syntax & Dockerfile Railway rules..."
if grep -Eq "^[[:space:]]*VOLUME[[:space:]]" "$ROOT/Dockerfile"; then
  echo "error: Dockerfile must not contain VOLUME (blocked by Railway)" >&2
  exit 1
fi
sh -n "$ENTRYPOINT"
sh -n "$ENCODER"

TMPDIR="$(mktemp -d)"
trap 'rm -rf "$TMPDIR"' EXIT

# Create a mock oryvexdt binary that records args and verifies config file permissions
MOCK_BIN="$TMPDIR/mock-oryvexdt"
cat > "$MOCK_BIN" << 'MOCK'
#!/usr/bin/env sh
set -eu
echo "MOCK_ARGS=$*"
CFG=""
PREV=""
for arg in "$@"; do
  if [ "$PREV" = "--config" ]; then
    CFG="$arg"
  fi
  PREV="$arg"
done
if [ -n "$CFG" ]; then
  test -s "$CFG"
  echo "MOCK_CFG_CONTENT=$(cat "$CFG")"
fi
MOCK
chmod +x "$MOCK_BIN"

SAMPLE_JSON='{"mode":"exit","test":true}'
printf '%s' "$SAMPLE_JSON" > "$TMPDIR/sample-exit.json"

echo "[2/5] Testing Base64 encoder + ORYVEXDT_EXIT_B64 mode + ORYVEXDT_EXIT_PROXY..."
B64="$(sh "$ENCODER" "$TMPDIR/sample-exit.json")"
OUT_B64="$(
  ORYVEXDT_BIN="$MOCK_BIN" \
  ORYVEXDT_CONFIG="$TMPDIR/nonexistent.json" \
  ORYVEXDT_RUNTIME_CONFIG="$TMPDIR/rt-b64.json" \
  ORYVEXDT_EXIT_B64="$B64" \
  ORYVEXDT_EXIT_PROXY="socks5h://127.0.0.1:40000" \
  sh "$ENTRYPOINT"
)"
printf '%s\n' "$OUT_B64" | grep -F "MOCK_ARGS=serve-exit --config $TMPDIR/rt-b64.json --exit-proxy socks5h://127.0.0.1:40000" >/dev/null
printf '%s\n' "$OUT_B64" | grep -F "MOCK_CFG_CONTENT=$SAMPLE_JSON" >/dev/null
PERMS="$(stat -c '%a' "$TMPDIR/rt-b64.json" 2>/dev/null || stat -f '%Lp' "$TMPDIR/rt-b64.json")"
if [ "$PERMS" != "600" ]; then
  echo "error: expected 600 permissions on runtime config, got $PERMS" >&2
  exit 1
fi

echo "[3/5] Testing ORYVEXDT_EXIT_JSON mode & mounted file mode..."
OUT_JSON="$(
  ORYVEXDT_BIN="$MOCK_BIN" \
  ORYVEXDT_CONFIG="$TMPDIR/nonexistent.json" \
  ORYVEXDT_RUNTIME_CONFIG="$TMPDIR/rt-json.json" \
  ORYVEXDT_EXIT_JSON="$SAMPLE_JSON" \
  sh "$ENTRYPOINT"
)"
printf '%s\n' "$OUT_JSON" | grep -F "MOCK_CFG_CONTENT=$SAMPLE_JSON" >/dev/null

OUT_FILE="$(
  ORYVEXDT_BIN="$MOCK_BIN" \
  ORYVEXDT_CONFIG="$TMPDIR/sample-exit.json" \
  sh "$ENTRYPOINT"
)"
printf '%s\n' "$OUT_FILE" | grep -F "MOCK_ARGS=serve-exit --config $TMPDIR/sample-exit.json" >/dev/null

echo "[4/5] Testing fail-closed when no config is provided..."
if ORYVEXDT_BIN="$MOCK_BIN" ORYVEXDT_CONFIG="$TMPDIR/none.json" sh "$ENTRYPOINT" >/dev/null 2>&1; then
  echo "error: entrypoint should fail when no config is supplied" >&2
  exit 1
fi

echo "[5/5] Testing Cloud Web Panel mode (ORYVEXDT_WEB_PANEL=true & RAILWAY_ENVIRONMENT)..."
OUT_PANEL="$(
  ORYVEXDT_BIN="$MOCK_BIN"   ORYVEXDT_CONFIG="$TMPDIR/none.json"   ORYVEXDT_WEB_PANEL="true"   sh "$ENTRYPOINT"
)"
printf '%s\n' "$OUT_PANEL" | grep -F "MOCK_ARGS=web-panel" >/dev/null

OUT_RAILWAY="$(
  ORYVEXDT_BIN="$MOCK_BIN"   ORYVEXDT_CONFIG="$TMPDIR/none.json"   RAILWAY_ENVIRONMENT="production"   sh "$ENTRYPOINT"
)"
printf '%s\n' "$OUT_RAILWAY" | grep -F "MOCK_ARGS=web-panel" >/dev/null

echo "deploy kit tests passed 100%"
