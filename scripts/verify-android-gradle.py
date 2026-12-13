#!/usr/bin/env python3
"""Build an isolated sample with the repository Wrapper and the staged SDK."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('root', type=Path)
    parser.add_argument('--native', choices=['cmake', 'ndk-build'])
    parser.add_argument('--offline', action='store_true')
    parser.add_argument('--export-fixture', type=Path, help='Save the actual report and APK under a new directory in /workspace')
    parser.add_argument('--check-cmake-conflict', action='store_true')
    parser.add_argument('--prefab', action='store_true', help='Resolve and link cxx 1.2.0 from an AAR using CMake')
    parser.add_argument('--check-x86-plugin', type=Path, metavar='BUILD_TOOLS_ZIP',
                        help='Exercise an incompatible plugin using the pinned Google Linux archive')
    args = parser.parse_args()
    if (args.check_cmake_conflict or args.prefab) and args.native != 'cmake':
        parser.error('--check-cmake-conflict and --prefab require --native cmake')
    if args.export_fixture:
        fixture = args.export_fixture.resolve()
        if not fixture.is_relative_to('/workspace') or fixture.exists():
            parser.error('use a new fixture directory under /workspace')
        fixture.mkdir()
    root = args.root.resolve(strict=True)
    repo = Path(__file__).resolve().parents[1]
    with tempfile.TemporaryDirectory(prefix='compose-', dir='/workspace' if args.export_fixture else None) as temp:
        project = Path(temp)
        shutil.copy(repo / 'gradlew', project)
        shutil.copytree(repo / 'gradle/wrapper', project / 'gradle/wrapper')
        (project / 'settings.gradle').write_text('''pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = 'XiaoleSample'
''')
        (project / 'gradle.properties').write_text('android.useAndroidX=true\nkotlin.compiler.execution.strategy=in-process\n')
        native = ''
        if args.native:
            native = '''ndkVersion = "31.0.16996043-beta1"
    defaultConfig.ndk.abiFilters.add("arm64-v8a")
'''
            (project / 'sample.cpp').write_text('''#include <jni.h>
extern "C" JNIEXPORT jint JNICALL Java_ai_xiaole_sample_MainActivity_answer(JNIEnv*, jobject){return 42;}
''')
            if args.native == 'cmake':
                (project / 'CMakeLists.txt').write_text('cmake_minimum_required(VERSION 3.22)\nproject(sample LANGUAGES CXX)\nadd_library(sample SHARED sample.cpp)\n')
                native += "    externalNativeBuild.cmake.path = file('CMakeLists.txt')"
                if args.prefab:
                    native += '\n    buildFeatures.prefab = true'
                    with (project / 'CMakeLists.txt').open('a') as cmake:
                        cmake.write('find_package(cxx REQUIRED CONFIG)\ntarget_link_libraries(sample PRIVATE cxx::cxx)\n')
            else:
                (project / 'Android.mk').write_text('LOCAL_PATH := $(call my-dir)\ninclude $(CLEAR_VARS)\nLOCAL_MODULE := sample\nLOCAL_SRC_FILES := sample.cpp\ninclude $(BUILD_SHARED_LIBRARY)\n')
                native += "    externalNativeBuild.ndkBuild.path = file('Android.mk')"
        (project / 'build.gradle').write_text('''plugins {
    id 'com.android.application' version '9.5.2'
    id 'org.jetbrains.kotlin.plugin.compose' version '2.4.21'
}
android {
    namespace = 'ai.xiaole.sample'
    compileSdk = 36
    buildToolsVersion = '37.0.0'
    defaultConfig { minSdk = 26; targetSdk = 36 }
    buildFeatures { compose = true }
    ''' + native + '''
}
dependencies {
    implementation 'androidx.compose.runtime:runtime:1.13.0-rc01'
    implementation 'org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0'
}
''')
        if args.prefab:
            with (project / 'build.gradle').open('a') as script:
                script.write("dependencies { implementation 'dev.rikka.ndk.thirdparty:cxx:1.2.0' }\n")
        main_dir = project / 'src/main'
        (main_dir / 'kotlin').mkdir(parents=True)
        (main_dir / 'res/values').mkdir(parents=True)
        (main_dir / 'res/values/strings.xml').write_text('<resources><string name="title">Xiaole sample</string></resources>')
        (main_dir / 'AndroidManifest.xml').write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android">
<application android:label="@string/title"><activity android:name=".MainActivity" /></application></manifest>''')
        (main_dir / 'kotlin/MainActivity.kt').write_text('''package ai.xiaole.sample
import androidx.compose.runtime.Composable
class MainActivity : android.app.Activity() {
    external fun answer(): Int
    @Composable fun label(): String = androidx.compose.runtime.remember { "Compose" }
}
''')
        report = project / 'report.json'
        command = [sys.executable, root / 'xiaole-android.py', 'build', '--project', project,
                   '--report-json', report, '--', '--no-daemon', '--max-workers=2',
                   '-Dorg.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8', 'assembleDebug']
        if args.offline:
            command.append('--offline')
        env = dict(os.environ, ANDROID_USER_HOME=str(project / '.android'))
        subprocess.run(command, check=True, cwd=project, env=env)
        if args.prefab:
            ninja, = (project / '.cxx').glob('**/arm64-v8a/build.ninja')
            assert any('LINK_LIBRARIES' in line and 'libcxx.a' in line for line in ninja.read_text().splitlines())
            print('Prefab cxx::cxx arm64-v8a linked via libcxx.a')
        result = json.loads(report.read_text())
        print(result)
        artifact, = result['artifacts']
        assert result['outcome'] == 'succeeded' and result['exitCode'] == 0 and re.fullmatch('[a-f0-9]{32}', result['jobId'])
        assert all(artifact[key] for key in ('manifest', 'dex', 'resources', 'alignmentVerified', 'signatureVerified'))
        path = Path(artifact['path'])
        assert path.resolve().is_relative_to(project) and path.stat().st_size == artifact['size']
        assert hashlib.sha256(path.read_bytes()).hexdigest() == artifact['sha256']
        with zipfile.ZipFile(path) as apk:
            dex = {name: apk.read(name) for name in apk.namelist() if re.fullmatch(r'classes\d*\.dex', name)}
            for descriptor in (b'Lai/xiaole/sample/MainActivity;', b'Landroidx/compose/runtime/Composer;'):
                matches = [name for name, data in dex.items() if descriptor in data]
                assert matches, descriptor
                print(descriptor.decode(), matches)
            if args.native:
                library = apk.read('lib/arm64-v8a/libsample.so')
                assert library[18:20] == b'\xb7\x00' and b'Java_ai_xiaole_sample_MainActivity_answer' in library
                print(args.native, 'libsample.so SHA-256', hashlib.sha256(library).hexdigest())
        if args.export_fixture:
            saved = fixture / path.relative_to('/workspace')
            saved.parent.mkdir(parents=True)
            shutil.copyfile(path, saved)
            shutil.copyfile(report, fixture / 'xiaole-build.json')
        def check_failure(reason):
            previous_id = json.loads(report.read_text())['jobId']
            conflict = subprocess.run([*command, '--stacktrace'], cwd=project, env=env, text=True, errors='replace',
                                      stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            assert conflict.returncode != 0 and reason in conflict.stdout, conflict.stdout
            if reason == 'plugin-aapt2-x86_64':
                assert ':checkHostTool FAILED' in conflict.stdout, conflict.stdout
                for line in conflict.stdout.splitlines():
                    if 'Exec format error' in line or reason in line:
                        print(line[:220])
            failed = json.loads(report.read_text())
            assert failed['jobId'] != previous_id and failed['outcome'] == 'failed'
            assert failed['exitCode'] == conflict.returncode and failed['artifacts'] == [] and path.exists()
            print(reason, 'exit', conflict.returncode, 'old APK excluded')

        script = project / 'build.gradle'
        original = script.read_text()
        if args.check_x86_plugin:
            with args.check_x86_plugin.open('rb') as archive:
                if hashlib.file_digest(archive, 'sha256').hexdigest() != '01af179347cbcd9c208b7f8171f7b21f6dd1d2f85bcd15e88caa51d5d7b86060':
                    raise ValueError('Expected the pinned Google Build-Tools 37.0.0 archive')
                with zipfile.ZipFile(archive) as z:
                    binary = z.read('android-37.0/aapt2')
            assert binary[18:20] == b'\x3e\x00' and os.uname().machine == 'aarch64'
            tool = project / 'plugin-aapt2-x86_64'
            tool.write_bytes(binary)
            tool.chmod(0o700)
            script.write_text(original + '''
class HostToolPlugin implements Plugin<Project> {
    void apply(Project p) {
        def check = p.tasks.register('checkHostTool', Exec) {
            commandLine p.file('plugin-aapt2-x86_64'), 'version'
        }
        p.tasks.named('preBuild').configure { dependsOn check }
    }
}
apply plugin: HostToolPlugin
''')
            check_failure('plugin-aapt2-x86_64')
        if args.check_cmake_conflict:
            script.write_text(original + "\nandroid.externalNativeBuild.cmake.version = '99.0.0'\n")
            check_failure('CMAKE_VERSION_UNAVAILABLE 99.0.0')


if __name__ == '__main__':
    main()
