#!/usr/bin/env sh
set -eu

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT INT TERM

# The installer targets Linux. Simulate its platform on macOS CI too, while
# keeping the release/download behavior under test identical.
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

make_asset() {
  version="$1"
  dir="$2"
  mkdir -p "$dir/build" "$dir/assets"
  cat >"$dir/build/oryvexdt" <<EOF
#!/usr/bin/env sh
if [ "\${1:-}" = "version" ]; then
  echo "oryvexdt $version"
  exit 0
fi
if [ "\${1:-}" = "setup" ]; then
  printf '%s\n' "\$@" >"\$ORYVEXDT_TEST_ARGV"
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

if sh install.sh --version main >/tmp/oryvexdt-installer-main.out 2>&1; then
  echo "error: installer accepted non-release version main" >&2
  exit 1
fi

good="$tmp/good"
make_asset v9.9.9 "$good"
ORYVEXDT_ASSET_BASE="file://$good/assets" \
  ORYVEXDT_INSTALL_DIR="$tmp/install-good" \
  sh install.sh --dev-install --version v9.9.9 >/tmp/oryvexdt-installer-good.out 2>&1

if [ "$("$tmp/install-good/oryvexdt" version)" != "oryvexdt v9.9.9" ]; then
  echo "error: installer smoke installed wrong fake version" >&2
  exit 1
fi

# No real service is touched. The fake release records the exact argv from the
# normal installer entry point, including the custom kit, service and identity.
cat >"$platformbin/systemctl" <<'EOF'
#!/usr/bin/env sh
exit 1
EOF
chmod 0755 "$platformbin/systemctl"
kit="$tmp/team kit"
for manage in 0 1; do
  ORYVEXDT_ASSET_BASE="file://$good/assets" ORYVEXDT_INSTALL_DIR="$tmp/team bin" \
    ORYVEXDT_SETUP_OUT="$kit" ORYVEXDT_SERVICE_NAME=oryvexdt-test-instance \
    ORYVEXDT_SERVICE_USER=test-runner ORYVEXDT_SERVER_SETUP=1 ORYVEXDT_INSTALL_SYSTEMD="$manage" \
    ORYVEXDT_TEST_ARGV="$tmp/setup-argv" sh install.sh --dev-install --version v9.9.9 >"$tmp/setup.out" 2>&1
  {
    printf '%s\n' setup init --out "$kit"
    if [ "$manage" = "0" ]; then
      printf '%s\n' --start-exit=false
    else
      printf '%s\n' --exit-service-name oryvexdt-test-instance --exit-service-user test-runner
    fi
  } >"$tmp/want-argv"
  diff -u "$tmp/want-argv" "$tmp/setup-argv"
done

bad="$tmp/bad"
make_asset v9.9.8 "$bad"
if ORYVEXDT_ASSET_BASE="file://$bad/assets" \
  ORYVEXDT_INSTALL_DIR="$tmp/install-bad" \
  sh install.sh --dev-install --version v9.9.9 >/tmp/oryvexdt-installer-bad.out 2>&1; then
  echo "error: installer accepted release asset with mismatched version" >&2
  exit 1
fi
if [ -e "$tmp/install-bad/oryvexdt" ]; then
  echo "error: installer left mismatched fake binary installed" >&2
  exit 1
fi

fakebin="$tmp/fakebin"
mkdir -p "$fakebin"
cat >"$fakebin/curl" <<EOF
#!/usr/bin/env sh
printf '%s\n' "\$*" >"$tmp/curl-args"
exit 22
EOF
chmod 0755 "$fakebin/curl"

if PATH="$fakebin:$PATH" \
  ORYVEXDT_REPO=bad/repo \
  ORYVEXDT_ASSET_BASE="file://$good/assets" \
  ORYVEXDT_INSTALL_DIR="$tmp/install-hostile" \
  sh install.sh --version v9.9.9 >/tmp/oryvexdt-installer-hostile.out 2>&1; then
  echo "error: installer accepted hostile release env without --dev-install" >&2
  exit 1
fi
if grep -Eq 'file://|bad/repo' "$tmp/curl-args"; then
  echo "error: installer used hostile ORYVEXDT_REPO or ORYVEXDT_ASSET_BASE in normal mode" >&2
  cat "$tmp/curl-args" >&2
  exit 1
fi
if ! grep -Fq 'github.com/Muvixo/OryvexDriveTunnel/releases/download/v9.9.9/OryvexDriveTunnel-CLI-linux-amd64.tar.gz' "$tmp/curl-args"; then
  echo "error: installer did not use canonical release URL in normal mode" >&2
  cat "$tmp/curl-args" >&2
  exit 1
fi
if [ -e "$tmp/install-hostile/oryvexdt" ]; then
  echo "error: installer left binary installed after hostile-env release failure" >&2
  exit 1
fi

echo "installer smoke ok"
