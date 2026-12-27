#!/usr/bin/env sh
set -eu

tmp="$(mktemp -d)"
trap 'chmod -R u+rwx "$tmp" 2>/dev/null || true; rm -rf "$tmp"' EXIT INT TERM

platformbin="$tmp/platformbin"
mkdir -p "$platformbin"
cat >"$platformbin/uname" <<'EOF'
#!/usr/bin/env sh
case "${1:-}" in
  -s) echo Linux ;;
  -m) echo x86_64 ;;
  *) exit 1 ;;
esac
EOF
chmod 0755 "$platformbin/uname"
PATH="$platformbin:$PATH"
export PATH

make_release_bundle() {
  version="$1"
  dir="$2"
  mkdir -p "$dir/build" "$dir/assets"
  cat >"$dir/build/oryvexdt" <<EOF
#!/usr/bin/env sh
if [ "\${1:-}" = "version" ]; then
  echo "oryvexdt $version"
  exit 0
fi
echo "fake oryvexdt $version"
EOF
  chmod 0755 "$dir/build/oryvexdt"
  tar -czf "$dir/assets/OryvexDriveTunnel-CLI-linux-amd64.tar.gz" -C "$dir/build" oryvexdt
  if command -v sha256sum >/dev/null 2>&1; then
    (cd "$dir/assets" && sha256sum ./OryvexDriveTunnel-CLI-linux-amd64.tar.gz > SHA256SUMS)
  else
    (cd "$dir/assets" && shasum -a 256 ./OryvexDriveTunnel-CLI-linux-amd64.tar.gz > SHA256SUMS)
  fi
}

# 1. SK-003: Matching SHA256SUMS installs cleanly.
good="$tmp/good"
make_release_bundle v9.9.9 "$good"
ORYVEXDT_ASSET_BASE="file://$good/assets" \
  ORYVEXDT_INSTALL_DIR="$tmp/install-good" \
  sh install.sh --dev-install --version v9.9.9 >"$tmp/good.out" 2>&1
if [ "$("$tmp/install-good/oryvexdt" version)" != "oryvexdt v9.9.9" ]; then
  echo "error: matching checksum install produced wrong version" >&2
  exit 1
fi

# 2. SK-003: Mismatched SHA256SUMS is rejected and leaves no binary installed.
mismatch="$tmp/mismatch"
make_release_bundle v9.9.9 "$mismatch"
printf '0000000000000000000000000000000000000000000000000000000000000000  ./OryvexDriveTunnel-CLI-linux-amd64.tar.gz\n' \
  >"$mismatch/assets/SHA256SUMS"
if ORYVEXDT_ASSET_BASE="file://$mismatch/assets" \
  ORYVEXDT_INSTALL_DIR="$tmp/install-mismatch" \
  sh install.sh --dev-install --version v9.9.9 >"$tmp/mismatch.out" 2>&1; then
  echo "error: installer accepted mismatched SHA256SUMS" >&2
  exit 1
fi
if ! grep -Fq "checksum mismatch" "$tmp/mismatch.out"; then
  echo "error: mismatch failure did not report checksum mismatch:" >&2
  cat "$tmp/mismatch.out" >&2
  exit 1
fi
if [ -e "$tmp/install-mismatch/oryvexdt" ]; then
  echo "error: installer left oryvexdt binary installed after checksum mismatch" >&2
  exit 1
fi

# 3. SK-003: Missing SHA256SUMS fails closed and leaves no binary installed.
missing="$tmp/missing"
make_release_bundle v9.9.9 "$missing"
rm -f "$missing/assets/SHA256SUMS"
if ORYVEXDT_ASSET_BASE="file://$missing/assets" \
  ORYVEXDT_INSTALL_DIR="$tmp/install-missing" \
  sh install.sh --dev-install --version v9.9.9 >"$tmp/missing.out" 2>&1; then
  echo "error: installer succeeded without SHA256SUMS" >&2
  exit 1
fi
if [ -e "$tmp/install-missing/oryvexdt" ]; then
  echo "error: installer left oryvexdt binary installed when SHA256SUMS was missing" >&2
  exit 1
fi

# 4. SK-008: Unreadable file in file_sha256 reports a distinct read/hash error,
#    never a misleading "checksum mismatch".
if [ "$(id -u)" -ne 0 ]; then
  unreadable="$tmp/unreadable.bin"
  printf 'synthetic payload\n' >"$unreadable"
  chmod 000 "$unreadable"
  if (
    ORYVEXDT_INSTALLER_SOURCE_ONLY=1
    . ./install.sh
    verify_manifest_checksum "$unreadable" "0000000000000000000000000000000000000000000000000000000000000000"
  ) >"$tmp/unreadable.out" 2>&1; then
    echo "error: verify_manifest_checksum unexpectedly succeeded on unreadable file" >&2
    exit 1
  fi
  chmod 600 "$unreadable"
  if ! grep -Fq "failed to compute checksum" "$tmp/unreadable.out"; then
    echo "error: expected distinct failed-to-compute-checksum error, got:" >&2
    cat "$tmp/unreadable.out" >&2
    exit 1
  fi
  if grep -Fq "checksum mismatch" "$tmp/unreadable.out"; then
    echo "error: unreadable file produced misleading checksum mismatch message:" >&2
    cat "$tmp/unreadable.out" >&2
    exit 1
  fi
fi

echo "installer checksum tests ok"
