import json
import runpy
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


class AndroidCommandTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "工作区 '$(test)"
        self.root.mkdir()
        self.cli = self.root / 'xiaole-android.py'
        shutil.copy(Path(__file__).resolve().parents[2] / 'app/src/main/assets/android-toolchain/xiaole-android.py', self.cli)
        self.tools = self.root / 'sdk/build-tools/37.0.0'
        self.tools.mkdir(parents=True)
        (self.tools / 'aapt2').touch(mode=0o755)

    def command(self, *args):
        return subprocess.run([sys.executable, self.cli, *args], cwd=self.root, text=True, capture_output=True)

    def test_missing_wrapper(self):
        self.assertIn('WRAPPER_MISSING', self.command('build').stderr)

    def test_preserves_arguments_and_skips_old_artifacts(self):
        (self.root / 'gradlew').write_text('printf "%s\\n" "$@" > arguments\nexit 0\n')
        outputs = self.root / 'app/build/outputs/apk/debug'
        outputs.mkdir(parents=True)
        (outputs / 'old.apk').touch()
        arg = '-Pfoo=中文 $x; echo wrong'
        result = self.command('build', '--report-json', 'result.json', '--', 'assembleDebug', arg)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(arg, (self.root / 'arguments').read_text().splitlines())
        self.assertEqual([], json.loads((self.root / 'result.json').read_text())['artifacts'])
        self.assertNotIn('unverified', json.loads((self.root / 'result.json').read_text()))
        self.assertFalse((self.root / 'local.properties').exists())

    def test_exit_status_and_failure_report(self):
        (self.root / 'gradlew').write_text('exit 17\n')
        result = self.command('build', '--report-json', 'result.json')
        self.assertEqual(17, result.returncode)
        self.assertEqual('failed', json.loads((self.root / 'result.json').read_text())['outcome'])

    def test_uninstalled_ndk_fails_before_build(self):
        (self.root / 'gradlew').write_text('touch should-not-run\n')
        (self.root / 'build.gradle.kts').write_text('android { ndkVersion = "30.0.16248370" }')
        self.assertIn('NDK_VERSION_UNAVAILABLE', self.command('build').stderr)
        self.assertFalse((self.root / 'should-not-run').exists())

    def test_sign_cannot_overwrite_input(self):
        (self.root / 'input.apk').write_bytes(b'original')
        self.assertNotEqual(0, self.command('sign', 'input.apk', '--output', 'input.apk').returncode)
        self.assertEqual(b'original', (self.root / 'input.apk').read_bytes())

    def test_failure_before_gradle_invalidates_old_report(self):
        report = self.root / 'report.json'
        report.write_text('{"outcome":"succeeded","artifacts":["old.apk"]}')
        result = self.command('build', '--report-json', report)
        self.assertNotEqual(0, result.returncode)
        self.assertEqual('failed', json.loads(report.read_text())['outcome'])
        self.assertEqual([], json.loads(report.read_text())['artifacts'])

    def test_report_cannot_replace_project_or_apk(self):
        wrapper = self.root / 'gradlew'
        wrapper.write_text('exit 0\n')
        for name in ('gradlew', 'release.apk', 'build.gradle.kts', 'unrelated.json'):
            path = self.root / name
            if path != wrapper:
                path.write_bytes(b'original')
            before = path.read_bytes()
            self.assertNotEqual(0, self.command('build', '--report-json', path).returncode)
            self.assertEqual(before, path.read_bytes())

    def test_publish_moves_private_file_and_rejects_racing_destination(self):
        publish = runpy.run_path(str(self.cli)).get('publish_exclusive')
        self.assertIsNotNone(publish)
        staged = self.root / 'staged'
        final = self.root / 'final'
        staged.write_bytes(b'first')
        staged.chmod(0o600)
        publish(staged, final)
        self.assertFalse(staged.exists())
        self.assertEqual(0o600, final.stat().st_mode & 0o777)
        staged.write_bytes(b'competing')
        with self.assertRaises(FileExistsError):
            publish(staged, final)
        self.assertEqual(b'first', final.read_bytes())
        self.assertEqual(b'competing', staged.read_bytes())
        link = self.root / 'dangling'
        link.symlink_to('absent')
        with self.assertRaises(FileExistsError):
            publish(staged, link)
        self.assertTrue(link.is_symlink())
