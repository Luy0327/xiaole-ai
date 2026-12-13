"""Exercise the installed CLI boundary, without an Android device or network."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest


SOURCE = Path(__file__).resolve().parents[2] / "app/src/main/assets/android-toolchain/xiaole-android.py"


class AndroidToolchainCommandTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / "tool chain"
        self.root.mkdir()
        (self.root / "bin").mkdir()
        self.command = self.root / "bin/xiaole-android.py"
        if SOURCE.exists():
            shutil.copyfile(SOURCE, self.command)
        self.project = Path(self.temp.name) / "project 'quoted'; literal"
        self.project.mkdir()
        self.output = Path(self.temp.name) / "invocation.json"
        self.manifest = {
            "bundleId": "fixture-1", "buildToolsVersion": "37.0.0", "sdkApi": "37.2",
            "ndkVersion": "31.0.16996043-beta1", "ndkDirectory": "31.0.16996043",
            "components": ["android_build"], "jdkDirectory": "jdk",
        }
        self.write_manifest()
        self.env = dict(os.environ, CAPTURE=str(self.output))

    def write_manifest(self):
        (self.root / "manifest.json").write_text(json.dumps(self.manifest))

    def cli(self, *args):
        return subprocess.run([sys.executable, str(self.command), *args], env=self.env,
                              text=True, capture_output=True, timeout=15)

    def wrapper(self, exit_code=0):
        wrapper = self.project / "gradlew"
        wrapper.write_text("#!/bin/sh\nexec " + shutil.which("python") + " -c " +
                           "'import json,os,sys;json.dump({\"args\":sys.argv[1:],\"cwd\":os.getcwd(),"
                           "\"sdk\":os.environ.get(\"ANDROID_HOME\"),\"java\":os.environ.get(\"JAVA_HOME\")},"
                           "open(os.environ[\"CAPTURE\"],\"w\"));sys.exit(" + str(exit_code) + ")' \"$@\"\n")

    def test_missing_wrapper_reports_actionable_error(self):
        result = self.cli("build", "--project", str(self.project), "--", "assembleDebug")
        self.assertEqual(64, result.returncode, result.stderr)
        self.assertIn("GRADLE_WRAPPER_REQUIRED", result.stderr)
        self.assertFalse(self.output.exists())

    def test_build_preserves_arguments_and_initializes_clean_environment(self):
        self.wrapper()
        result = self.cli("build", "--project", str(self.project), "--", "assembleDebug", "-Pvalue=two words;$x")
        self.assertEqual(0, result.returncode, result.stderr)
        capture = json.loads(self.output.read_text())
        self.assertEqual(str(self.project), capture["cwd"])
        self.assertEqual(str(self.root / "sdk"), capture["sdk"])
        self.assertEqual(str(self.root / "jdk"), capture["java"])
        self.assertIn("-Pvalue=two words;$x", capture["args"])
        self.assertIn("-Pandroid.builder.sdkDownload=false", capture["args"])
        self.assertIn("-Pandroid.aapt2FromMavenOverride=" + str(self.root / "sdk/build-tools/37.0.0/aapt2"), capture["args"])
        self.assertFalse((self.project / "local.properties").exists())
        self.assertFalse((self.project / "gradle.properties").exists())

    def test_build_propagates_wrapper_failure(self):
        self.wrapper(23)
        result = self.cli("build", "--project", str(self.project), "--", "assembleDebug")
        self.assertEqual(23, result.returncode, result.stderr)

    def test_conflicting_sdk_path_does_not_mutate_project(self):
        self.wrapper()
        props = self.project / "local.properties"
        props.write_text("sdk.dir=/some/other/sdk\n")
        result = self.cli("build", "--project", str(self.project), "--", "assembleDebug")
        self.assertEqual(64, result.returncode, result.stderr)
        self.assertIn("SDK_PATH_CONFLICT", result.stderr)
        self.assertEqual("sdk.dir=/some/other/sdk\n", props.read_text())
        self.assertFalse(self.output.exists())

    def test_explicit_unavailable_ndk_is_rejected_before_gradle(self):
        self.wrapper()
        (self.project / "build.gradle.kts").write_text('android { ndkVersion = "30.0.16248370" }')
        result = self.cli("build", "--project", str(self.project), "--", "assembleDebug")
        self.assertEqual(64, result.returncode, result.stderr)
        self.assertIn("NDK_VERSION_UNAVAILABLE", result.stderr)
        self.assertFalse(self.output.exists())

    def test_doctor_does_not_claim_unperformed_gradle_validation(self):
        result = self.cli("doctor")
        self.assertEqual(0, result.returncode, result.stderr)
        report = json.loads(result.stdout)
        self.assertEqual("fixture-1", report["bundleId"])
        self.assertFalse(report["gradleVerified"])
        self.assertFalse(report["nativeInstalled"])

    def test_missing_component_and_unknown_command_fail_clearly(self):
        self.manifest["components"] = []
        self.write_manifest()
        result = self.cli("build", "--project", str(self.project))
        self.assertEqual(64, result.returncode, result.stderr)
        self.assertIn("ANDROID_BUILD_REQUIRED", result.stderr)
        self.assertEqual(64, self.cli("unexpected").returncode)


if __name__ == "__main__":
    unittest.main()
