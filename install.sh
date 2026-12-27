#!/bin/sh
set -eu
# shellcheck disable=SC3040
(set -o pipefail) 2>/dev/null && set -o pipefail

repo="${ORYVEXDT_REPO:-Muvixo/OryvexDriveTunnel}"
version="${ORYVEXDT_VERSION:-latest}"
asset_base="${ORYVEXDT_ASSET_BASE:-}"
require_release_asset="${ORYVEXDT_REQUIRE_RELEASE_ASSET:-}"
dev_install=""
server_setup="${ORYVEXDT_SERVER_SETUP:-}"
adc_path="${ORYVEXDT_ADC:-}"
setup_out="${ORYVEXDT_SETUP_OUT:-oryvexdt-kit}"
install_systemd="${ORYVEXDT_INSTALL_SYSTEMD:-}"
service_name="${ORYVEXDT_SERVICE_NAME:-oryvexdt-exit}"
service_user="${ORYVEXDT_SERVICE_USER:-}"
exit_proxy="${ORYVEXDT_EXIT_PROXY:-}"
install_wireproxy="${ORYVEXDT_INSTALL_WIREPROXY:-}"
wireproxy_bind="${ORYVEXDT_WIREPROXY_BIND:-127.0.0.1:40000}"
wireproxy_dir="${ORYVEXDT_WIREPROXY_DIR:-/etc/wireproxy}"
wireproxy_bin="${ORYVEXDT_WIREPROXY_BIN:-/usr/local/bin/wireproxy}"
wireproxy_user="${ORYVEXDT_WIREPROXY_USER:-oryvexdt-wireproxy}"
wireproxy_version="${ORYVEXDT_WIREPROXY_VERSION:-v1.1.2}"
wgcf_bin="${ORYVEXDT_WGCF_BIN:-/usr/local/bin/wgcf}"
wgcf_version="${ORYVEXDT_WGCF_VERSION:-v2.2.30}"
wireproxy_only="${ORYVEXDT_WIREPROXY_ONLY:-}"

default_install_dir() {
  if [ -n "${ORYVEXDT_INSTALL_DIR:-}" ]; then
    printf '%s\n' "$ORYVEXDT_INSTALL_DIR"
    return 0
  fi
  if [ "$(id -u)" -eq 0 ]; then
    printf '%s\n' "/usr/local/bin"
    return 0
  fi
  printf '%s\n' "$HOME/.local/bin"
}

install_dir="$(default_install_dir)"

usage() {
  cat <<EOF
Usage: install.sh [--version VERSION] [--wireproxy-only] [--dev-install] [uninstall|--uninstall]

Environment:
  ORYVEXDT_VERSION=latest|vX.Y.Z  Select the OryvexDriveTunnel release.
  ORYVEXDT_INSTALL_DIR=PATH       Install directory. Default: /usr/local/bin for root,
                                  \$HOME/.local/bin for non-root users.
  ORYVEXDT_REQUIRE_RELEASE_ASSET=1 Fail instead of building from source if release assets are unavailable.
                                  Defaults to 1 for explicit vX.Y.Z versions.
  ORYVEXDT_INSTALL_WIREPROXY=1    Install OryvexDriveTunnel-managed WARP wireproxy.
  --dev-install                Allow custom ORYVEXDT_REPO/ORYVEXDT_ASSET_BASE and source refs.
EOF
}

validate_version() {
  value="$1"
  case "$value" in
    ""|-*|*/*|*..*|*[!A-Za-z0-9._-]*)
      echo "error: unsafe version/ref: $value" >&2
      exit 1
      ;;
  esac
  case "$value" in
    v*)
      if ! is_release_version "$value"; then
        echo "error: release versions must use vX.Y.Z format: $value" >&2
        exit 1
      fi
      ;;
    latest) ;;
    *)
      if [ "$dev_install" != "1" ]; then
        echo "error: version must be latest or vX.Y.Z (use --dev-install for source refs)" >&2
        exit 1
      fi
      ;;
  esac
}

is_release_version() {
  value="$1"
  case "$value" in
    v*.*.*) ;;
    *) return 1 ;;
  esac
  rest="${value#v}"
  old_ifs="$IFS"
  IFS=.
  # shellcheck disable=SC2086
  set -- $rest
  IFS="$old_ifs"
  [ "$#" -eq 3 ] || return 1
  for part in "$@"; do
    case "$part" in
      ""|*[!0-9]*) return 1 ;;
    esac
  done
  return 0
}

parse_args() {
  while [ "$#" -gt 0 ]; do
    case "$1" in
      --version)
        [ "$#" -ge 2 ] || { echo "error: --version needs a value" >&2; exit 1; }
        version="$2"
        shift 2
        ;;
      --version=*)
        version="${1#--version=}"
        shift
        ;;
      --wireproxy-only)
        wireproxy_only=1
        install_wireproxy=1
        shift
        ;;
      --dev-install)
        dev_install=1
        shift
        ;;
      --help|-h)
        usage
        exit 0
        ;;
      *)
        break
        ;;
    esac
  done
  validate_version "$version"
  set -- "$@"
  parsed_args="$*"
}

normalize_service_unit() {
  name="$1"
  case "$name" in
    ""|*/*|*..*|*" "*|*"'"*|*'"'*|*\\*)
      echo "error: unsafe service name: $name" >&2
      exit 1
      ;;
  esac
  case "$name" in
    *.service) printf '%s\n' "$1" ;;
    *) printf '%s.service\n' "$1" ;;
  esac
}

is_oryvexdt_unit_file() {
  unit_path="$1"
  [ -f "$unit_path" ] || return 1
  grep -Eq 'Managed by OryvexDriveTunnel|Wireproxy WARP SOCKS proxy for OryvexDriveTunnel exit|ExecStart=.* serve-exit .* --config ' "$unit_path"
}

is_oryvexdt_dropin_file() {
  dropin_path="$1"
  [ -f "$dropin_path" ] || return 1
  if run_root grep -Fq "Managed by OryvexDriveTunnel" "$dropin_path"; then
    return 0
  fi
  cleaned="$(run_root sed '/^[[:space:]]*$/d' "$dropin_path")"
  [ "$cleaned" = "[Unit]
After=wireproxy.service
Wants=wireproxy.service" ]
}

remove_oryvexdt_wireproxy_dropin() {
  dropin_dir="$1"
  dropin_path="$dropin_dir/10-wireproxy.conf"
  if [ -e "$dropin_path" ]; then
    if ! is_oryvexdt_dropin_file "$dropin_path"; then
      echo "error: refusing to remove non-OryvexDriveTunnel drop-in: $dropin_path" >&2
      exit 1
    fi
    run_root rm -f "$dropin_path"
  fi
  run_root rmdir "$dropin_dir" 2>/dev/null || true
}

need() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "error: missing required command: $1" >&2
    exit 1
  }
}

is_oryvexdt_binary_path() {
  candidate="$1"
  [ -x "$candidate" ] || return 1
  output="$("$candidate" version 2>/dev/null || true)"
  case "$output" in
    "oryvexdt "*) return 0 ;;
    *) return 1 ;;
  esac
}

install_global_command_shim() {
  if [ "$(id -u)" -ne 0 ]; then
    return 1
  fi
  installed_bin="$install_dir/oryvexdt"
  command_path="/usr/local/bin/oryvexdt"
  [ "$installed_bin" != "$command_path" ] || return 1

  mkdir -p /usr/local/bin
  if [ -e "$command_path" ] || [ -L "$command_path" ]; then
    if [ -L "$command_path" ]; then
      rm -f "$command_path"
    elif is_oryvexdt_binary_path "$command_path"; then
      rm -f "$command_path"
    else
      echo "Warning: $command_path exists and is not a OryvexDriveTunnel binary; leaving it unchanged." >&2
      return 1
    fi
  fi
  ln -s "$installed_bin" "$command_path"
  echo "Command available: $command_path -> $installed_bin"
  return 0
}

remove_global_command_shim() {
  installed_bin="$1"
  command_path="/usr/local/bin/oryvexdt"
  [ "$installed_bin" != "$command_path" ] || return 0
  [ -L "$command_path" ] || return 0
  link_target="$(readlink "$command_path" 2>/dev/null || true)"
  if [ "$link_target" = "$installed_bin" ]; then
    run_root rm -f "$command_path"
    echo "Removed command shim: $command_path"
  fi
}

path_profile_expr() {
  case "$install_dir" in
    "$HOME"/*) printf '%s/%s\n' "\$HOME" "${install_dir#"$HOME"/}" ;;
    *) printf '%s\n' "$install_dir" ;;
  esac
}

append_path_to_profile() {
  profile="$1"
  path_expr="$2"
  [ -n "$profile" ] || return 0
  [ -f "$profile" ] || return 0
  if grep -Fq "# Added by OryvexDriveTunnel installer" "$profile" || grep -Fq "$path_expr" "$profile"; then
    return 0
  fi
  cat >>"$profile" <<EOF

# Added by OryvexDriveTunnel installer
case ":\$PATH:" in
  *":$path_expr:"*) ;;
  *) export PATH="$path_expr:\$PATH" ;;
esac
EOF
  echo "Added OryvexDriveTunnel PATH entry to $profile"
}

persist_user_path() {
  [ -n "${HOME:-}" ] || return 0
  case ":$PATH:" in
    *":$install_dir:"*) return 0 ;;
  esac
  case "$install_dir" in
    "$HOME"/*|/*) ;;
    *) return 0 ;;
  esac
  path_expr="$(path_profile_expr)"
  case "$path_expr" in
    *"'"*) return 0 ;;
  esac

  profile="$HOME/.profile"
  if [ ! -e "$profile" ]; then
    touch "$profile" 2>/dev/null || true
  fi
  append_path_to_profile "$profile" "$path_expr"
  append_path_to_profile "$HOME/.bash_profile" "$path_expr"
  append_path_to_profile "$HOME/.bash_login" "$path_expr"
  append_path_to_profile "$HOME/.bashrc" "$path_expr"
  append_path_to_profile "$HOME/.zprofile" "$path_expr"
  append_path_to_profile "$HOME/.zshrc" "$path_expr"
}

ensure_oryvexdt_command() {
  if install_global_command_shim; then
    return 0
  fi
  persist_user_path
  case ":$PATH:" in
    *":$install_dir:"*) echo "Command available: oryvexdt" ;;
    *) echo "Open a new shell or run: export PATH=\"$install_dir:\$PATH\"" ;;
  esac
}

detect_platform() {
  os="$(uname -s | tr '[:upper:]' '[:lower:]')"
  arch="$(uname -m)"
  case "$os" in
    linux) os="linux" ;;
    *) echo "error: this installer currently supports Linux exit/client machines only (got $os)" >&2; exit 1 ;;
  esac
  case "$arch" in
    x86_64|amd64) arch="amd64" ;;
    aarch64|arm64) arch="arm64" ;;
    *) echo "error: unsupported CPU architecture: $arch" >&2; exit 1 ;;
  esac
  echo "$os-$arch"
}

download() {
  url="$1"
  out="$2"
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "$url" -o "$out"
  elif command -v wget >/dev/null 2>&1; then
    wget -qO "$out" "$url"
  else
    echo "error: install curl or wget" >&2
    exit 1
  fi
}

run_root() {
  if [ "$(id -u)" -eq 0 ]; then
    "$@"
  elif command -v sudo >/dev/null 2>&1; then
    sudo "$@"
  else
    echo "error: this step needs root or sudo: $*" >&2
    exit 1
  fi
}

validate_wireproxy_bind() {
  case "$wireproxy_bind" in
    127.0.0.1:*) ;;
    *)
      echo "error: ORYVEXDT_WIREPROXY_BIND must bind loopback only, for example 127.0.0.1:40000" >&2
      exit 1
      ;;
  esac
  case "$wireproxy_bind" in
    *[!0123456789.:]*|*:*:*)
      echo "error: ORYVEXDT_WIREPROXY_BIND must be exactly 127.0.0.1:PORT" >&2
      exit 1
      ;;
  esac
  port="${wireproxy_bind#127.0.0.1:}"
  case "$port" in
    ""|*[!0-9]*)
      echo "error: ORYVEXDT_WIREPROXY_BIND port is invalid: $wireproxy_bind" >&2
      exit 1
      ;;
  esac
  if [ "$port" -lt 1 ] || [ "$port" -gt 65535 ]; then
    echo "error: ORYVEXDT_WIREPROXY_BIND port is out of range: $wireproxy_bind" >&2
    exit 1
  fi
}

validate_wireproxy_user() {
  if [ "$wireproxy_user" != "oryvexdt-wireproxy" ]; then
    echo "error: managed WARP wireproxy must run as oryvexdt-wireproxy" >&2
    exit 1
  fi
}

require_systemd_for_wireproxy() {
  if ! command -v systemctl >/dev/null 2>&1; then
    echo "error: systemd is required to install and start WARP wireproxy" >&2
    exit 1
  fi
  if ! systemctl show --property=SystemState >/dev/null 2>&1; then
    echo "error: systemd is not usable on this machine" >&2
    exit 1
  fi
}

preflight_wireproxy_install() {
  if [ "$install_wireproxy" != "1" ]; then
    return 0
  fi
  validate_wireproxy_bind
  validate_wireproxy_user
  require_systemd_for_wireproxy
  need ss
  if [ "$wireproxy_dir" != "/etc/wireproxy" ] || [ "$wireproxy_bin" != "/usr/local/bin/wireproxy" ] || [ "$wgcf_bin" != "/usr/local/bin/wgcf" ]; then
    echo "error: managed WARP wireproxy uses fixed paths under /etc/wireproxy and /usr/local/bin" >&2
    exit 1
  fi
  if [ -L "$wireproxy_dir" ] || [ -L "$wireproxy_bin" ] || [ -L "$wgcf_bin" ]; then
    echo "error: refusing to use symlinked WARP wireproxy paths" >&2
    exit 1
  fi
  wireproxy_unit="/etc/systemd/system/wireproxy.service"
  if [ -e "$wireproxy_unit" ] && ! is_oryvexdt_unit_file "$wireproxy_unit"; then
    echo "error: refusing to overwrite non-OryvexDriveTunnel $wireproxy_unit" >&2
    exit 1
  fi
  manifest_ok=0
  if has_oryvexdt_wireproxy_manifest; then
    verify_oryvexdt_wireproxy_manifest
    manifest_ok=1
  fi
  if [ -e "$wireproxy_dir" ] && [ "$manifest_ok" != "1" ] && ! is_legacy_oryvexdt_wireproxy_install; then
    echo "error: refusing to overwrite non-OryvexDriveTunnel $wireproxy_dir" >&2
    exit 1
  fi
  if [ -e "$wireproxy_bin" ] && [ "$manifest_ok" != "1" ] && ! is_legacy_oryvexdt_wireproxy_install; then
    echo "error: refusing to overwrite existing $wireproxy_bin without OryvexDriveTunnel manifest" >&2
    exit 1
  fi
  if [ -e "$wgcf_bin" ] && [ "$manifest_ok" != "1" ] && ! is_legacy_oryvexdt_wireproxy_install; then
    echo "error: refusing to overwrite existing $wgcf_bin without OryvexDriveTunnel manifest" >&2
    exit 1
  fi
  port="${wireproxy_bind#127.0.0.1:}"
  if { run_root ss -ltnp 2>/dev/null || true; } | awk -v port=":$port" '$4 ~ port "$" && $0 !~ /wireproxy/ { found = 1 } END { exit !found }'; then
    echo "error: $wireproxy_bind is already used by a non-wireproxy process" >&2
    exit 1
  fi
}

wait_wireproxy_ready() {
  port="${wireproxy_bind#127.0.0.1:}"
  i=0
  while [ "$i" -lt 30 ]; do
    if systemctl is-active --quiet wireproxy.service; then
      main_pid="$(systemctl show -p MainPID --value wireproxy.service 2>/dev/null || true)"
      if [ -n "$main_pid" ] && [ "$main_pid" != "0" ]; then
        if { run_root ss -ltnp 2>/dev/null || true; } | awk -v want="127.0.0.1:$port" -v pid="$main_pid" '$4 == want && $0 ~ ("pid=" pid "([^0-9]|$)") { found = 1 } END { exit !found }'; then
          return 0
        fi
      fi
    fi
    sleep 1
    i=$((i + 1))
  done
  echo "error: wireproxy.service started but $wireproxy_bind did not become ready" >&2
  systemctl status wireproxy.service --no-pager >&2 || true
  exit 1
}

file_sha256() {
  path="$1"
  if command -v sha256sum >/dev/null 2>&1; then
    if ! sha_out="$(sha256sum "$path" 2>/dev/null)"; then
      echo "error: failed to compute checksum for $path (file unreadable or missing)" >&2
      return 1
    fi
    printf '%s
' "$sha_out" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    if ! sha_out="$(shasum -a 256 "$path" 2>/dev/null)"; then
      echo "error: failed to compute checksum for $path (file unreadable or missing)" >&2
      return 1
    fi
    printf '%s
' "$sha_out" | awk '{print $1}'
  else
    echo "error: missing required command: sha256sum or shasum" >&2
    exit 1
  fi
}

root_file_exists() {
  run_root test -f "$1" >/dev/null 2>&1
}

has_oryvexdt_wireproxy_manifest() {
  root_file_exists "$wireproxy_dir/oryvexdt-managed.manifest"
}

wireproxy_manifest_value() {
  key="$1"
  # shellcheck disable=SC2016 # awk variables are expanded by awk, not the shell.
  run_root awk -F= -v key="$key" '$1 == key { sub(/^[^=]*=/, ""); print; found = 1; exit } END { exit found ? 0 : 1 }' "$wireproxy_dir/oryvexdt-managed.manifest"
}

verify_manifest_checksum() {
  path="$1"
  want="$2"
  if [ -z "$want" ]; then
    echo "error: refusing to trust WARP manifest with empty checksum for $path" >&2
    exit 1
  fi
  if [ -e "$path" ]; then
    if ! got="$(file_sha256 "$path")"; then
      exit 1
    fi
    if [ "$got" != "$want" ]; then
      echo "error: refusing to overwrite $path: WARP manifest checksum mismatch" >&2
      exit 1
    fi
  fi
}

verify_oryvexdt_wireproxy_manifest() {
  manifest="$wireproxy_dir/oryvexdt-managed.manifest"
  root_file_exists "$manifest" || {
    echo "error: missing WARP ownership manifest: $manifest" >&2
    exit 1
  }
  run_root grep -Fq "Managed by OryvexDriveTunnel" "$manifest" || {
    echo "error: refusing to trust WARP manifest without OryvexDriveTunnel marker: $manifest" >&2
    exit 1
  }
  m_dir="$(wireproxy_manifest_value config_dir || true)"
  m_wireproxy="$(wireproxy_manifest_value wireproxy_bin || true)"
  m_wireproxy_sha="$(wireproxy_manifest_value wireproxy_sha256 || true)"
  m_wgcf="$(wireproxy_manifest_value wgcf_bin || true)"
  m_wgcf_sha="$(wireproxy_manifest_value wgcf_sha256 || true)"
  m_service="$(wireproxy_manifest_value service || true)"
  m_user="$(wireproxy_manifest_value user || true)"
  if [ "$m_dir" != "$wireproxy_dir" ] || [ "$m_wireproxy" != "$wireproxy_bin" ] || [ "$m_wgcf" != "$wgcf_bin" ] || [ "$m_service" != "/etc/systemd/system/wireproxy.service" ] || [ "$m_user" != "$wireproxy_user" ]; then
    echo "error: refusing to trust WARP manifest with unexpected paths or user" >&2
    exit 1
  fi
  verify_manifest_checksum "$wireproxy_bin" "$m_wireproxy_sha"
  verify_manifest_checksum "$wgcf_bin" "$m_wgcf_sha"
}

is_legacy_oryvexdt_wireproxy_install() {
  wireproxy_unit="/etc/systemd/system/wireproxy.service"
  [ -e "$wireproxy_unit" ] || return 1
  is_oryvexdt_unit_file "$wireproxy_unit" || return 1
  root_file_exists "$wireproxy_dir/wireproxy.conf" || return 1
  run_root grep -Fq "WGConfig = $wireproxy_dir/wgcf-profile.conf" "$wireproxy_dir/wireproxy.conf"
}

ensure_wireproxy_user() {
  if command -v getent >/dev/null 2>&1 && getent passwd "$wireproxy_user" >/dev/null 2>&1; then
    user_entry="$(getent passwd "$wireproxy_user")"
    uid="$(printf '%s\n' "$user_entry" | awk -F: '{print $3}')"
    shell="$(printf '%s\n' "$user_entry" | awk -F: '{print $7}')"
    if [ "$uid" -eq 0 ]; then
      echo "error: refusing to run WARP wireproxy as uid 0" >&2
      exit 1
    fi
    case "$shell" in
      */nologin|*/false) ;;
      *)
        echo "error: refusing to reuse existing $wireproxy_user account with login shell $shell" >&2
        exit 1
        ;;
    esac
    return 0
  fi
  command -v useradd >/dev/null 2>&1 || {
    echo "error: useradd is required to create $wireproxy_user" >&2
    exit 1
  }
  nologin_shell="/usr/sbin/nologin"
  [ -x "$nologin_shell" ] || nologin_shell="/sbin/nologin"
  [ -x "$nologin_shell" ] || nologin_shell="/bin/false"
  run_root useradd --system --no-create-home --shell "$nologin_shell" "$wireproxy_user"
}

uninstall_oryvexdt() {
  remove_service=1
  remove_binary=1
  dry_run=0
  for arg in "$@"; do
    case "$arg" in
      --service=false) remove_service=0 ;;
      --binary=false) remove_binary=0 ;;
      --dry-run) dry_run=1 ;;
    esac
  done
  service_unit="$(normalize_service_unit "$service_name")"
  oryvexdt_bin="$install_dir/oryvexdt"
  if [ -x "$oryvexdt_bin" ]; then
    "$oryvexdt_bin" uninstall --yes --name "$service_name" --bin "$oryvexdt_bin" "$@"
    return 0
  fi

  echo "OryvexDriveTunnel binary was not found at $oryvexdt_bin; running fallback uninstall."
  if command -v systemctl >/dev/null 2>&1 && [ "$remove_service" = "1" ]; then
    unit_path="/etc/systemd/system/$service_unit"
    if [ -e "$unit_path" ]; then
      if ! is_oryvexdt_unit_file "$unit_path"; then
        echo "error: refusing to remove $unit_path because it is not managed by OryvexDriveTunnel" >&2
        exit 1
      fi
      if [ "$dry_run" = "1" ]; then
        echo "Would remove systemd service: $service_unit"
      else
        run_root systemctl disable --now "$service_unit" 2>/dev/null || true
        run_root rm -f "$unit_path"
        run_root systemctl daemon-reload || true
        echo "Removed systemd service: $service_unit"
      fi
    else
      echo "Systemd service file already absent: $unit_path"
    fi
  fi
  if [ "$remove_binary" = "1" ]; then
    if [ "$dry_run" = "1" ]; then
      echo "Would remove installed binary: $oryvexdt_bin"
    else
      rm -f "$oryvexdt_bin"
      echo "Removed installed binary: $oryvexdt_bin"
      remove_global_command_shim "$oryvexdt_bin"
    fi
  fi
  echo "OryvexDriveTunnel uninstall complete."
}

verify_release_checksum() {
  archive_path="$1"
  asset="$2"
  sums_url="$3"
  tmp_dir="$4"
  sums_file="$tmp_dir/SHA256SUMS"

  if ! download "$sums_url" "$sums_file"; then
    echo "error: refusing to install $asset: failed to download SHA256SUMS from $sums_url" >&2
    exit 1
  fi
  want="$(awk -v target="$asset" '
    {
      file = $2
      sub(/^\*/, "", file)
      sub(/^\.\//, "", file)
      if (file == target) {
        print tolower($1)
        found = 1
        exit
      }
    }
    END { exit found ? 0 : 1 }
  ' "$sums_file" 2>/dev/null || true)"
  case "$want" in
    [0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f][0-9a-f]) ;;
    *)
      echo "error: refusing to install $asset: no valid SHA-256 entry in SHA256SUMS" >&2
      exit 1
      ;;
  esac
  if ! got_raw="$(file_sha256 "$archive_path")"; then
    exit 1
  fi
  got="$(printf '%s
' "$got_raw" | tr 'A-F' 'a-f')"
  if [ "$got" != "$want" ]; then
    echo "error: refusing to install $asset: checksum mismatch (possible corrupted download or tampering)" >&2
    exit 1
  fi
}

install_from_release() {
  platform="$1"
  tmp="$2"
  asset="OryvexDriveTunnel-CLI-$platform.tar.gz"
  if [ -n "$asset_base" ]; then
    url="$asset_base/$asset"
    sums_url="$asset_base/SHA256SUMS"
  elif [ "$version" = "latest" ]; then
    url="https://github.com/$repo/releases/latest/download/$asset"
    sums_url="https://github.com/$repo/releases/latest/download/SHA256SUMS"
  else
    url="https://github.com/$repo/releases/download/$version/$asset"
    sums_url="https://github.com/$repo/releases/download/$version/SHA256SUMS"
  fi

  echo "Downloading $url"
  if ! download "$url" "$tmp/$asset"; then
    return 1
  fi
  verify_release_checksum "$tmp/$asset" "$asset" "$sums_url" "$tmp"
  tar -xzf "$tmp/$asset" -C "$tmp"
  if [ ! -x "$tmp/oryvexdt" ]; then
    echo "error: release archive did not contain executable oryvexdt" >&2
    return 1
  fi
  verify_candidate_version "$tmp/oryvexdt"
  mkdir -p "$install_dir"
  install_tmp="$install_dir/.oryvexdt.tmp.$$"
  cp "$tmp/oryvexdt" "$install_tmp"
  chmod 0755 "$install_tmp"
  mv "$install_tmp" "$install_dir/oryvexdt"
  verify_candidate_version "$install_dir/oryvexdt"
}

install_warp_wireproxy() {
  if [ "$install_wireproxy" != "1" ]; then
    return 0
  fi
  need tar

  case "$platform" in
    linux-amd64|linux-arm64) ;;
    *) echo "error: WARP wireproxy installer supports linux-amd64 and linux-arm64 only (got $platform)" >&2; exit 1 ;;
  esac
  preflight_wireproxy_install

  if [ -z "$exit_proxy" ]; then
    exit_proxy="socks5h://$wireproxy_bind"
  fi

  tmp_warp="$tmp/warp"
  mkdir -p "$tmp_warp"
  wgcf_arch="${platform#linux-}"
  wgcf_no_v="${wgcf_version#v}"
  wgcf_url="https://github.com/ViRb3/wgcf/releases/download/$wgcf_version/wgcf_${wgcf_no_v}_linux_${wgcf_arch}"
  wireproxy_url="https://github.com/windtf/wireproxy/releases/download/$wireproxy_version/wireproxy_linux_${wgcf_arch}.tar.gz"

  echo "Installing WARP wireproxy..."
  ensure_wireproxy_user
  download "$wgcf_url" "$tmp_warp/wgcf"
  chmod 0755 "$tmp_warp/wgcf"

  download "$wireproxy_url" "$tmp_warp/wireproxy.tar.gz"
  mkdir "$tmp_warp/wireproxy"
  tar -xzf "$tmp_warp/wireproxy.tar.gz" -C "$tmp_warp/wireproxy"
  wireproxy_src="$(find "$tmp_warp/wireproxy" -type f -name wireproxy -perm -111 | head -n 1)"
  if [ -z "$wireproxy_src" ]; then
    echo "error: wireproxy release archive did not contain executable wireproxy" >&2
    exit 1
  fi

  run_root mkdir -p "$wireproxy_dir"
  run_root chmod 0711 "$wireproxy_dir"
  if ! root_file_exists "$wireproxy_dir/wgcf-account.toml" || [ "${ORYVEXDT_RESET_WARP:-}" = "1" ]; then
    (
      cd "$tmp_warp"
      if [ "${ORYVEXDT_ACCEPT_WARP_TOS:-}" = "1" ]; then
        printf "yes\n" | "$tmp_warp/wgcf" register
      else
        "$tmp_warp/wgcf" register
      fi
      "$tmp_warp/wgcf" generate --profile "$tmp_warp/wgcf-profile.conf"
    )
    run_root install -m 0600 "$tmp_warp/wgcf-account.toml" "$wireproxy_dir/wgcf-account.toml"
    run_root install -m 0600 "$tmp_warp/wgcf-profile.conf" "$wireproxy_dir/wgcf-profile.conf"
  elif ! root_file_exists "$wireproxy_dir/wgcf-profile.conf"; then
    run_root cp "$wireproxy_dir/wgcf-account.toml" "$tmp_warp/wgcf-account.toml"
    run_root chown "$(id -u):$(id -g)" "$tmp_warp/wgcf-account.toml"
    (
      cd "$tmp_warp"
      "$tmp_warp/wgcf" generate --profile "$tmp_warp/wgcf-profile.conf"
    )
    run_root install -m 0600 "$tmp_warp/wgcf-profile.conf" "$wireproxy_dir/wgcf-profile.conf"
  fi

  wireproxy_conf="$tmp_warp/wireproxy.conf"
  cat >"$wireproxy_conf" <<EOF
WGConfig = $wireproxy_dir/wgcf-profile.conf

[Socks5]
BindAddress = $wireproxy_bind
EOF
  wireproxy_sha="$(file_sha256 "$wireproxy_src")"
  wgcf_sha="$(file_sha256 "$tmp_warp/wgcf")"
  wireproxy_manifest="$tmp_warp/oryvexdt-managed.manifest"
  cat >"$wireproxy_manifest" <<EOF
# Managed by OryvexDriveTunnel
config_dir=$wireproxy_dir
wireproxy_bin=$wireproxy_bin
wireproxy_sha256=$wireproxy_sha
wgcf_bin=$wgcf_bin
wgcf_sha256=$wgcf_sha
service=/etc/systemd/system/wireproxy.service
user=$wireproxy_user
EOF
  run_root install -m 0755 "$tmp_warp/wgcf" "$wgcf_bin"
  run_root install -m 0755 "$wireproxy_src" "$wireproxy_bin"
  run_root install -m 0644 "$wireproxy_conf" "$wireproxy_dir/wireproxy.conf"
  run_root install -m 0644 "$wireproxy_manifest" "$wireproxy_dir/oryvexdt-managed.manifest"
  run_root chown root:root "$wireproxy_dir" "$wireproxy_dir/wireproxy.conf" "$wireproxy_dir/oryvexdt-managed.manifest"
  run_root chmod 0711 "$wireproxy_dir"
  run_root chown "$wireproxy_user" "$wireproxy_dir/wgcf-account.toml" "$wireproxy_dir/wgcf-profile.conf"
  run_root chmod 0600 "$wireproxy_dir/wgcf-account.toml" "$wireproxy_dir/wgcf-profile.conf"
  wireproxy_unit="$tmp_warp/wireproxy.service"
  cat >"$wireproxy_unit" <<EOF
[Unit]
Description=Wireproxy WARP SOCKS proxy for OryvexDriveTunnel exit
# Managed by OryvexDriveTunnel
After=network-online.target
Wants=network-online.target

[Service]
Type=exec
User=$wireproxy_user
ExecStart=$wireproxy_bin -c $wireproxy_dir/wireproxy.conf
Restart=always
RestartSec=3
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ProtectKernelTunables=true
ProtectKernelModules=true
ProtectControlGroups=true
RestrictSUIDSGID=true
LockPersonality=true
CapabilityBoundingSet=
AmbientCapabilities=
ReadOnlyPaths=$wireproxy_dir

[Install]
WantedBy=multi-user.target
EOF
  if command -v systemd-analyze >/dev/null 2>&1; then
    systemd-analyze verify "$wireproxy_unit"
  fi
  run_root install -m 0644 "$wireproxy_unit" /etc/systemd/system/wireproxy.service
  run_root systemctl daemon-reload
  run_root systemctl enable wireproxy.service
  run_root systemctl restart wireproxy.service
  wait_wireproxy_ready

  echo "WARP wireproxy listening on $wireproxy_bind"
}

install_from_source() {
  tmp="$1"
  need go
  ref="$version"
  if [ "$ref" = "latest" ]; then
    ref="main"
  fi
  url="https://github.com/$repo/archive/refs/heads/$ref.tar.gz"
  case "$ref" in
    v*) url="https://github.com/$repo/archive/refs/tags/$ref.tar.gz" ;;
  esac

  echo "Release asset unavailable; building from source at $url"
  download "$url" "$tmp/source.tar.gz"
  mkdir "$tmp/source"
  tar -xzf "$tmp/source.tar.gz" -C "$tmp/source" --strip-components 1
  mkdir -p "$install_dir"
  build_out="$tmp/oryvexdt-built"
  (
    cd "$tmp/source"
    go build -trimpath -ldflags "-s -w -X main.version=$version" -o "$build_out" ./cmd/oryvexdt
  )
  install_tmp="$install_dir/.oryvexdt.tmp.$$"
  cp "$build_out" "$install_tmp"
  chmod 0755 "$install_tmp"
  mv "$install_tmp" "$install_dir/oryvexdt"
}

verify_candidate_version() {
  binary="$1"
  if ! is_release_version "$version"; then
    return 0
  fi
  installed_output="$("$binary" version)"
  installed="${installed_output#oryvexdt }"
  installed="${installed%% *}"
  if [ "$installed" != "$version" ]; then
    echo "error: candidate oryvexdt reports $installed, expected $version" >&2
    exit 1
  fi
}

run_server_setup() {
  if [ "$server_setup" != "1" ]; then
    return 0
  fi

  set -- setup init --out "$setup_out"
  if [ -n "$adc_path" ]; then
    set -- "$@" --adc "$adc_path"
  fi
  if [ -n "${ORYVEXDT_OAUTH_CLIENT_FILE:-}" ]; then
    set -- "$@" --oauth-client-file "$ORYVEXDT_OAUTH_CLIENT_FILE"
  fi
  if [ "${ORYVEXDT_RESET_GOOGLE_LOGIN:-}" = "1" ]; then
    set -- "$@" --reset-google-login
  fi
  if [ -n "${ORYVEXDT_CLIENT_ROUTE:-}" ]; then
    set -- "$@" --client-route "$ORYVEXDT_CLIENT_ROUTE"
  fi
  if [ -n "${ORYVEXDT_EXIT_ROUTE:-}" ]; then
    set -- "$@" --exit-route "$ORYVEXDT_EXIT_ROUTE"
  fi
  if [ -n "$exit_proxy" ]; then
    set -- "$@" --exit-proxy "$exit_proxy"
  fi

  # Use the CLI's systemd unit generator for every setup path. It quotes paths,
  # checks ownership and installs only the requested instance.
  if [ "$install_systemd" = "0" ] || ! command -v systemctl >/dev/null 2>&1; then
    set -- "$@" --start-exit=false
  else
    set -- "$@" --exit-service-name "$service_name"
    if [ -n "$service_user" ]; then
      set -- "$@" --exit-service-user "$service_user"
    fi
  fi
  echo
  echo "Running server setup..."
  "$install_dir/oryvexdt" "$@"

  if [ "$install_systemd" != "0" ] && command -v systemctl >/dev/null 2>&1; then
    service_unit="$(normalize_service_unit "$service_name")"
    dropin_dir="/etc/systemd/system/$service_unit.d"
    if [ "$install_wireproxy" = "1" ] || { [ "$install_systemd" = "1" ] && [ -e "$dropin_dir/10-wireproxy.conf" ]; }; then
      remove_oryvexdt_wireproxy_dropin "$dropin_dir"
      if [ "$install_wireproxy" = "1" ]; then
        cat >"$tmp/oryvexdt-wireproxy.conf" <<'EOF'
[Unit]
# Managed by OryvexDriveTunnel
After=wireproxy.service
Wants=wireproxy.service
EOF
        run_root mkdir -p "$dropin_dir"
        run_root install -m 0644 "$tmp/oryvexdt-wireproxy.conf" "$dropin_dir/10-wireproxy.conf"
      fi
      run_root systemctl daemon-reload
    fi
  fi
}

main() {
  parse_args "$@"
  if [ "$dev_install" != "1" ]; then
    repo="Muvixo/OryvexDriveTunnel"
    asset_base=""
  fi
  if [ -z "$require_release_asset" ]; then
    require_release_asset=1
  fi
  # shellcheck disable=SC2086
  set -- $parsed_args
  if [ "${1:-}" = "uninstall" ] || [ "${1:-}" = "--uninstall" ]; then
    case "${1:-}" in
      uninstall|--uninstall) shift ;;
    esac
    uninstall_oryvexdt "$@"
    return 0
  fi

  need uname
  need tar
  platform="$(detect_platform)"
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT INT TERM
  preflight_wireproxy_install

  if [ "$wireproxy_only" = "1" ]; then
    install_warp_wireproxy
    return 0
  fi

  if ! install_from_release "$platform" "$tmp"; then
    if [ "$require_release_asset" = "1" ] || [ "$dev_install" != "1" ]; then
      echo "error: release asset unavailable for $version; refusing source fallback" >&2
      exit 1
    fi
    install_from_source "$tmp"
  fi
  install_warp_wireproxy

  echo
  "$install_dir/oryvexdt" version
  echo "Installed: $install_dir/oryvexdt"
  ensure_oryvexdt_command
  echo
  echo "Next: run 'oryvexdt' for guided setup, including easy or personal OAuth."
  echo "Direct setup is also available: 'oryvexdt setup init --out oryvexdt-kit'."

  run_server_setup
}

if [ "${ORYVEXDT_INSTALLER_SOURCE_ONLY:-0}" != "1" ]; then
  main "$@"
fi
