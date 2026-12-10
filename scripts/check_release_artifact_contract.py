#!/usr/bin/env python3
"""Behavior-oriented checks for the APK names exchanged by Gradle and Actions."""

from pathlib import Path
from fnmatch import fnmatchcase
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]


def contents(relative_path):
    return (ROOT / relative_path).read_text()


def _named_block(text, header_pattern, boundary_pattern, description):
    headers = list(re.finditer(header_pattern, text, re.M))
    if len(headers) != 1:
        raise AssertionError(f"Expected exactly one {description}")
    header = headers[0]
    boundary = re.search(boundary_pattern, text[header.end():], re.M)
    end = header.end() + boundary.start() if boundary else len(text)
    return text[header.start():end]


def _job_block(workflow, job_name):
    header_pattern = rf"^  {re.escape(job_name)}:\s*$"
    boundary_pattern = r"^  [A-Za-z_][A-Za-z0-9_-]*:\s*(?:#.*)?$"
    return _named_block(workflow, header_pattern, boundary_pattern, f"{job_name} job")


def _step_block(job, step_name):
    header_pattern = rf"^      - name: {re.escape(step_name)}\s*$"
    boundary_pattern = r"^      - "
    return _named_block(job, header_pattern, boundary_pattern, f'{step_name} step')


def _step_inputs(step, step_name):
    with_headers = list(re.finditer(r"^        with:\s*$", step, re.M))
    if len(with_headers) != 1:
        raise AssertionError(f"Expected exactly one with section in {step_name}")
    input_lines = re.findall(r"^          ([A-Za-z_][A-Za-z0-9_-]*):\s*(.*?)\s*$", step[with_headers[0].end():], re.M)
    inputs = {}
    for name, value in input_lines:
        if name in inputs:
            raise AssertionError(f"Duplicate {name} input in {step_name}")
        inputs[name] = value
    return inputs


def _required_input(inputs, name, step_name):
    if name not in inputs:
        raise AssertionError(f"Missing {name} input in {step_name}")
    return inputs[name]


def _single_capture(pattern, text, description):
    matches = re.findall(pattern, text, re.M)
    if len(matches) != 1:
        raise AssertionError(f"Expected exactly one {description}")
    return matches[0]


def release_artifact_contract(gradle, release, version_name, tag):
    """Extract and resolve the configured release artifact handoff."""
    version_match = re.search(r'versionName\s*=\s*"([^"]+)"', gradle)
    output_match = re.search(
        r'outputFileName\.set\(output\.versionName\.map\s*\{\s*"([^"$]*)\$it([^"$]*)"\s*\}\)',
        gradle,
    )
    if not version_match or not output_match:
        raise AssertionError("Gradle version/output filename contract not found")
    configured_version = version_match.group(1)
    prefix, suffix = output_match.groups()
    expected_filename = f"{prefix}{configured_version}{suffix}"
    expected_tag = f"v{configured_version}"
    if version_name != configured_version or tag != expected_tag:
        raise AssertionError("Release tag/versionName contract mismatch")

    build_job = _job_block(release, "build-apks")
    draft_job = _job_block(release, "draft-release")
    apk_step = _step_block(build_job, "验证并整理 APK")
    upload_step = _step_block(build_job, "上传 Release APK")
    download_step = _step_block(draft_job, "下载 Release APK")
    create_release_step = _step_block(draft_job, "创建 Release 草稿")

    release_glob = _single_capture(
        r"^[ \t]*release_apks=\(([^)\r\n]+)\)[ \t]*$", apk_step, "release APK glob"
    )
    debug_glob = _single_capture(
        r"^[ \t]*debug_apks=\(([^)\r\n]+)\)[ \t]*$", apk_step, "debug APK glob"
    )
    expected_release_glob = f"app/build/outputs/apk/release/{prefix}*.apk"
    expected_debug_glob = f"app/build/outputs/apk/debug/{prefix}*.apk"
    expected_release_path = f"app/build/outputs/apk/release/{expected_filename}"
    if release_glob != expected_release_glob or not fnmatchcase(expected_release_path, release_glob):
        raise AssertionError("release glob does not match Gradle output prefix and tag/version")
    if debug_glob != expected_debug_glob:
        raise AssertionError("debug glob does not match Gradle output prefix")
    if not re.search(
        r'^[ \t]*echo "release_path=\$\{release_apks\[0\]\}" >> "\$GITHUB_OUTPUT"[ \t]*$',
        apk_step,
        re.M,
    ):
        raise AssertionError("release_path must come from release_apks[0]")
    if 'if [[ "$GITHUB_REF_NAME" != "v$version_name" ]]; then' not in apk_step:
        raise AssertionError("workflow tag/version guard does not match v$version_name")

    upload_inputs = _step_inputs(upload_step, "upload")
    upload_path = _required_input(upload_inputs, "path", "upload")
    upload_archive = _required_input(upload_inputs, "archive", "upload")
    if upload_path != "${{ steps.apk.outputs.release_path }}":
        raise AssertionError("upload path must use steps.apk.outputs.release_path")
    if upload_archive != "false":
        raise AssertionError("upload archive: false is required for the APK basename artifact")
    if "name" in upload_inputs:
        raise AssertionError("upload artifact name must remain the uploaded APK basename")

    download_inputs = _step_inputs(download_step, "download")
    download_name = _required_input(download_inputs, "name", "download")
    download_path = _required_input(download_inputs, "path", "download")
    interpolated_tag = "${{ github.ref_name }}"
    resolved_download_name = download_name.replace(interpolated_tag, expected_tag)
    if resolved_download_name != expected_filename:
        raise AssertionError("download name does not match the Gradle-derived release filename")
    expected_download_path = "${{ runner.temp }}/release"
    if download_path != expected_download_path:
        raise AssertionError("download path must be the release directory")

    release_artifact_path = _single_capture(
        r"^[ \t]*APK_PATH:\s*(.*?)\s*$", create_release_step, "release APK consumer path"
    ).replace(interpolated_tag, expected_tag)
    expected_artifact_path = f"${{{{ runner.temp }}}}/release/{expected_filename}"
    if release_artifact_path != expected_artifact_path:
        raise AssertionError("release consumer path does not match the downloaded APK basename")

    return {
        "expected_filename": expected_filename,
        "tag": expected_tag,
        "upload_artifact_name": expected_filename,
        "upload_path": upload_path,
        "archive_false": upload_archive == "false",
        "download_name": resolved_download_name,
        "download_path": download_path,
    }


class ReleaseArtifactContractTest(unittest.TestCase):
    def test_gradle_build_metadata_is_the_property_used_by_ci(self):
        gradle = contents("app/build.gradle.kts")
        self.assertIn('gradleProperty("xiaole.buildMetadata")', gradle)
        for workflow in (".github/workflows/pr-check.yml", ".github/workflows/android-release.yml"):
            self.assertIn("-Pxiaole.buildMetadata=", contents(workflow))

    def test_release_tag_maps_to_uploaded_and_downloaded_apk_filename(self):
        gradle = contents("app/build.gradle.kts")
        release = contents(".github/workflows/android-release.yml")
        docs = contents(".github/RELEASING.md")
        version_name = self.configured_version(gradle)
        result = release_artifact_contract(gradle, release, version_name, f"v{version_name}")
        self.assertEqual(result["expected_filename"], f"XiaoleAI-v{version_name}.apk")
        self.assertEqual(result["upload_path"], "${{ steps.apk.outputs.release_path }}")
        self.assertEqual(result["download_name"], f"XiaoleAI-v{version_name}.apk")
        self.assertEqual(result["download_path"], "${{ runner.temp }}/release")
        self.assertIn("XiaoleAI-vX.Y.Z.apk", docs)

    def test_upload_path_mutation_is_rejected(self):
        gradle, release, version_name = self.inputs()
        mutated = self.replace_once(
            release,
            "path: ${{ steps.apk.outputs.release_path }}",
            "path: ${{ steps.apk.outputs.debug_path }}",
        )
        self.assert_rejected(gradle, mutated, version_name, f"v{version_name}", "upload path")

    def test_release_path_must_come_from_release_apks_first_item(self):
        gradle, release, version_name = self.inputs()
        mutated = self.replace_once(
            release,
            'echo "release_path=${release_apks[0]}" >> "$GITHUB_OUTPUT"',
            'echo "release_path=${debug_apks[0]}" >> "$GITHUB_OUTPUT"',
        )
        self.assert_rejected(gradle, mutated, version_name, f"v{version_name}", r"release_apks\[0\]")

    def test_upload_archive_mutation_is_rejected(self):
        gradle, release, version_name = self.inputs()
        mutated = self.replace_once(
            release,
            "path: ${{ steps.apk.outputs.release_path }}\n          archive: false",
            "path: ${{ steps.apk.outputs.release_path }}\n          archive: true",
        )
        self.assert_rejected(gradle, mutated, version_name, f"v{version_name}", "archive: false")

    def test_download_name_mutation_is_rejected(self):
        gradle, release, version_name = self.inputs()
        mutated = self.replace_once(
            release,
            "name: XiaoleAI-${{ github.ref_name }}.apk",
            "name: Xiaole-${{ github.ref_name }}.apk",
        )
        self.assert_rejected(gradle, mutated, version_name, f"v{version_name}", "download name")

    def test_download_path_mutation_is_rejected(self):
        gradle, release, version_name = self.inputs()
        mutated = self.replace_once(
            release,
            "path: ${{ runner.temp }}/release",
            "path: ${{ runner.temp }}/artifacts",
        )
        self.assert_rejected(gradle, mutated, version_name, f"v{version_name}", "download path")

    def test_gradle_prefix_mutation_fails(self):
        gradle, release, version_name = self.inputs()
        mutated = self.replace_once(gradle, '"XiaoleAI-v$it.apk"', '"Xiaole-v$it.apk"')
        self.assert_rejected(mutated, release, version_name, f"v{version_name}", "release glob")

    def test_matching_tag_and_version_are_accepted(self):
        gradle, release, version_name = self.inputs()
        result = release_artifact_contract(gradle, release, version_name, f"v{version_name}")
        self.assertEqual(result["tag"], f"v{version_name}")

    def test_mismatched_tag_is_rejected(self):
        gradle, release, version_name = self.inputs()
        self.assert_rejected(gradle, release, version_name, f"v{version_name}.1", "tag/versionName")

    def test_mismatched_version_name_is_rejected(self):
        gradle, release, version_name = self.inputs()
        invalid_version = f"{version_name}.1"
        self.assert_rejected(gradle, release, invalid_version, f"v{invalid_version}", "tag/versionName")

    def test_workflow_tag_guard_mutation_is_rejected(self):
        gradle, release, version_name = self.inputs()
        mutated = self.replace_once(
            release,
            '"$GITHUB_REF_NAME" != "v$version_name"',
            '"$GITHUB_REF_NAME" == "v$version_name"',
        )
        self.assert_rejected(gradle, mutated, version_name, f"v{version_name}", "workflow tag/version guard")

    def inputs(self):
        gradle = contents("app/build.gradle.kts")
        release = contents(".github/workflows/android-release.yml")
        return gradle, release, self.configured_version(gradle)

    def configured_version(self, gradle):
        match = re.search(r'versionName\s*=\s*"([^"]+)"', gradle)
        self.assertIsNotNone(match)
        return match.group(1)

    def replace_once(self, text, old, new):
        self.assertEqual(text.count(old), 1, f"Expected one mutation target: {old}")
        return text.replace(old, new, 1)

    def assert_rejected(self, gradle, release, version_name, tag, message):
        with self.assertRaisesRegex(AssertionError, message):
            release_artifact_contract(gradle, release, version_name, tag)


if __name__ == "__main__":
    unittest.main(verbosity=2)
