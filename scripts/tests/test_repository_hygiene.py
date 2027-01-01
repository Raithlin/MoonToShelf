"""Regression checks for source-only checkouts and optional local archives."""
from pathlib import Path
import hashlib
import os
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class RepositoryHygieneTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix="moon-hygiene-", dir=os.environ["TMPDIR"])
        self.root = Path(self.temporary.name)
        (self.root / "scripts").mkdir()
        shutil.copyfile(ROOT / "scripts/check-repository-hygiene.py", self.root / "scripts/check-repository-hygiene.py")
        rules = (ROOT / ".gitignore").read_text(encoding="utf-8")
        (self.root / ".gitignore").write_text(rules + "\n/archive/\n", encoding="utf-8")
        subprocess.run(["git", "init", "--quiet"], cwd=self.root, check=True, capture_output=True)

    def tearDown(self):
        self.temporary.cleanup()

    def check(self):
        return subprocess.run(
            ["python", "scripts/check-repository-hygiene.py"], cwd=self.root,
            capture_output=True, text=True, check=False,
        )

    def add_archive(self):
        archive = self.root / "archive/ruby-prototype"
        archive.mkdir(parents=True)
        body = b"synthetic archived reference\n"
        (archive / "reference.txt").write_bytes(body)
        (archive / "SHA256SUMS").write_text(
            hashlib.sha256(body).hexdigest() + "  reference.txt\n", encoding="utf-8"
        )
        return archive

    def test_fresh_checkout_does_not_require_private_local_archive(self):
        result = self.check()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("archive absent", result.stdout)

    def test_existing_ignored_archive_is_still_verified(self):
        self.add_archive()
        result = self.check()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("1 archived source files unchanged", result.stdout)

    def test_corrupt_local_archive_still_fails_integrity_check(self):
        archive = self.add_archive()
        (archive / "reference.txt").write_text("changed\n", encoding="utf-8")
        result = self.check()
        self.assertNotEqual(0, result.returncode)
        self.assertIn("differs from its snapshot", result.stderr)


if __name__ == "__main__":
    unittest.main()
