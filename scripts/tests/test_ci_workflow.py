"""Regression checks for CI coverage and least-privilege execution."""
from pathlib import Path
import unittest

import yaml

ROOT = Path(__file__).resolve().parents[2]


class CiWorkflowTests(unittest.TestCase):
    def setUp(self):
        self.text = (ROOT / ".github/workflows/ci.yml").read_text()
        # BaseLoader preserves GitHub's `on` key instead of YAML 1.1 booleans.
        self.workflow = yaml.load(self.text, Loader=yaml.BaseLoader)

    def test_triggers_and_permissions_are_safe(self):
        self.assertEqual({"push", "pull_request", "workflow_dispatch"}, set(self.workflow["on"]))
        self.assertEqual(["main"], self.workflow["on"]["push"]["branches"])
        self.assertEqual(["main"], self.workflow["on"]["pull_request"]["branches"])
        self.assertEqual({"contents": "read"}, self.workflow["permissions"])
        self.assertEqual("true", self.workflow["concurrency"]["cancel-in-progress"])
        self.assertNotIn("secrets.", self.text)

    def test_actions_are_commit_pinned_without_persisted_credentials(self):
        for job in self.workflow["jobs"].values():
            self.assertNotIn("permissions", job)
            self.assertNotIn("if", job)
            self.assertNotIn("continue-on-error", job)
            self.assertLessEqual(int(job["timeout-minutes"]), 45)
            for step in job["steps"]:
                self.assertNotIn("continue-on-error", step)
                if "if" in step:
                    self.assertTrue(step.get("uses", "").startswith("actions/upload-artifact@"))
                if "uses" not in step:
                    continue
                self.assertRegex(step["uses"], r"^[\w./-]+@[0-9a-f]{40}$")
                if step["uses"].startswith("actions/checkout@"):
                    self.assertEqual("false", step["with"]["persist-credentials"])

    def test_checks_cover_python_native_android_and_offline_instrumentation(self):
        self.assertEqual({"repository", "native", "android"}, set(self.workflow["jobs"]))
        executable = "\n".join(step.get("run", "") + "\n" + step.get("with", {}).get("script", "")
                               for job in self.workflow["jobs"].values() for step in job["steps"])
        for command in ("unittest discover", "check-repository-hygiene.py", "go test -race ./...",
                        "go vet ./...", ":core:test", ":app:testDebugUnitTest", ":app:lintDebug",
                        ":app:assembleRelease", ":app:connectedDebugAndroidTest"):
            self.assertIn(command, executable)
        self.assertNotIn("liveCatalogueProbe=true", self.text)
        emulator = next(step for step in self.workflow["jobs"]["android"]["steps"]
                        if step.get("uses", "").startswith("ReactiveCircus/android-emulator-runner@"))
        self.assertEqual("36", emulator["with"]["api-level"])
        self.assertEqual("default", emulator["with"]["target"])
        self.assertIn("-Pandroid.testInstrumentationRunnerArguments.notClass="
                      "za.co.raithlin.moontoshelf.CatalogueLiveProbeTest", emulator["with"]["script"])
        uploads = [step for step in self.workflow["jobs"]["android"]["steps"]
                   if step.get("uses", "").startswith("actions/upload-artifact@")]
        self.assertEqual(1, len(uploads))
        for step in self.workflow["jobs"]["android"]["steps"]:
            if step.get("uses", "").startswith("actions/upload-artifact@"):
                self.assertEqual("always()", step["if"])
                self.assertEqual("7", step["with"]["retention-days"])
                self.assertEqual(["core/build/reports/tests/", "core/build/test-results/",
                                  "android/app/build/reports/", "android/app/build/test-results/",
                                  "android/app/build/outputs/androidTest-results/"],
                                 step["with"]["path"].splitlines())

    def test_runner_temp_is_explicitly_selected(self):
        python_step = next(step for step in self.workflow["jobs"]["repository"]["steps"]
                           if step.get("name") == "Python regressions and repository hygiene")
        self.assertEqual("${{ runner.temp }}",
                         python_step.get("env", {}).get("TMPDIR"))

    def test_installed_ndk_is_explicitly_selected(self):
        installation = next(step for step in self.workflow["jobs"]["android"]["steps"]
                            if step.get("name") == "Install pinned Android build tools")["run"]
        self.assertIn('ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358', installation)
        self.assertIn('>> "$GITHUB_ENV"', installation)
        self.assertIn('Pkg.Revision = 28.2.13676358', installation)
        self.assertIn('source.properties', installation)
        cache = next(step for step in self.workflow["jobs"]["android"]["steps"]
                     if step.get("uses", "").startswith("gradle/actions/setup-gradle@"))
        self.assertEqual("${{ github.ref != 'refs/heads/main' }}", cache["with"]["cache-read-only"])


if __name__ == "__main__":
    unittest.main()
