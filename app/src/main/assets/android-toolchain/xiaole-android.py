#!/usr/bin/python3
"""Run one build with an immutable SDK selection and project-owned Gradle Wrapper."""
import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import uuid
import zipfile

ROOT = Path(__file__).resolve().parent
SDK = ROOT / 'sdk'
TOOLS = SDK / 'build-tools/37.0.0'
AAPT = TOOLS / 'aapt2'
NDK = SDK / 'ndk'


def require(condition, reason):
    if not condition:
        raise SystemExit(reason)


def run(*args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def digest(path):
    sha = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1048576), b''):
            sha.update(block)
    return sha.hexdigest()


def verify(path):
    run(TOOLS / 'zipalign', '-c', '-P', '16', '4', path)
    run(TOOLS / 'apksigner', 'verify', '--verbose', '--print-certs', path)


def publish_exclusive(staged, destination):
    # Android app directories can deny hard links. Linux RENAME_NOREPLACE
    # keeps publication atomic even if another build wins the same name.
    rename = ctypes.CDLL(None, use_errno=True).renameat2
    rename.argtypes = [ctypes.c_int, ctypes.c_char_p, ctypes.c_int, ctypes.c_char_p, ctypes.c_uint]
    at_fdcwd, no_replace = -100, 1
    if rename(at_fdcwd, os.fsencode(staged), at_fdcwd, os.fsencode(destination), no_replace):
        code = ctypes.get_errno()
        raise OSError(code, os.strerror(code), destination)


def sign(args):
    src = args.input.resolve(strict=True)
    dst = args.output.absolute()
    require(src != dst.resolve() and not dst.exists() and not dst.is_symlink(), 'OUTPUT_EXISTS')
    with tempfile.TemporaryDirectory(dir=dst.parent) as work:
        aligned = Path(work) / 'aligned.apk'
        signed = Path(work) / 'signed.apk'
        run(TOOLS / 'zipalign', '-P', '16', '4', src, aligned)
        if args.keystore:
            require(args.alias and args.ks_pass_file, 'KEY_OPTIONS_REQUIRED')
            key = args.keystore.resolve(strict=True)
            alias = args.alias
            password = args.ks_pass_file.resolve(strict=True)
        else:
            require(not (args.alias or args.ks_pass_file or args.key_pass_file), 'KEYSTORE_REQUIRED')
            key = Path.home() / '.xiaole' / 'debug.keystore'
            key.parent.mkdir(mode=0o700, exist_ok=True)
            alias = 'androiddebugkey'
            password = Path(work) / 'debug.pass'
            password.write_text('android\n')
            if not key.exists():
                with tempfile.TemporaryDirectory(dir=key.parent) as slot:
                    new = Path(slot) / 'debug.keystore'
                    run('keytool', '-genkeypair', '-keystore', new, '-alias', alias,
                        '-storepass:file', password, '-keypass:file', password, '-keyalg', 'RSA',
                        '-validity', '10000', '-dname', 'CN=Android Debug,O=Android,C=US')
                    new.chmod(0o600)
                    try:
                        publish_exclusive(new, key)
                    except FileExistsError:
                        # Another first build has already published its complete key.
                        pass
            require(key.is_file() and not key.is_symlink(), 'DEBUG_KEY_INVALID')
        extra = ['--key-pass', 'file:' + str(args.key_pass_file.resolve(strict=True))] if args.key_pass_file else []
        run(TOOLS / 'apksigner', 'sign', '--ks', key, '--ks-key-alias', alias,
            '--ks-pass', 'file:' + str(password), *extra, '--out', signed, aligned)
        verify(signed)
        publish_exclusive(signed, dst)


def inspect_apk(path):
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        require('AndroidManifest.xml' in names and apk.testzip() is None, 'APK_INVALID')
        abis = sorted({n.split('/')[1] for n in names if re.fullmatch(r'lib/[^/]+/[^/]+\.so', n)})
        info = dict(path=str(path), kind='apk', size=path.stat().st_size, sha256=digest(path),
                    targetAbis=abis, manifest=True, dex='classes.dex' in names, resources='resources.arsc' in names)
    for key, tool in [('alignmentVerified', [TOOLS / 'zipalign', '-c', '-P', '16', '4']),
                      ('signatureVerified', [TOOLS / 'apksigner', 'verify'])]:
        info[key] = subprocess.run([*tool, path], stdout=subprocess.DEVNULL).returncode == 0
    return info


def write_report(path, report):
    if path.is_symlink():
        raise SystemExit('REPORT_CONFLICT')
    if path.exists():
        require(path.is_file() and path.stat().st_size <= 1048576, 'REPORT_CONFLICT')
        try:
            previous = json.loads(path.read_bytes())
        except (ValueError, UnicodeError):
            raise SystemExit('REPORT_CONFLICT')
        require(isinstance(previous, dict) and previous.get('outcome') in ('running', 'failed', 'succeeded')
                and isinstance(previous.get('artifacts'), list), 'REPORT_CONFLICT')
    with tempfile.NamedTemporaryFile(dir=path.parent, mode='w', delete=False) as temp:
        json.dump(report, temp, ensure_ascii=False, indent=2)
    try:
        os.replace(temp.name, path)
    finally:
        Path(temp.name).unlink(missing_ok=True)


def build(args):
    report = dict(jobId=uuid.uuid4().hex, outcome='running', artifacts=[])
    if args.report_json:
        require(args.report_json.suffix.lower() == '.json', 'REPORT_CONFLICT')
        write_report(args.report_json, report)
    try:
        return run_build(args, report)
    except (OSError, SystemExit, UnicodeError) as error:
        if args.report_json:
            report.update(outcome='failed', exitCode=1, artifacts=[], reasonCode='BUILD_ERROR')
            write_report(args.report_json, report)
        raise


def run_build(args, report):
    project = args.project.resolve(strict=True)
    wrapper = project / 'gradlew'
    require(wrapper.is_file(), 'WRAPPER_MISSING')
    require(os.access(AAPT, os.X_OK), 'AAPT2_MISSING')
    env = dict(os.environ, ANDROID_HOME=str(SDK), ANDROID_SDK_ROOT=str(SDK))
    if args.jdk:
        home = Path('/usr/lib/jvm') / f'java-{args.jdk}-openjdk-arm64'
        require((home / 'bin/java').exists(), 'JDK_VERSION_UNAVAILABLE')
        env.update(JAVA_HOME=str(home), PATH=str(home / 'bin') + os.pathsep + env['PATH'])
    for script in project.rglob('build.gradle*'):
        if script.name not in ('build.gradle', 'build.gradle.kts') or script.is_symlink():
            continue
        text = script.read_text()
        for version in re.findall(r'''(?m)^[^/\n]*\bndkVersion\s*=?\s*["']([0-9.\-a-z]+)["']''', text):
            require((NDK / version / 'source.properties').is_file(), 'NDK_VERSION_UNAVAILABLE ' + version)
    gradle = args.gradle[1:] if args.gradle[:1] == ['--'] else args.gradle
    require(not any('android.builder.sdkDownload' in a or 'android.aapt2FromMavenOverride' in a for a in gradle), 'CONFLICTING_SDK_OPTIONS')
    def outputs():
        paths = [p.absolute() for p in args.artifact] if args.artifact else project.glob('**/build/outputs/apk/**/*.apk')
        return {p: (p.stat().st_mtime_ns, p.stat().st_ino, p.stat().st_size) for p in paths if p.is_file() and not p.is_symlink()}
    before = outputs() if args.report_json else {}
    code = subprocess.run(['sh', wrapper, '--init-script', ROOT / 'gradle.init.gradle',
                           '-Pandroid.builder.sdkDownload=false', '-Pandroid.aapt2FromMavenOverride=' + str(AAPT),
                           *(gradle or ['assembleDebug'])], cwd=project, env=env).returncode
    if args.report_json:
        report.update(outcome='failed' if code else 'succeeded', exitCode=code)
        if not code:
            for path, stamp in outputs().items():
                if stamp != before.get(path):
                    try:
                        report['artifacts'].append(inspect_apk(path))
                    except (OSError, SystemExit, zipfile.BadZipFile):
                        report.setdefault('unverified', []).append(str(path))
        write_report(args.report_json, report)
    return code


def main():
    parser = argparse.ArgumentParser(prog='xiaole-android')
    commands = parser.add_subparsers(dest='action', required=True)
    doctor = commands.add_parser('doctor')
    doctor.add_argument('--native', action='store_true')
    gradle = commands.add_parser('build')
    gradle.add_argument('--project', type=Path, default=Path.cwd())
    gradle.add_argument('--jdk', type=int)
    gradle.add_argument('--report-json', type=Path)
    gradle.add_argument('--artifact', type=Path, action='append')
    gradle.add_argument('gradle', nargs=argparse.REMAINDER)
    commands.add_parser('verify').add_argument('input', type=Path)
    commands.add_parser('apktool').add_argument('options', nargs=argparse.REMAINDER)
    signing = commands.add_parser('sign')
    signing.add_argument('input', type=Path)
    signing.add_argument('--output', required=True, type=Path)
    signing.add_argument('--alias')
    for key in ('keystore', 'ks-pass-file', 'key-pass-file'):
        signing.add_argument('--' + key, type=Path)
    args = parser.parse_args()
    if args.action == 'build':
        return build(args)
    if args.action == 'doctor':
        print('SDK', SDK, 'page', os.sysconf('SC_PAGE_SIZE'), flush=True)
        require((SDK / 'platforms/android-36/android.jar').is_file(), 'PLATFORM_MISSING')
        run(AAPT, 'version')
        run(TOOLS / 'aidl', '--help', stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        run(TOOLS / 'd8', '--version')
        run(TOOLS / 'apksigner', 'version')
        if args.native:
            compilers = list(NDK.glob('*/toolchains/llvm/prebuilt/linux-arm64/bin/clang'))
            require(len(compilers) == 1, 'NDK_UNAVAILABLE')
            with tempfile.TemporaryDirectory() as directory:
                for lang in ('c', 'c++'):
                    run(compilers[0], '-x', lang, '--target=aarch64-linux-android23', '-fPIC', '-shared',
                        '-o', Path(directory) / 'check.so', '-', input=b'int answer(){return 42;}')
            for tool in ('cmake', 'make', 'ninja'):
                run(tool, '--version')
    elif args.action == 'sign':
        sign(args)
    elif args.action == 'verify':
        verify(args.input.resolve(strict=True))
    elif args.action == 'apktool':
        options = args.options
        if options[:1] in (['b'], ['build']):
            require(os.access(AAPT, os.X_OK), 'AAPT2_MISSING')
            run(AAPT, 'version', stdout=subprocess.DEVNULL)
            options += ['--aapt', str(AAPT)]
        run('java', '-jar', '/opt/xiaole/apk-analysis/current/lib/apktool.jar', *options)


if __name__ == '__main__':
    try:
        sys.exit(main())
    except subprocess.CalledProcessError as error:
        sys.exit(error.returncode)
    except OSError as error:
        sys.exit(f'IO_ERROR {error.errno}: {error.strerror}')
