#!/usr/bin/env sh
set -eu

# Universal Oryvex DriveTunnel Exit & Cloud Web Panel entrypoint
# Supports Docker, Docker Compose, Railway, Fly.io, Render, Koyeb, Northflank, ECS, and Kubernetes.
#
# Config resolution priority:
#   1. Explicit mounted file at $ORYVEXDT_CONFIG (default: /data/exit.json) if present and non-empty
#   2. $ORYVEXDT_EXIT_FILE (e.g. Kubernetes/Docker secret mount) if present and non-empty
#   3. $ORYVEXDT_EXIT_B64 (single-line Base64 encoded exit.json) -> written to /tmp/oryvexdt-exit.json (0600)
#   4. $ORYVEXDT_EXIT_JSON (raw JSON string) -> written to /tmp/oryvexdt-exit.json (0600)
#
# Web Panel auto-activation:
#   Enabled when ORYVEXDT_WEB_PANEL=true|1, OR automatically on Railway/Render/Fly.io
#   (unless explicitly disabled with ORYVEXDT_WEB_PANEL=false|0).

ORYVEXDT_BIN="${ORYVEXDT_BIN:-oryvexdt}"
DEFAULT_CFG="${ORYVEXDT_CONFIG:-/data/exit.json}"
RUNTIME_CFG="${ORYVEXDT_RUNTIME_CONFIG:-/tmp/oryvexdt-exit.json}"

# Allow explicit subcommand overrides (e.g., `docker run ... version` or `web-panel`)
if [ "$#" -gt 0 ]; then
  exec "$ORYVEXDT_BIN" "$@"
fi

CONFIG_PATH=""

if [ -s "$DEFAULT_CFG" ]; then
  CONFIG_PATH="$DEFAULT_CFG"
elif [ -n "${ORYVEXDT_EXIT_FILE:-}" ] && [ -s "${ORYVEXDT_EXIT_FILE}" ]; then
  CONFIG_PATH="${ORYVEXDT_EXIT_FILE}"
elif [ -n "${ORYVEXDT_EXIT_B64:-}" ]; then
  umask 077
  printf '%s' "$ORYVEXDT_EXIT_B64" | tr -d '
 ' | base64 -d > "$RUNTIME_CFG"
  chmod 0600 "$RUNTIME_CFG"
  CONFIG_PATH="$RUNTIME_CFG"
elif [ -n "${ORYVEXDT_EXIT_JSON:-}" ]; then
  umask 077
  printf '%s
' "$ORYVEXDT_EXIT_JSON" > "$RUNTIME_CFG"
  chmod 0600 "$RUNTIME_CFG"
  CONFIG_PATH="$RUNTIME_CFG"
fi

USE_PANEL="false"
case "${ORYVEXDT_WEB_PANEL:-}" in
  true|TRUE|1|yes|YES) USE_PANEL="true" ;;
  false|FALSE|0|no|NO) USE_PANEL="false" ;;
  "")
    if [ -n "${RAILWAY_ENVIRONMENT:-}" ] || [ -n "${RAILWAY_SERVICE_ID:-}" ] || [ -n "${RENDER:-}" ] || [ -n "${FLY_APP_NAME:-}" ]; then
      USE_PANEL="true"
    fi
    ;;
esac

if [ "$USE_PANEL" = "true" ]; then
  set -- web-panel
  if [ -n "$CONFIG_PATH" ]; then
    set -- "$@" --config "$CONFIG_PATH"
  fi
  if [ -n "${ORYVEXDT_EXIT_PROXY:-}" ]; then
    set -- "$@" --exit-proxy "$ORYVEXDT_EXIT_PROXY"
  fi
  echo "Starting Oryvex DriveTunnel Cloud Web Panel (port=${PORT:-8080}, config=${CONFIG_PATH:-setup-wizard})"
  exec "$ORYVEXDT_BIN" "$@"
fi

if [ -z "$CONFIG_PATH" ] || [ ! -s "$CONFIG_PATH" ]; then
  echo "error: no Oryvex DriveTunnel exit configuration found." >&2
  echo "Provide one of:" >&2
  echo "  - Set ORYVEXDT_WEB_PANEL=true to launch the browser Web Setup Panel" >&2
  echo "  - Mount exit.json at ${DEFAULT_CFG}" >&2
  echo "  - Set ORYVEXDT_EXIT_B64 (base64-encoded exit.json)" >&2
  echo "  - Set ORYVEXDT_EXIT_JSON (raw exit.json content)" >&2
  echo "  - Set ORYVEXDT_EXIT_FILE=/path/to/exit.json" >&2
  exit 1
fi

set -- serve-exit --config "$CONFIG_PATH"

if [ -n "${ORYVEXDT_EXIT_PROXY:-}" ]; then
  set -- "$@" --exit-proxy "$ORYVEXDT_EXIT_PROXY"
fi

if [ -n "${ORYVEXDT_EXTRA_ARGS:-}" ]; then
  # Intentional word splitting for space-separated extra CLI flags
  # shellcheck disable=SC2086
  set -- "$@" $ORYVEXDT_EXTRA_ARGS
fi

echo "Starting Oryvex DriveTunnel Exit (config=${CONFIG_PATH})"
exec "$ORYVEXDT_BIN" "$@"
