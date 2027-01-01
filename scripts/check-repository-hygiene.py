#!/usr/bin/env python3
"""Check the reference archive and private-artifact exclusions without reading user data."""
from pathlib import Path
import hashlib
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
ARCHIVE = ROOT / "archive" / "ruby-prototype"
PRIVATE_PATHS = [
    "archive/ruby-prototype/README.md",
    "archive/ruby-prototype/test/fixtures/readsync/example.po",
    "data/private.csv",
    "archive/ruby-prototype/data/private.csv",
    "archive/ruby-prototype/secrets/credential.txt",
    "archive/ruby-prototype/vendor/cache/private.gem",
    "android/app/build/outputs/apk/release/app.apk",
    "android/.gradle/cache.bin",
    "android/local.properties",
    "signing/release.jks",
    "signing/release.keystore",
    "android/keystore.properties",
    "device-captures/private.po",
    "dist/moontoshelf-beta/testers.zip",
]
SOURCE_PATHS = [
    "android/app/src/main/AndroidManifest.xml",
    "spikes/001-offline-loopback/main.go",
    "COPYING",
    "README.md",
]


def ignored(paths):
    result = subprocess.run(
        ["git", "check-ignore", "--no-index", "--stdin"],
        input="\n".join(paths) + "\n", text=True, capture_output=True, cwd=ROOT,
        check=False,
    )
    if result.returncode not in (0, 1):
        raise RuntimeError("git check-ignore failed")
    return set(result.stdout.splitlines())


def check():
    errors = []
    missing = set(PRIVATE_PATHS) - ignored(PRIVATE_PATHS)
    if missing:
        errors.append(f"{len(missing)} private/build path patterns are not excluded")
    if ignored(SOURCE_PATHS):
        errors.append("An application/source path is incorrectly excluded")
    for name in ("Gemfile", "Gemfile.lock", "Rakefile", "bin", "lib", "public", "test"):
        if (ROOT / name).exists():
            errors.append(f"Ruby prototype still active at root: {name}")
    manifest = ARCHIVE / "SHA256SUMS"
    seen = set()
    if ARCHIVE.exists() and not manifest.is_file():
        errors.append("Ruby reference archive manifest is missing")
    elif manifest.is_file():
        entries = manifest.read_text(encoding="utf-8").splitlines()
        for line in entries:
            digest, separator, relative = line.partition("  ")
            path = ARCHIVE / relative
            if not separator or not path.resolve().is_relative_to(ARCHIVE.resolve()) or relative in seen:
                errors.append("Invalid or duplicate archive manifest entry")
                continue
            seen.add(relative)
            if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
                errors.append("An archived source file is missing or differs from its snapshot")
        if not entries:
            errors.append("Archive manifest is empty")
    if errors:
        for error in errors:
            print(f"FAIL: {error}", file=sys.stderr)
        return 1
    archive_status = f"{len(seen)} archived source files unchanged" if manifest.is_file() else "local archive absent (not required)"
    print(f"PASS: {archive_status}; local-reference/private/build paths excluded")
    return 0


if __name__ == "__main__":
    raise SystemExit(check())
