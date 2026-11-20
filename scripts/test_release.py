import json
from pathlib import Path
import tempfile
import unittest

from release import obtainium_config, package, verify_certificate, version_fields


class ReleaseTests(unittest.TestCase):
    def test_version_codes_increase_and_exceed_the_original_local_build(self):
        self.assertEqual(("0.2.0", 2000), version_fields("v0.2.0"))
        self.assertGreater(version_fields("v0.2.1")[1], version_fields("v0.2.0")[1])
        self.assertGreater(version_fields("v1.0.0")[1], version_fields("v0.999.999")[1])

    def test_invalid_or_overflowing_release_versions_fail(self):
        for version in ("0.2", "v01.2.3", "v0.2.0-beta", "v1.1000.0", "v9999.0.0", "v0.0.0"):
            with self.subTest(version=version), self.assertRaises(ValueError):
                version_fields(version)

    def test_a_different_signer_cannot_publish_an_update(self):
        verify_certificate("Signer #1 certificate SHA-256 digest: aabb", "aabb")
        with self.assertRaises(ValueError):
            verify_certificate("Signer #1 certificate SHA-256 digest: ccdd", "aabb")

    def test_repository_and_obtainium_metadata_are_bounded(self):
        self.assertEqual("com.readerh.app", obtainium_config("owner/repository")["id"])
        with self.assertRaises(ValueError):
            obtainium_config("https://example.org/invalid")

    def test_public_release_assets_include_digest_and_update_configuration(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            apk = root / "input.apk"
            apk.write_bytes(b"a fixture artifact")
            output = root / "assets"
            manifest = package(apk, output, "owner/repository", "v0.2.0")
            self.assertEqual(apk.read_bytes(), (output / "Reader-android16.apk").read_bytes())
            self.assertIn(manifest["sha256"], (output / "Reader-android16.apk.sha256").read_text())
            self.assertEqual(2000, json.loads((output / "release.json").read_text())["versionCode"])
            self.assertEqual("https://github.com/owner/repository", json.loads((output / "obtainium.json").read_text())["url"])
            self.assertIn("obtainium", (output / "release-notes.md").read_text())


if __name__ == "__main__":
    unittest.main()
