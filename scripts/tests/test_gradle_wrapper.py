"""Keep the shipped wrapper aligned with the declared Gradle distribution."""
import hashlib
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]


class GradleWrapperTests(unittest.TestCase):
    def test_gradle_8_13_wrapper_matches_official_checksum(self):
        lines = (ROOT / "gradle/wrapper/gradle-wrapper.properties").read_text().splitlines()
        properties = dict(line.strip().split("=", 1) for line in lines
                          if line.strip() and not line.lstrip().startswith(("#", "!")))
        self.assertEqual(r"https\://services.gradle.org/distributions/gradle-8.13-bin.zip",
                         properties["distributionUrl"])
        # Published at services.gradle.org/distributions/gradle-8.13-wrapper.jar.sha256.
        expected = "81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f"
        actual = hashlib.sha256((ROOT / "gradle/wrapper/gradle-wrapper.jar").read_bytes()).hexdigest()
        self.assertEqual(expected, actual, "Wrapper JAR must match the declared Gradle 8.13 version")


if __name__ == "__main__":
    unittest.main()
