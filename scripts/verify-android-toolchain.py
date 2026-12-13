#!/usr/bin/env python3
"""Exercise a staged SDK without accessing the developer's installed SDK."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import sys
import tempfile
import zipfile


def check_output_selection(project, cli, run):
    # Reproduce a custom output layout. Both inputs are real APKs from this run.
    report = project / 'xiaole-build.json'
    directory = project / "产物 'A B'"
    directory.mkdir()
    signed = directory / 'debug.apk'
    unsigned = directory / 'release-unsigned.apk'
    old = directory / 'old.apk'
    old.write_bytes((project / 'one.apk').read_bytes())
    (project / 'gradlew').write_text(f'''set -eu
OUTPUT={shlex.quote(str(directory))}
cp one.apk "$OUTPUT/debug.apk"
cp unsigned.apk "$OUTPUT/release-unsigned.apk"
''')
    arguments = [sys.executable, cli, 'build', '--project', project, '--report-json', report]
    for path in (signed, unsigned, old):
        arguments.extend(['--artifact', path])
    run(*arguments)
    result = json.loads(report.read_text())
    assert result['outcome'] == 'succeeded' and result['exitCode'] == 0
    entries = {item['path']: item for item in result['artifacts']}
    assert set(entries) == {str(signed), str(unsigned)} and len(result['artifacts']) == 2
    for path in (signed, unsigned):
        item = entries[str(path)]
        assert item['signatureVerified'] == (path == signed)
        assert item['size'] == path.stat().st_size and item['sha256'] == hashlib.sha256(path.read_bytes()).hexdigest()
        print(path.name, 'signatureVerified', item['signatureVerified'], 'SHA-256', item['sha256'])


def build_jni(project, sdk, run):
    ndk = sdk / 'ndk/31.0.16996043-beta1'
    llvm = ndk / 'toolchains/llvm/prebuilt/linux-arm64/bin'
    jni = project / 'jni'
    jni.mkdir()
    (jni / 'sample.cpp').write_text('''#include <jni.h>
extern "C" JNIEXPORT jint JNICALL Java_ai_xiaole_sample_Sample_answer(JNIEnv*, jclass){return 42;}
''')
    (jni / 'other.c').write_text('''#include <jni.h>
JNIEXPORT jint JNICALL Java_ai_xiaole_sample_Sample_other(JNIEnv* env, jclass cls){return 12;}
''')
    (jni / 'CMakeLists.txt').write_text('''cmake_minimum_required(VERSION 3.22)
project(sample LANGUAGES CXX)
add_library(sample SHARED sample.cpp)
''')
    run('cmake', '-S', 'jni', '-B', 'out', '-G', 'Ninja', '-DANDROID_ABI=arm64-v8a',
        '-DANDROID_PLATFORM=android-26', f'-DCMAKE_TOOLCHAIN_FILE={ndk}/build/cmake/android.toolchain.cmake')
    run('cmake', '--build', 'out')
    (jni / 'Android.mk').write_text('''LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := other
LOCAL_SRC_FILES := other.c
include $(BUILD_SHARED_LIBRARY)
''')
    run(ndk / 'ndk-build', 'APP_ABI=arm64-v8a', 'APP_PLATFORM=android-26')
    libraries = {}
    for relative, symbol in [('out/libsample.so', 'answer'), ('libs/arm64-v8a/libother.so', 'other')]:
        path = project / relative
        elf = path.read_bytes()
        assert elf[:6] == b'\x7fELF\x02\x01' and elf[16:20] == b'\x03\x00\xb7\x00'
        metadata = run(llvm / 'llvm-readelf', '-lW', '-n', '--dyn-syms', path)
        assert 'Java_ai_xiaole_sample_Sample_' + symbol in metadata
        assert re.search(r'NT_ANDROID_TYPE_IDENT\s+description data: 1a 00 00 00', metadata)
        loads = [int(line.split()[-1], 16) for line in metadata.splitlines() if line.strip().startswith('LOAD ')]
        assert loads and min(loads) >= 16384
        print(path.name, 'arm64-v8a API 26 LOAD', loads, 'SHA-256', hashlib.sha256(elf).hexdigest())
        libraries['lib/arm64-v8a/' + path.name] = elf
    return libraries


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('root', type=Path)
    parser.add_argument('--native', action='store_true')
    parser.add_argument('--rebuild', action='store_true')
    args = parser.parse_args()
    root = args.root.resolve(strict=True)
    cli = root / 'xiaole-android.py'
    sdk = root / 'sdk'
    tools = sdk / 'build-tools/37.0.0'
    with tempfile.TemporaryDirectory() as work:
        env = dict(os.environ, HOME=work, ANDROID_HOME=str(sdk), ANDROID_SDK_ROOT=str(sdk))

        def run(*argv):
            result = subprocess.run(argv, cwd=work, check=True, env=env, stdout=subprocess.PIPE, text=True)
            return result.stdout

        print(run(sys.executable, cli, 'doctor', *(['--native'] if args.native else [])))
        project = Path(work)
        (project / 'AndroidManifest.xml').write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="ai.xiaole.sample">
            <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36" />
            <application android:label="@string/app_name" /></manifest>''')
        (project / 'res/values').mkdir(parents=True)
        (project / 'res/values/strings.xml').write_text('<resources><string name="app_name">XiaoleSample</string></resources>')
        (project / 'Sample.java').write_text('''package ai.xiaole.sample;
public class Sample {
    public static native int answer();
    public static native int other();
}''')
        run('javac', '--release', '17', 'Sample.java')
        run(tools / 'd8', '--min-api', '26', '--output', '.', 'Sample.class')
        run(tools / 'aapt2', 'compile', '--dir', 'res', '-o', 'res.zip')
        run(tools / 'aapt2', 'link', '-I', sdk / 'platforms/android-36/android.jar', '--manifest',
            'AndroidManifest.xml', '-o', 'unsigned.apk', 'res.zip')
        libraries = build_jni(project, sdk, run) if args.native else {}
        with zipfile.ZipFile(project / 'unsigned.apk', 'a') as apk:
            apk.write(project / 'classes.dex', 'classes.dex')
            for name, elf in libraries.items():
                apk.writestr(name, elf)
        certs = []
        for output in ('one.apk', 'two.apk'):
            result = run(sys.executable, cli, 'sign', 'unsigned.apk', '--output', output)
            certs.append(next(line for line in result.splitlines() if 'certificate SHA-256 digest:' in line))
        assert certs[0] == certs[1]
        print('Two signatures with same certificate', certs[0])
        outputs = ['one.apk']
        if args.rebuild:
            run(sys.executable, cli, 'apktool', 'd', 'one.apk', '-o', 'decoded', '-p', 'framework')
            strings = project / 'decoded/res/values/strings.xml'
            assert 'XiaoleSample' in strings.read_text()
            strings.write_text(strings.read_text().replace('XiaoleSample', 'XiaoleRebuilt'))
            run(sys.executable, cli, 'apktool', 'b', 'decoded', '-p', 'framework', '-o', 'rebuilt.apk')
            run(sys.executable, cli, 'sign', 'rebuilt.apk', '--output', 'final.apk')
            resources = run(tools / 'aapt2', 'dump', 'resources', 'final.apk')
            assert 'XiaoleRebuilt' in resources and 'XiaoleSample' not in resources
            outputs.append('final.apk')
        for output in outputs:
            path = project / output
            verification = run(sys.executable, cli, 'verify', path)
            assert certs[0] in verification
            with zipfile.ZipFile(path) as apk:
                assert {'AndroidManifest.xml', 'classes.dex', 'resources.arsc'} <= set(apk.namelist())
                for name, elf in libraries.items():
                    assert apk.read(name) == elf
            print(output, path.stat().st_size, 'SHA-256', hashlib.sha256(path.read_bytes()).hexdigest())
        check_output_selection(project, cli, run)


if __name__ == '__main__':
    main()
