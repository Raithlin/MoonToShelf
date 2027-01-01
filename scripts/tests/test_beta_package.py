"""Synthetic source trees for beta-package privacy guards; no real APK fixtures."""
import importlib.util
from pathlib import Path
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / "package-beta.py"


class BetaPackageTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        spec = importlib.util.spec_from_file_location("beta_package", SCRIPT)
        cls.module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.module)

    def test_allows_source_and_required_wrapper(self):
        for path in ("README.md", "COPYING", "gradle.properties", "gradle/wrapper/gradle-wrapper.jar",
                     "android/app/src/main/AndroidManifest.xml", "native/receiver/bridge/server.go"):
            self.assertFalse(self.module.forbidden_source_path(path), path)

    def test_rejects_private_and_generated_paths(self):
        for path in (".env", ".env.local", "debug-signing.properties", "android/local.properties",
                     "signing/release.jks", "archive/ruby-prototype/README.md", "data/library.csv",
                     "captures/book.po", "browser-profile/Default/Cookies", "android/app/build/output.txt",
                     "dist/testers.zip", "native/receiver/generated.aar", "book.epub", "private.db",
                     "private.key", "private.db-wal", "private.sqlite-shm", ".idea/workspace.xml", ".git/config", "receiver-android-arm64"):
            self.assertTrue(self.module.forbidden_source_path(path), path)

    def test_rejects_unsafe_archive_names(self):
        for path in ("../escape", "/absolute", "android/../../escape", "C:\\private.key", "C:/private", "a\\..\\b"):
            self.assertTrue(self.module.forbidden_source_path(path), path)

    def test_packaged_guide_keeps_licence_links_and_names_source_docs(self):
        text = "[Build](ANDROID-FOUNDATION.md) [F-Droid](F-DROID.md) [Scope](../LICENSE.md) [GPL](../COPYING) [Notices](../THIRD_PARTY_NOTICES.md)"
        notes = self.module.tester_notes(text)
        self.assertIn("`docs/ANDROID-FOUNDATION.md` in `corresponding-source.zip`", notes)
        self.assertIn("`docs/F-DROID.md` in `corresponding-source.zip`", notes)
        for target in ("LICENSE.md", "COPYING", "THIRD_PARTY_NOTICES.md"):
            self.assertIn(f"]({target})", notes)

    def test_empty_and_duplicate_source_names_are_rejected(self):
        self.assertRaises(ValueError, self.module.validate_source_names, [])
        self.assertRaises(ValueError, self.module.validate_source_names, ["README.md", "README.md"])
        self.assertRaises(ValueError, self.module.validate_source_names, ["README.md", ".env"])
        self.module.validate_source_names(["README.md", "COPYING"])


if __name__ == "__main__":
    unittest.main()
