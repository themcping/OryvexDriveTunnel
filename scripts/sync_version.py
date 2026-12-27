#!/usr/bin/env python3
"""Synchronize the Oryvex DriveTunnel version across all platforms from a Git tag or semver.

Usage:
  python3 scripts/sync_version.py v1.0.0
  python3 scripts/sync_version.py 1.0.0
  python3 scripts/sync_version.py            # reads repo root VERSION file
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SEMVER_RE = re.compile(r"^v?(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?)$")


def parse_version(raw: str) -> tuple[str, str]:
    value = raw.strip()
    match = SEMVER_RE.match(value)
    if not match:
        raise SystemExit(f"error: invalid semver/tag {raw!r}; expected vX.Y.Z or X.Y.Z")
    semver = match.group(1)
    base_semver = semver.split("+", 1)[0]
    return semver, base_semver


def compute_android_version_code(semver: str) -> int:
    core = semver.split("-", 1)[0].split("+", 1)[0]
    major, minor, patch = (int(part) for part in core.split(".")[:3])
    computed = major * 10000 + minor * 100 + patch
    return max(63, computed)


def update_desktop_go_version(path: Path, version: str) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    updated, count = re.subn(
        r'(?m)^(const defaultAppVersion = ")[^"]+(")',
        rf'\g<1>{version}\g<2>',
        text,
        count=1,
    )
    if count != 1:
        raise SystemExit(f"error: failed to update defaultAppVersion in {path}")
    path.write_text(updated, encoding="utf-8")



def update_windows_rc(path: Path, version: str) -> None:
    if not path.is_file():
        return
    core = version.split("-", 1)[0].split("+", 1)[0]
    parts = [int(x) for x in core.split(".")[:3]]
    while len(parts) < 3:
        parts.append(0)
    comma_ver = f"{parts[0]},{parts[1]},{parts[2]},0"
    dot_ver = f"{parts[0]}.{parts[1]}.{parts[2]}.0"
    text = path.read_text(encoding="utf-8")
    text = re.sub(r'(?m)^(FILEVERSION\s+)[0-9,]+', rf'\g<1>{comma_ver}', text)
    text = re.sub(r'(?m)^(PRODUCTVERSION\s+)[0-9,]+', rf'\g<1>{comma_ver}', text)
    text = re.sub(r'(VALUE "FileVersion",\s+")[^"]+(")', rf'\g<1>{dot_ver}\g<2>', text)
    text = re.sub(r'(VALUE "ProductVersion",\s+")[^"]+(")', rf'\g<1>{dot_ver}\g<2>', text)
    path.write_text(text, encoding="utf-8")


def update_android_gradle(path: Path, version: str, version_code: int) -> None:
    text = path.read_text(encoding="utf-8")
    text, count1 = re.subn(
        r'providers\.gradleProperty\("oryvexdt\.version"\)\.orElse\("[^"]+"\)',
        f'providers.gradleProperty("oryvexdt.version").orElse("{version}")',
        text,
        count=1,
    )
    text, count2 = re.subn(
        r'(?m)^(\s*versionCode\s*=\s*)\d+',
        rf'\g<1>{version_code}',
        text,
        count=1,
    )
    if count1 != 1 or count2 != 1:
        raise SystemExit(f"error: failed to update version/versionCode in {path}")
    path.write_text(text, encoding="utf-8")


def update_ios_project(path: Path, version: str) -> None:
    if not path.is_file():
        return
    text = path.read_text(encoding="utf-8")
    updated, count = re.subn(
        r'(?m)^(\s*MARKETING_VERSION:\s*")[^"]+(")',
        rf'\g<1>{version}\g<2>',
        text,
        count=1,
    )
    if count == 1:
        path.write_text(updated, encoding="utf-8")


def main() -> None:
    version_file = ROOT / "VERSION"
    if len(sys.argv) > 1 and sys.argv[1].strip():
        raw = sys.argv[1]
    elif version_file.is_file():
        raw = version_file.read_text(encoding="utf-8").strip()
    else:
        raise SystemExit("error: pass a version/tag argument or create a VERSION file")

    semver, base_semver = parse_version(raw)
    version_code = compute_android_version_code(semver)

    version_file.write_text(semver + "\n", encoding="utf-8")
    if (ROOT / "clients/desktop/version_default.go").is_file():
        update_desktop_go_version(ROOT / "clients/desktop/version_default.go", semver)
    update_windows_rc(ROOT / "clients/desktop/windows/oryvexdt.rc", semver)
    update_windows_rc(ROOT / "clients/desktop/windows/oryvexdt_sidecar.rc", semver)
    update_android_gradle(ROOT / "clients/android/app/build.gradle.kts", semver, version_code)
    update_ios_project(ROOT / "clients/ios/project.yml", base_semver)

    print(f"Synced all targets to v{semver} (Android versionCode={version_code})")


if __name__ == "__main__":
    main()
