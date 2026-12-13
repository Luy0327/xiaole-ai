# B01–B04 开发机验证

2026-12-13 16:18–16:34（UTC+8），Codex。分支 `fix/ui-full-audit-20261212`，HEAD `c59e5ee3ab7914514e79e0fa98c845b1791defb4` 加当前未提交的环境、UI、记忆及构建改动。Android 17 / API 37 / arm64-v8a / 4096 字节页，AntiGem Ubuntu 24.04 PRoot，Temurin 25.0.3。小乐 4.0.0 的安装 ID 不适用，本次没有安装或启动小乐。

## 恢复下载与签名故障

NDK 已有 564112073 字节。`curl --range 564112073-` 收到 HTTP 206 和 123363561 字节。另建完整归档后核实大小、官方 SHA-1 和固定 SHA-256。此次验证的是制品完整性，小乐下载器的断点恢复另有单测。

原脚本在 `keytool` 成功后退出 1，报 `IO_ERROR 13`。相同目录的最小实验中 `chmod(0600)` 成功，`os.link` 返回 EACCES。`renameat2(RENAME_NOREPLACE)` 首次成功，遇到同名文件返回 EEXIST，旧文件内容保持不变。密钥和最终 APK 都改用同文件系统独占发布。只使用样例临时 HOME 内生成的调试密钥。

## 复现与结果

1. 将[清单](../../../../../../ANDROID_BUILD_TOOLCHAIN.md)的五份 ZIP 按原文件名放在同一目录，在仓库根目录按下列命令跑解包测试。`XIAOLE_TOOLCHAIN_FIXTURE` 只用于可选的大文件集成检查。JUnit 输出给出 `staged-*` 目录。将 `app/src/main/assets/android-toolchain/` 下两个文件放在该目录的 `sdk` 同级。
2. 在 Ubuntu PRoot 中将 JDK 的 `bin`、NDK 的 `prebuilt/linux-arm64/bin`、`/usr/bin` 和 `/bin` 依次加入 PATH。将校验过的 Apktool 3.0.3 JAR 绑定到 guest 的 `/opt/xiaole/apk-analysis/current/lib/apktool.jar`。SHA-256 为 `dbf930b076c6b9be08d57c449cacefc3bdd6b71ebd59b3066fc0e1f5b14f9423`。

```bash
python -B -m unittest discover -s scripts/tests
XIAOLE_TOOLCHAIN_FIXTURE="$ARCHIVES" bash scripts/proot-gradle.sh --no-daemon -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" -PfullSuite=true :app:testDebugUnitTest --tests 'ai.xiaole.app.agent.terminal.linux.AndroidToolchain*Test' --tests 'ai.xiaole.app.agent.terminal.linux.LinuxApkAnalysisInstallerTest'
python3 scripts/verify-android-toolchain.py "$STAGED" --native --rebuild
```

三条命令均退出 0。Python 6 项、Kotlin 4 类 16 项通过。解包测试用时 26.583 秒。首次验证使用手工 staging，下面只记录第二次使用 Kotlin 解包目录 `staged-12264556547537027133` 的结果。AAPT2 2.20-android-17.0.0_r1、D8 9.2.4-dev、apksigner 0.9、CMake 3.28.3、Ninja 1.11.1、NDK 31.0.16996043-beta1。NDK 自带 Make 4.3.90 显示 x86_64 构建字符串，`file` 检查其实际 ELF 为 ARM64，ndk-build 实编译成功。

| 临时工作目录中的产物 | 实测 | SHA-256 |
| --- | --- | --- |
| `out/libsample.so` | CMake + Ninja，C++ JNI，API 26，两个 LOAD 均 16384 | `aecb58cc65d568283d9b278f3c7e768087759bfb384e9937e74d2da5ad8b5d6f` |
| `libs/arm64-v8a/libother.so` | ndk-build，C JNI，API 26，两个 LOAD 均 16384 | `e5e4e761565b0fed2e521e668e9ac10b6b0ee87e55163365e45734a3df68c261` |
| `one.apk` | 45602 字节，首次签名 | `1d7e225ca1509a103d24f7bffeb47bc7ca1ac4a3eac3a8a40cf3089634ffe6dd` |
| `final.apk` | 45602 字节，资源修改后重建、签名 | `ec58cb05da175cf2e20c4a52d165a54a0c4a5ac4a5ae5e07f0ec888790c31071` |

`zipalign -c -P 16 4`、`apksigner verify --verbose --print-certs` 通过。两次初始签名与重建后的证书 SHA-256 均为 `4ed0612694908670a06b61e9de5965ba424654ae71083b59c572214ebc22e711`。`aapt2 dump resources` 查到 `XiaoleRebuilt`，原值 `XiaoleSample` 消失。初包、重建包均有 Manifest、DEX、资源表和两个逐字节相同的 JNI 库。临时样例和密钥随脚本退出清理，重跑会生成不同证书和摘要。未测试设备加载 JNI 或导出。

## 小乐自身构建

```bash
bash scripts/proot-gradle.sh --no-daemon -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" -PfullSuite=true :app:testDebugUnitTest --tests 'ai.xiaole.app.agent.terminal.*' --tests 'ai.xiaole.app.agent.model.AgentPromptBuilderTest' :app:assembleDebug
```

退出 0，2 分 58 秒。36 类 248 项，0 失败、错误或跳过。该统计包含上面定向测试的用例，未重复计数。大归档仅在前述单独一轮提供。小乐自身用开发 SDK，声明 API 37.2 和 NDK 30，未改成样例版本。`app/build/outputs/apk/debug/XiaoleAI-v4.0.0-debug.apk` 为 55702872 字节，SHA-256 `6ea4b2658bfb32539ccd5058d0d60e13ea85d8e836ed6fa16ab96bebbc4188b0`，对齐检查和 v2 验签通过。包内 CLI 与源文件一致。
