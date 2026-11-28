"""Deterministic versioning and public APK release metadata (standard library only)."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
from urllib.parse import quote


def version_fields(tag: str) -> tuple[str, int]:
    version = tag.removeprefix("v")
    match = re.fullmatch(r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)", version)
    if not match:
        raise ValueError("Use a stable semantic version such as v0.2.0.")
    major, minor, patch = map(int, match.groups())
    if minor > 999 or patch > 999:
        raise ValueError("Minor and patch components must be at most 999.")
    code = major * 1_000_000 + minor * 1_000 + patch
    if not 1 <= code <= 2_100_000_000:
        raise ValueError("The version is outside Android's supported version-code range.")
    return version, code


def obtainium_config(repository: str) -> dict[str, str]:
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repository):
        raise ValueError("Use owner/repository for the release repository.")
    return {"id": "com.readerh.app", "url": f"https://github.com/{repository}", "author": repository.split("/")[0], "name": "Reader"}


def verify_certificate(report: str, expected: str) -> None:
    match = re.search(r"Signer #1 certificate SHA-256 digest:\s*([0-9a-fA-F:]+)", report)
    actual = match.group(1).replace(":", "").lower() if match else ""
    if actual != expected.strip().replace(":", "").lower():
        raise ValueError("The APK signing certificate does not match the installed Reader signing identity.")


def package(apk: Path, output: Path, repository: str, version: str) -> dict:
    name, code = version_fields(version)
    config = obtainium_config(repository)
    if not apk.is_file():
        raise ValueError("Build the release APK before packaging it.")
    output.mkdir(parents=True, exist_ok=True)
    destination = output / "Reader-android16.apk"
    shutil.copyfile(apk, destination)
    with destination.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    (output / "Reader-android16.apk.sha256").write_text(f"{digest}  Reader-android16.apk\n", encoding="utf-8")
    (output / "obtainium.json").write_text(json.dumps(config, indent=2) + "\n", encoding="utf-8")
    manifest = {"package": "com.readerh.app", "versionName": name, "versionCode": code, "minSdk": 36, "repository": config["url"], "apk": destination.name, "sha256": digest}
    (output / "release.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    deep_link = "obtainium://app/" + quote(json.dumps(config, separators=(",", ":")), safe="")
    update_link = "https://apps.obtainium.imranr.dev/redirect?r=" + quote(deep_link, safe="")
    notes = f"""# Reader {name}

Android 16+ offline PDF/EPUB and ZIP/CBZ reading, with a separate Private Library.

- Download `Reader-android16.apk` and install it as an update.
- In Private Library, tap the download arrow to find a gallery by number, title, or link. Choose the website's ZIP download and keep Reader open until the import finishes.
- The signing identity is checked against the existing Reader certificate.
- [Set up Obtainium updates]({update_link}).
- Package: `com.readerh.app`; version code: `{code}`.

The app imports your local files; release assets contain no private documents or signing keys.
"""
    (output / "release-notes.md").write_text(notes, encoding="utf-8")
    return manifest


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    version_parser = commands.add_parser("version")
    version_parser.add_argument("tag")
    certificate_parser = commands.add_parser("certificate")
    certificate_parser.add_argument("report", type=Path)
    certificate_parser.add_argument("expected", type=Path)
    package_parser = commands.add_parser("package")
    package_parser.add_argument("--apk", type=Path, required=True)
    package_parser.add_argument("--output", type=Path, required=True)
    package_parser.add_argument("--repository", required=True)
    package_parser.add_argument("--version", required=True)
    args = parser.parse_args()
    if args.command == "version":
        version, code = version_fields(args.tag)
        values = f"version={version}\nversion_code={code}\ntag=v{version}\n"
        if os.environ.get("GITHUB_OUTPUT"):
            with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as stream:
                stream.write(values)
        print(values, end="")
    elif args.command == "certificate":
        verify_certificate(args.report.read_text(encoding="utf-8"), args.expected.read_text(encoding="utf-8"))
        print("Signing identity verified.")
    else:
        print(json.dumps(package(args.apk, args.output, args.repository, args.version), indent=2))


if __name__ == "__main__":
    main()
