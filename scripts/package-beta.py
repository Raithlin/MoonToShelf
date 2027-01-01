#!/usr/bin/env python3
"""Package a committed beta APK and matching source without private artefacts."""
import hashlib
import io
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def forbidden_source_path(name):
    if not name or "\\" in name or name.startswith("/"):
        return True
    path = PurePosixPath(name)
    if not path.parts or ".." in path.parts or ":" in path.parts[0]:
        return True
    private_dirs = {".git", ".gradle", ".idea", ".cxx", "build", "dist", "archive", "data", "secrets",
                    "signing", "captures", "device-captures", "browser-profile", "__pycache__"}
    if any(part in private_dirs for part in path.parts):
        return True
    base = path.name.lower()
    if re.search(r"\.(?:db|sqlite|sqlite3)(?:-(?:wal|shm|journal))?$", base):
        return True
    if base == ".env" or base.startswith(".env.") or base.startswith("receiver-android"):
        return True
    if base in {"local.properties", "debug-signing.properties", "key.properties", "keystore.properties"}:
        return True
    return path.suffix.lower() in {".apk", ".aab", ".apks", ".aar", ".so", ".db", ".sqlite", ".sqlite3",
                                  ".epub", ".po", ".mrpro", ".log", ".jks", ".keystore", ".pem", ".key", ".p12"}


def validate_source_names(names):
    if not names or len(names) != len(set(names)) or any(forbidden_source_path(name) for name in names):
        raise ValueError("Source archive contains missing, duplicate, unsafe or private paths")


def command(*args):
    return subprocess.check_output(args, cwd=ROOT, text=True).strip()


def tester_notes(text):
    for name in ("ANDROID-FOUNDATION.md", "F-DROID.md"):
        text = re.sub(r"\[[^\]]+\]\(" + re.escape(name) + r"\)",
                      f"`docs/{name}` in `corresponding-source.zip`", text)
    for name in ("LICENSE.md", "COPYING", "THIRD_PARTY_NOTICES.md"):
        text = text.replace(f"](../{name})", f"]({name})")
    return text


def main():
    if command("git", "status", "--porcelain", "--untracked-files=all"):
        raise ValueError("Commit source changes before packaging the matching source archive")
    metadata_path = ROOT / "android/app/build/outputs/apk/beta/output-metadata.json"
    metadata = json.loads(metadata_path.read_text())
    element, = metadata["elements"]
    version = element["versionName"]
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+-beta\.[0-9]+", version):
        raise ValueError("Expected a beta version name")
    apk = metadata_path.parent / element["outputFile"]
    if apk.parent != metadata_path.parent or not apk.is_file():
        raise ValueError("Missing or unsafe beta APK path")
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0"
    signature = command(str(tools / "apksigner"), "verify", "--print-certs", str(apk))
    certificate = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]+)", signature)
    if not certificate:
        raise ValueError("No verified APK signing certificate")
    badging = command(str(tools / "aapt"), "dump", "badging", str(apk))
    if "application-debuggable" in badging or "sdkVersion:'36'" not in badging:
        raise ValueError("Beta must be non-debuggable and require API 36")
    if "name='za.co.raithlin.moontoshelf'" not in badging or f"versionName='{version}'" not in badging:
        raise ValueError("APK identity does not match beta metadata")
    command(str(tools / "zipalign"), "-c", "-P", "16", "4", str(apk))
    source = subprocess.check_output(["git", "archive", "--format=zip", "HEAD"], cwd=ROOT)
    with zipfile.ZipFile(io.BytesIO(source)) as archive:
        entries = [entry for entry in archive.infolist() if not entry.is_dir()]
        validate_source_names([entry.filename for entry in entries])
        for entry in entries:
            if stat.S_ISLNK(entry.external_attr >> 16) or archive.read(entry)[:4] == b"\x7fELF":
                raise ValueError("Source archive contains a symlink or compiled native executable")
        for required in ("COPYING", "README.md", "THIRD_PARTY_NOTICES.md", "gradlew", "docs/BETA-TESTING.md"):
            if required not in archive.namelist():
                raise ValueError("Source archive is missing required build/licence documentation")
    output = ROOT / "dist" / f"moontoshelf-{version}"
    if output.exists():
        raise ValueError("Beta package already exists; do not silently replace a distributed version")
    with tempfile.TemporaryDirectory(prefix="moontoshelf-beta-") as temporary:
        stage = Path(temporary)
        apk_name = f"MoonToShelf-{version}.apk"
        shutil.copyfile(apk, stage / apk_name)
        (stage / "corresponding-source.zip").write_bytes(source)
        (stage / "TESTING.md").write_text(tester_notes((ROOT / "docs/BETA-TESTING.md").read_text()))
        for source_name, target_name in (("LICENSE.md", "LICENSE.md"), ("COPYING", "COPYING"),
                                         ("THIRD_PARTY_NOTICES.md", "THIRD_PARTY_NOTICES.md")):
            shutil.copyfile(ROOT / source_name, stage / target_name)
        info = {"version": version, "versionCode": element["versionCode"],
                "applicationId": metadata["applicationId"], "sourceCommit": command("git", "rev-parse", "HEAD"),
                "apk": apk_name, "debuggable": False, "signingIdentity": "existing development identity; not a final production key",
                "certificateSha256": certificate.group(1), "minimumAndroidApi": 36}
        (stage / "RELEASE-INFO.json").write_text(json.dumps(info, indent=2) + "\n")
        sums = [f"{hashlib.sha256(file.read_bytes()).hexdigest()}  {file.name}" for file in sorted(stage.iterdir())]
        (stage / "SHA256SUMS").write_text("\n".join(sums) + "\n")
        bundle = stage / f"MoonToShelf-{version}-testers.zip"
        with zipfile.ZipFile(bundle, "w", zipfile.ZIP_DEFLATED) as archive:
            for file in sorted(stage.iterdir()):
                if file != bundle:
                    archive.write(file, file.name)
        output.parent.mkdir(parents=True, exist_ok=True)
        shutil.copytree(stage, output)
    print(f"Packaged {version} from {info['sourceCommit']}")
    print(output / apk_name)
    print(output / bundle.name)


if __name__ == "__main__":
    main()
