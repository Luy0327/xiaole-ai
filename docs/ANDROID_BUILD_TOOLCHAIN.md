# Android 本地构建工具链

2026-12-13。当前面向 Debian ARM64，小乐的 PRoot 和 chroot 分别安装。开发机上已验证的组合见[构建与签名](verification/android-environment/runs/20261213T162200+0800-B03-B04/dev-ubuntu-proot/4k/result.md)和[构建报告及导出复测](verification/android-environment/runs/20261213T165200+0800-E09-E10/dev-ubuntu-proot/4k/result.md)。应用内安装、升级和导出以[验收矩阵](verification/android-environment/acceptance-matrix.md)为准。

## 安装和检查

在 Linux 环境页面完成 Debian 基础工具安装，查看 SDK 条款并选择 Android 构建工具。基础包约 322 MB，预留 2 GiB。原生组件包含基础包和 NDK，共约 1.01 GB，预留 5 GiB。两者都另需 Debian 依赖。下载缓存可复用，实际空间还受已保留版本和工程缓存影响。

基础工具包含 Platform 36、Build-Tools 37.0.0、Command-line Tools 24.0、Debian OpenJDK 25 和 Python 3。原生工具增加 CMake、Ninja、Make 和官方 Linux ARM64 NDK `31.0.16996043-beta1`。NDK 是预发布版本，目标 API 最低为 23。因 [NDK #2272](https://github.com/android/ndk/issues/2272)，当前原生安装仅开放给 4096 字节页主机。编译产物 LOAD 对齐为 16384 字节，16 KB 页主机仍缺启动与编译验证。

安装器校验下载后在独立目录解包。通过工具检查后切换 `/opt/xiaole/android/current`，SDK 位于 `current/sdk`。每个版本保留自己的组件标记、后端、清单版本及许可接受时间。升级后旧工具目录保留，Debian 软件包由 APT 管理。`doctor` 表示离线工具检查，完整工程需要单独构建。

```sh
xiaole-android doctor
xiaole-android doctor --native
xiaole-android build --project /workspace/sample --report-json /workspace/xiaole-build.json -- assembleDebug
xiaole-android sign /workspace/unsigned.apk --output /workspace/signed.apk
xiaole-android verify /workspace/signed.apk
```

使用工程自带 Wrapper。长构建通过 `environment=linux` 的 `terminal_job` 执行。不要将 SDK 指向宿主私有目录。回到对应工作区根目录可查看 `xiaole-build.json`。每次构建生成独立的 `jobId`。只有成功且退出码为整数 0 的报告会列出产物。若构建完全命中缓存，报告可能显示 0 个 APK。

默认查找 `**/build/outputs/apk/**/*.apk` 下本次新增或文件状态发生变化的产物。使用自定义输出目录时，在 `--` 前为每个目标传入一次 `--artifact`，例如 `--artifact '/workspace/项目 A/out/debug.apk'`。指定后仅检查列出的路径。并发构建请为各任务指定不同的报告文件名，工作区入口只读取根目录的 `xiaole-build.json`。

点选报告里的 APK，工作区先核对文件大小，再将文件复制到私有缓存并核对 SHA-256，匹配后写入系统文件选择器返回的位置。如果文件变化，请重新构建并刷新报告。验签或对齐检查失败的产物仍可导出，安装前可单独执行 `xiaole-android verify`。工作区仅接收 `/workspace/` 内的相对产物路径，排除 `mounts/`。单份报告上限 1 MiB、256 个产物。

正式签名使用自有 `--keystore`、`--alias` 和 `--ks-pass-file`，独立密钥口令可用 `--key-pass-file`。默认调试密钥保存在当前环境的 `~/.xiaole/debug.keystore`。输出路径必须空闲。回编译自有样例另需安装或修复 APK 分析组件到 revision 2。构建与分析分别检查。

AGP 9.5.2 需要通过 `ndkPath` 定位预发布版，初始化脚本按工程指定版本解析真实目录。CMake 工程没有指定版本时使用 PATH 中的版本。遇到不同的显式版本则报告 `CMAKE_VERSION_UNAVAILABLE`。AGP 的 `stripDebugDebugSymbols` 在 ARM64 上仍查找 `linux-x86_64/bin/llvm-strip`，安装器为这一个文件建立指向同版 `linux-arm64/bin/llvm-strip` 的相对链接。实际使用 ARM64 工具，NDK 版本和工程文件保持原值。

启用 Prefab 的工程需要先缓存对应的 AAR 和 Prefab CLI。测试组合使用 AGP 9.5.2、`com.google.prefab:cli:2.1.0` 和 `dev.rikka.ndk.thirdparty:cxx:1.2.0`。若离线构建在 `_internal_prefab_binary` 配置阶段报 `No cached version`，先联网构建一次，再使用相同的 Gradle 用户目录运行 `--offline`。

如果 Gradle 插件自带的程序明明存在却报 `No such file or directory`，先用 `file <程序路径>` 查看主机架构和解释器路径。开发机 PRoot 上实际调用 x86_64 版 `aapt2` 时出现过此错误。工具链提供 ARM64 版 Build-Tools，插件自行携带的主机程序需要插件作者提供 ARM64 版本。APK 的目标 ABI 与运行插件的主机架构分别检查。

## 下载清单

[AndroidToolchainManifest.kt](../app/src/main/kotlin/ai/xiaole/app/agent/terminal/linux/AndroidToolchainManifest.kt) 为运行时来源。Google 归档来自 `https://dl.google.com/android/repository/`。先核对 Google repository 元数据中的大小及 SHA-1，再计算 SHA-256。安装时使用大小和 SHA-256。

| 文件 | 字节 | SHA-256 |
| --- | ---: | --- |
| `platform-36_r02.zip` | 65878410 | `37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e` |
| `build-tools_r37_linux.zip` | 66135704 | `01af179347cbcd9c208b7f8171f7b21f6dd1d2f85bcd15e88caa51d5d7b86060` |
| `commandlinetools-linux-17093898_latest.zip` | 172115615 | `c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3` |
| `android-sdk-tools-static-aarch64.zip` | 17503522 | `f6a4783f86e4edb164df6e5444681f817039f5a75f626299e55904e82795e234` |
| `android-ndk-r31-beta1-linux-arm64.zip` | 687475634 | `5f11af4de8ab987d2f63ae485c3bc1fc0f90dffcc41716fe0ef70a6f581847f9` |

Google 制品参阅 [SDK 条款](https://developer.android.com/studio/terms) 和 [NDK 下载说明](https://developer.android.com/ndk/downloads)。r31 beta 1 对应 `android-sdk-preview-license`，保留 `NOTICE` 与 `NOTICE.toolchain`。基础包保留官方 Build-Tools 的 metadata、NOTICE、D8、apksigner 和 Java 依赖。六个原生工具使用 [lzhiyong/android-sdk-tools 37.0.0](https://github.com/lzhiyong/android-sdk-tools/releases/tag/37.0.0) 的静态 ARM64 包，AAPT2 自报 Android 17.0.0_r1。上游记录的源码提交为 `03c039199199fd9634a070c584b9f7f1a9556ce2`。发布前仍需复核第三方组件许可和随包声明。安装器不包含 platform-tools，AGP 会给出缺包提示。
