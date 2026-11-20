"""Check the bounded public source tree for private artifacts and optional text patterns."""

import argparse
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SOURCE_DIRECTORIES = (".github", "app/src", "config", "docs", "gradle", "scripts")
SOURCE_FILES = (".gitignore", "AGENTS.md", "README.md", "PRODUCT.md", "DESIGN.md", "build.gradle.kts", "settings.gradle.kts", "gradle.properties", "gradlew", "gradlew.bat", "app/build.gradle.kts", "app/proguard-rules.pro", "dist/README.md", "dist/Reader-android16.apk.sha256", "dist/obtainium.json", "dist/release.json", "dist/release-notes.md")
PRIVATE_DIRECTORIES = {".tooling", ".dual-graph", ".gradle", ".kotlin", ".idea", ".signing", "private-library-test-data", "build", "__pycache__"}
PRIVATE_EXTENSIONS = {".apk", ".zip", ".cbz", ".pdf", ".epub", ".jks", ".keystore", ".p12", ".pfx"}
TEXT_EXTENSIONS = {".md", ".kt", ".kts", ".py", ".ps1", ".yml", ".yaml", ".xml", ".json", ".properties", ".bat", ".sh", ".sha256"}


def source_files():
    git = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, capture_output=True)
    if git.returncode == 0 and git.stdout:
        return [ROOT / name for name in git.stdout.decode().split("\0") if name]
    files = [ROOT / name for name in SOURCE_FILES if (ROOT / name).is_file()]
    for directory in SOURCE_DIRECTORIES:
        base = ROOT / directory
        if base.is_dir():
            files.extend(path for path in base.rglob("*") if path.is_file() and not PRIVATE_DIRECTORIES.intersection(path.relative_to(ROOT).parts))
    return sorted(set(files))


def audit(patterns=()):
    failures = []
    files = source_files()
    expressions = [re.compile(pattern, re.IGNORECASE) for pattern in patterns]
    private_key = re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----")
    for path in files:
        relative = path.relative_to(ROOT)
        if PRIVATE_DIRECTORIES.intersection(relative.parts) or path.suffix.lower() in PRIVATE_EXTENSIONS or path.name in {"local.properties", "opencode.json"}:
            failures.append(f"Private/generated file in public source: {relative}")
            continue
        if any(expression.search(str(relative)) for expression in expressions):
            failures.append(f"Restricted path term: {relative}")
        if path.suffix.lower() in TEXT_EXTENSIONS or path.name in {".gitignore", "gradlew"}:
            text = path.read_text(encoding="utf-8")
            if private_key.search(text):
                failures.append(f"Private signing material in source: {relative}")
            if any(expression.search(text) for expression in expressions):
                failures.append(f"Restricted source term: {relative}")
    return files, failures


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--forbidden-pattern", action="append", default=[])
    args = parser.parse_args()
    files, failures = audit(args.forbidden_pattern)
    if failures:
        print("\n".join(failures), file=sys.stderr)
        raise SystemExit(1)
    print(f"Public source audit passed: {len(files)} files; no private/generated artifacts or restricted matches.")


if __name__ == "__main__":
    main()
