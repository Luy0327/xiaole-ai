#!/usr/bin/env python3
"""Xiaole's Linux-only Android build entry point. No host App tools are used."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys


class ToolchainError(Exception):
    pass


def require(condition, message):
    if not condition:
        raise ToolchainError(message)


class Toolchain:
    def __init__(self, root):
        self.root = root.resolve()
        try:
            self.manifest = json.loads((self.root / "manifest.json").read_text())
        except (OSError, ValueError) as error:
            raise ToolchainError("ANDROID_BUILD_REQUIRED: install Android build tools in Xiaole.") from error
        self.sdk = self.root / "sdk"
        self.build_tools = self.sdk / "build-tools" / self.manifest["buildToolsVersion"]
        self.java = self.root / self.manifest.get("jdkDirectory", "jdk")

    def has(self, component):
        return component in self.manifest.get("components", [])

    def environment(self):
        env = dict(os.environ)
        env.update(JAVA_HOME=str(self.java), ANDROID_HOME=str(self.sdk), ANDROID_SDK_ROOT=str(self.sdk))
        env["PATH"] = os.pathsep.join([str(self.java / "bin"), str(self.root / "bin"),
                                      str(self.build_tools), env.get("PATH", "/usr/bin:/bin")])
        env.pop("LD_PRELOAD", None)
        return env

    def doctor(self, check=False):
        result = dict(bundleId=self.manifest["bundleId"], sdk=str(self.sdk),
                      pageSize=os.sysconf("SC_PAGE_SIZE"), architecture=os.uname().machine,
                      buildInstalled=self.has("android_build"), nativeInstalled=self.has("android_native"),
                      gradleVerified=bool(self.manifest.get("gradleVerified", False)),
                      ndkVersion=self.manifest.get("ndkVersion"), checks={})
        if check:
            commands = {"java": [str(self.java / "bin/java"), "-version"],
                        "aapt2": [str(self.build_tools / "aapt2"), "version"],
                        "aidl": [str(self.build_tools / "aidl"), "--version"],
                        "zipalign": [str(self.build_tools / "zipalign"), "-h"],
                        "apksigner": [str(self.java / "bin/java"), "-jar",
                                      str(self.build_tools / "lib/apksigner.jar"), "version"]}
            if self.has("android_native"):
                host = self.sdk / "ndk" / self.manifest["ndkDirectory"] / "toolchains/llvm/prebuilt/linux-arm64/bin"
                for tool in ["clang", "ld.lld", "llvm-ar"]:
                    commands[tool] = [str(host / tool), "--version"]
                for tool in ["cmake", "ninja", "make", "python3"]:
                    commands[tool] = [tool, "--version"]
            for name, command in commands.items():
                try:
                    run = subprocess.run(command, env=self.environment(), text=True,
                                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=30)
                    # zipalign prints its usage and exits 2, even for -h.
                    accepted = run.returncode == 0 or (name == "zipalign" and run.returncode in (1, 2)
                                                       and "Zip alignment" in run.stdout)
                    result["checks"][name] = dict(ok=accepted, exitCode=run.returncode,
                                                  output=run.stdout[:1500])
                except (OSError, subprocess.TimeoutExpired) as error:
                    result["checks"][name] = dict(ok=False, output=str(error))
        result["checksPassed"] = bool(result["checks"]) and all(c["ok"] for c in result["checks"].values())
        return result

    def build(self, args):
        require(self.has("android_build"), "ANDROID_BUILD_REQUIRED: install Android build tools.")
        parser = argparse.ArgumentParser(prog="xiaole-android build")
        parser.add_argument("--project", default=".")
        parser.add_argument("gradle_args", nargs=argparse.REMAINDER)
        options = parser.parse_args(args)
        project = Path(options.project).resolve()
        wrapper = project / "gradlew"
        require(wrapper.is_file(), "GRADLE_WRAPPER_REQUIRED: add this project's Gradle Wrapper (gradlew).")
        properties = project / "local.properties"
        if properties.is_file():
            for line in properties.read_text().splitlines():
                if line.strip().startswith("sdk.dir="):
                    value = line.strip()[len("sdk.dir="):].replace("\\:", ":").replace("\\ ", " ")
                    require(Path(value).resolve() == self.sdk,
                            "SDK_PATH_CONFLICT: local.properties selects another SDK; explicitly remove or update sdk.dir.")
        # Literal requests are rejected before Gradle can download another host's tools.
        # Evaluated DSL values are also checked by the Gradle init script.
        for directory, folders, files in os.walk(project):
            folders[:] = [f for f in folders if f not in {".git", ".gradle", ".cxx", "build", "node_modules"}]
            for file in files:
                if file not in {"build.gradle", "build.gradle.kts"}:
                    continue
                text = (Path(directory) / file).read_text()
                for requested in re.findall(r'\bndkVersion\s*(?:=\s*)?["\x27]([^"\x27]+)["\x27]', text):
                    require(self.has("android_native") and requested == self.manifest.get("ndkVersion"),
                            "NDK_VERSION_UNAVAILABLE: requested " + requested + "; install a supported native toolchain.")
        tasks = options.gradle_args
        if tasks[:1] == ["--"]:
            tasks = tasks[1:]
        require(not any(arg.startswith(("-Pandroid.builder.sdkDownload", "-Pandroid.aapt2FromMavenOverride")) for arg in tasks),
                "MANAGED_SDK_OPTION: SDK download and AAPT2 selection are managed by Xiaole.")
        command = ["/bin/sh", str(wrapper), *tasks,
                   "-Pandroid.builder.sdkDownload=false",
                   "-Pandroid.aapt2FromMavenOverride=" + str(self.build_tools / "aapt2"),
                   "--init-script", str(self.root / "bin/gradle.init.gradle")]
        env = self.environment()
        env["XIAOLE_ANDROID_TOOLCHAIN"] = str(self.root)
        os.chdir(project)
        os.execve(command[0], command, env)


def main(args=None):
    arguments = list(sys.argv[1:] if args is None else args)
    try:
        require(bool(arguments), "USAGE: xiaole-android doctor [--check] | build [--project PATH] -- TASK...")
        command = arguments.pop(0)
        require(command in {"doctor", "build"}, "UNKNOWN_COMMAND: " + command)
        toolchain = Toolchain(Path(__file__).resolve().parent.parent)
        if command == "doctor":
            require(not arguments or arguments == ["--check"], "USAGE: doctor [--check]")
            report = toolchain.doctor(check=bool(arguments))
            print(json.dumps(report, ensure_ascii=False, indent=2))
            return 0 if not arguments or report["checksPassed"] else 1
        toolchain.build(arguments)
        return 0
    except (ToolchainError, OSError, ValueError, KeyError) as error:
        print(str(error), file=sys.stderr)
        return 64


if __name__ == "__main__":
    sys.exit(main())
