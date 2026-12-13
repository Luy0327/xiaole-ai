# ARM64 构建制品可行性记录

日期：2026-12-12。本记录属于 B01 的阶段证据，不是小乐用户环境验收。

## AOSP Build-Tools 候选

- 来源：`https://github.com/lzhiyong/android-sdk-tools/releases/tag/37.0.0`
- 源码提交：`03c039199199fd9634a070c584b9f7f1a9556ce2`；发布说明为 Android 17 AOSP 源码、musl + mimalloc。
- 制品：`android-sdk-tools-static-aarch64.zip`，17,503,522 字节。
- 下载入口：`https://github.com/lzhiyong/android-sdk-tools/releases/download/37.0.0/android-sdk-tools-static-aarch64.zip`
- SHA-256：`f6a4783f86e4edb164df6e5444681f817039f5a75f626299e55904e82795e234`，本次计算结果与 GitHub 公布值一致。
- 检查：aapt2、aidl、zipalign 为静态 ARM64 ELF。
- 本机 4 KB 页/App UID 开发宿主 smoke：aapt2 version 和资源编译、AIDL→Java、zipalign 创建/校验均退出 0。

aidl 的 `--version` 是要求参数的选项，zipalign 的 `-h` 不受支持；这些命令只能产生 usage，不能作为版本成功检查。本次另以实际生成 Java 和 ZIP 对齐通过功能 smoke。

尚未验证：干净小乐 App UID 下的 PRoot/chroot、SDK 集成与 AGP 调用、Compose/JNI 样例及 16 KB 主机页。制品尚未接入生产安装器。

## NDK

候选为官方 `31.0.16996043-beta1` Linux ARM64。

- URL：`https://dl.google.com/android/repository/android-ndk-r31-beta1-linux-arm64.zip`
- 大小：687,475,634 字节，与官方下载记录一致。
- 官方 SHA-1：`be1d2d5505fcee614bb81e43b77abf06b8751be3`，本次核对一致。
- 本次计算 SHA-256：`5f11af4de8ab987d2f63ae485c3bc1fc0f90dffcc41716fe0ef70a6f581847f9`。
- 以路径/链接校验解包，使用开发机 glibc Ubuntu PRoot、清空继承环境后执行 `clang++ --version` 和 `--target=aarch64-linux-android23 -shared -fPIC smoke.cpp`，均退出 0。
- `file` 检查本次生成 `libsmoke.so` 为 ARM64 Android 23 ELF，NDK r31-beta1；不是复制的预置 `.so`。

原官方包 16 KB 页 jemalloc 问题仍需独立验证及修复策略。首轮未执行 CMake、ndk-build、AGP 集成及小乐真实 App UID 验收；后续补充范围见下文。

### 2026-12-13 补充：CMake 实际编译

- 在开发 Ubuntu glibc PRoot 中以 `env -i PATH=/usr/bin:/bin` 运行 CMake 3.28.3、Ninja 1.11.1；使用同一官方 r31-beta1 的 `build/cmake/android.toolchain.cmake`，指定 `ANDROID_ABI=arm64-v8a`、`ANDROID_PLATFORM=android-23`。配置与实际编译/链接均退出 0。
- 本次源码生成 `libxiaole_cmake_smoke.so`，`file` 显示 ARM64 Android 23、NDK r31-beta1；SHA-256 为 `28bec41d071bc1fd3542a1dd7ec94b5772134dea7bcc3d5fb53c309e622f13f6`。两个 LOAD 段均为 `0x4000` 对齐。
- 命令与完整输出：`.superpowers/sdd/2026-12-12-android-environment-completion/run-cmake-smoke.py`、同目录 `cmake-smoke.log`。开发依赖来自开发 rootfs，本记录不将其作为用户组件分发清单。
- 同时复核既有 `ndk-smoke/libsmoke.so` 与 `ndk-smoke/libs/arm64-v8a/libsmoke.so` 均为 ARM64 Android 23、LOAD `0x4000` 对齐；仅复核文件不冒充本轮重新执行 ndk-build。
- AGP 集成、APK 中包含本次生成 JNI 库、小乐实际 App UID、chroot 和 16 KB 页主机仍未验收。目标 `.so` 的 16 KB 对齐不能证明编译器可在 16 KB 页主机启动。

### 2026-12-13 补充：最小 APK 打包、对齐及验签

- 使用已校验的 ARM64 AAPT2/zipalign、官方 Build-Tools 37 的 D8/apksigner、下载的 ARM64 JDK 25 和 Platform 37.2，在开发 glibc PRoot 中完成资源编译/链接、最小 Activity 的 Java→DEX、打入本轮 CMake 库、对齐、签名和验签。没有使用开发机 SDK 的软链工具，也没有执行安装。
- 最终 `apk-smoke/signed.apk` 包名 `ai.xiaole.smoke`，minSdk 23，targetSdk 37；Manifest、DEX、resources.arsc 均存在。ZIP 内 `lib/arm64-v8a/libxiaole_cmake_smoke.so` 与本轮 CMake 产物逐字节相同。
- `zipalign -c -P 16 4` 退出 0；`apksigner verify --verbose` 退出 0，v1/v2/v3 为 true。APK SHA-256：`7f48223870c58b5fc7b37afb079b6045e8a15eb0efecc471979a3a63d9d9f054`。
- 可复现脚本及日志位于本计划私有验证目录：`run-apk-smoke.py`、`apk-smoke.log`、`apk-smoke/report.json`。仅使用新生成的 smoke 密钥，未访问项目/用户的正式密钥。
- 限制：这是手工最小 APK 打包，不是 AGP、Kotlin/Compose、Apktool 回编译或实际 JNI 调用验收；样例未安装。javac 对 source/target 8 和 Java 25 native access 提示警告，命令成功，未将警告当成产品已兼容的证据。

## 官方 SDK 部分制品

从官方 `repository2-3.xml` 获取元数据，并核对下载文件大小和 SHA-1 后计算 SHA-256：

| 制品 | 大小 | SHA-256 |
| --- | --- | --- |
| `build-tools_r37_linux.zip` | 66,135,704 | `01af179347cbcd9c208b7f8171f7b21f6dd1d2f85bcd15e88caa51d5d7b86060` |
| `commandlinetools-linux-17093898_latest.zip`（24.0） | 172,115,615 | `c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3` |

官方 Build-Tools ZIP 的主机原生工具仍需替换为明确验证的 ARM64 制品，不能整包标为可运行 ARM64。SDK Platform 当前官方命名包含 `android-37.0/37.1/37.2`，安装清单必须取实际元数据，不能假定存在 `platforms;android-37`。
