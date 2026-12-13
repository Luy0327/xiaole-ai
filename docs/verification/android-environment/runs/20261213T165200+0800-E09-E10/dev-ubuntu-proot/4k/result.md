# E09、E10 与 B03 构建报告及导出复测

2026-12-13 16:52 起（UTC+8），Codex。分支 `fix/ui-full-audit-20261212`，HEAD `c59e5ee3ab7914514e79e0fa98c845b1791defb4`。在 E00 的 checkout 上使用本地未提交的环境、构建、记忆及 UI 改动。Android 17 / API 37 / arm64-v8a / 4096 字节页，Ubuntu 24.04 PRoot，Temurin 25.0.3，Gradle 9.9.2，AGP 9.5.2，Kotlin 2.4.21。小乐 4.0.0 应用内安装 ID 不适用。本页覆盖开发机样例、Robolectric 和调试包检查。

## A11、A12、A14 与 A16

沿用[上一轮](../../../20261213T162200+0800-B03-B04/dev-ubuntu-proot/4k/result.md)的解包步骤。本轮样例使用 `staged-14936345659023762294`，其中 CLI 与仓库资源的 SHA-256 均为 `71e96cf0ec33932fc127457ca7c64c0df2533e02aae229046f3efd20cc28a737`，Gradle 初始化脚本均为 `31dc9c1c1f124759a426979dd61b5220f32d7a9e6490ce9c49221dbed4a931f6`。

将开发机新建的空目录 `$FIXTURES` 绑定到 guest `/workspace`，按上一轮准备 PATH、JAVA_HOME、GRADLE_USER_HOME 和已缓存的工程依赖。`$STAGED` 指向解包目录，`$ARCHIVES` 存放已校验的归档。从仓库根目录在 guest 执行下列命令。每次使用新的导出目录。

```bash
python3 scripts/verify-android-gradle.py "$STAGED" --offline --native cmake --export-fixture /workspace/export --check-cmake-conflict
python3 scripts/verify-android-gradle.py "$STAGED" --offline --native ndk-build --export-fixture /workspace/ndk --check-x86-plugin "$ARCHIVES/build-tools_r37_linux.zip"
```

脚本退出 0。CMake 3.28.3 样例首次构建用时 1 分 22 秒，执行 38 个任务。报告 `e8a8ed7d915a4cd8ba65736297147618` 的路径为 `/workspace/compose-0qid9wwv/build/outputs/apk/debug/XiaoleSample-debug.apk`。检查通过的项目包括 Manifest、DEX、资源、签名与对齐。`MainActivity` 在 `classes3.dex` 中，`Composer` 在 `classes.dex` 和 `classes3.dex` 中。包内 JNI 导出 `Java_ai_xiaole_sample_MainActivity_answer`，Android ELF note 为 API 26、r31-beta1，两个 LOAD 对齐均为 16384。

| 文件 | 字节 | SHA-256 |
| --- | ---: | --- |
| CMake 样例 APK | 2868141 | `ef0cb73baa2c7bf2367a7a1fc77f47553c0a209fc5b3c01f8e820519073d37f3` |
| `lib/arm64-v8a/libsample.so` | 4384 | `3a7434a92f7bea84dc295d52f47328950de2ca0d79b15b3190ed773c401e1ca7` |
| ndk-build 样例 APK | 2868173 | `516a3b870226c088edacef5083212894b27bcb2cb24aa5bca7acc2c2f3f47b54` |
| ndk-build 的 `lib/arm64-v8a/libsample.so` | 4416 | `d46e5f1becd765c1f36d174335ba58a421c066d366657cadedc437a7e0db6003` |

同一临时工程保留旧 APK 后请求 CMake `99.0.0`，Gradle 报 `CMAKE_VERSION_UNAVAILABLE 99.0.0`，CLI 退出 1。脚本核对新 jobId、`failed`、`exitCode=1`、`artifacts=[]` 和旧文件仍存在。导出测试使用失败前保存的成功报告和原始 APK，路径与报告内容保持一致。

第二条命令退出 0。ndk-build 样例报告 `0259b1cd18c841edbc5b693fa4e583ea` 记录签名、对齐、DEX、Manifest 和资源均通过，JNI 库 API 26、LOAD 对齐为 16384。随后向临时工程加入 Gradle 插件，在 `preBuild` 前执行原版 Google ZIP 中的 `android-37.0/aapt2 version`。脚本先核对 ZIP 固定摘要与工具 ELF 的 `EM_X86_64`，没有替换 SDK 内的 ARM64 工具。`:checkHostTool` 失败，系统报 `Exec failed, error: 2 (No such file or directory)`，CLI 退出 1，新的失败报告中没有旧包。复核该程序的 PT_INTERP 为 `/lib64/ld-linux-x86-64.so.2`，当前 guest 中缺少此解释器。日志指出了失败程序，未自动识别其架构，不能仅凭错误 2 判定架构不匹配。

Robolectric 将样例放入临时私有工作区，从 `xiaole-build.json` 解析相对路径，再经 `WorkspaceFileStore` 导出到 `file://`。外部重新计算导出副本的 SHA-256，与表中 APK 一致。`zipalign -c -P 16 4` 和 `apksigner verify --verbose --print-certs` 退出 0，v2 签名有效，调试证书 SHA-256 为 `6dba3f8dba142d48aa93579b8a61be1e582c1237aff5b1074c39bd67e965cf1c`。重跑可能使用不同证书。系统文档选择器、真实提供方撤权、chroot 和 16 KB 主机均缺测。

## B03 Prefab

首次离线尝试在 `:configureCMakeDebug[arm64-v8a]` 失败，Gradle 缓存中有 `dev.rikka.ndk.thirdparty:cxx:1.2.0`，缺少 `com.google.prefab:cli:2.1.0`。使用相同 SDK 和 Gradle 缓存执行如下命令。

```bash
python3 scripts/verify-android-gradle.py "$STAGED" --native cmake --prefab
python3 scripts/verify-android-gradle.py "$STAGED" --offline --native cmake --prefab --export-fixture /workspace/prefab
```

两次均在新工程中执行 38 项 Gradle 任务，退出 0。联网构建用时 47 秒，缓存后离线重建用时 40 秒。CMake 经 `find_package(cxx REQUIRED CONFIG)` 导入 `cxx::cxx`，Ninja 的 arm64-v8a `LINK_LIBRARIES` 包含 `libcxx.a`。两份 APK 的 DEX、资源、签名和对齐检查通过。此用例检查 Prefab 解析和链接配置，未测设备上调用该库的运行行为。

| 构建 | APK 字节数 | APK SHA-256 | 包内 JNI SHA-256 |
| --- | ---: | --- | --- |
| 联网 | 2868141 | `a4799288c2ab6f246abd9e28e9f1f3761d8f74eb94a4450e807d8a204064b7c1` | `11da593135422b28f067ca1b63b6ecdc59b73d579b53c17decaebcc72d30dd72` |
| 缓存后离线 | 2868141 | `45dddbcd94fcb1cf2fb0640c156331454ccde31aec427f7042f0ccd61afe2c8e` | `711013adcf9311d6294fa9727798a4c1f2a7cc208aae95e52941cb8e89ed384c` |

## A13 与多产物选择

将上一轮校验过的 Apktool 3.0.3 JAR 绑定到 guest 的 `/opt/xiaole/apk-analysis/current/lib/apktool.jar`，运行 `python3 scripts/verify-android-toolchain.py "$STAGED" --native --rebuild`，退出 0。Java → DEX、CMake/C++、ndk-build/C、资源解码、改写后打包和验签均通过。两个库均为 arm64-v8a、API 26，两个 LOAD 段均按 16384 字节对齐。重复签名和重建使用同一临时调试证书，SHA-256 为 `e74f54597e348a4e42172bd0c95def875d541e1bce11b194fc88a483595dff00`。

| 文件 | SHA-256 |
| --- | --- |
| C++ `libsample.so` | `03af15d16d0905458244878f5f1e8ae1f0c4516cf725d678f185f7ab9c16068a` |
| C `libother.so` | `cc241c5a758af3fb345f4c72423ee95c7272888d06e7102037145e9fb601e82d` |
| 原签名包 45602 字节 | `7f0fb84a335be754a632171713b4447dbc4e72f09859b3fc6067705d549da983` |
| 修改后签名包 45602 字节 | `2d56502d47ca8022be1a9b52adb804e232a16231db3f49920a0f387fe347715b` |

附加检查用临时 `gradlew` 脚本复制本次真实 APK，模拟自定义输出位置。重复传入 `--artifact` 指定含中文、空格和单引号的目录下三个文件。新 `debug.apk` 验签为真，`release-unsigned.apk` 为假，未改动的 `old.apk` 未入报告。未签名包触发 apksigner 的 `Missing META-INF/MANIFEST.MF`，符合预期。此项验证 CLI 产物筛选，未覆盖真实拆分 APK 的安装。

## 复现工作区回归

在开发机 checkout 上执行，`$FIXTURES/export` 为上述 guest 生成的样例目录。可选的真实样例测试需要设置两个环境变量。若之前运行过相同测试过滤器且更换了外部样例，请显式重跑测试任务并确认 JUnit 记录。

```bash
python -B -m unittest discover -s scripts/tests -v
XIAOLE_EXPORT_FIXTURE="$FIXTURES/export" XIAOLE_TOOLCHAIN_FIXTURE="$ARCHIVES" \
  bash scripts/proot-gradle.sh --no-daemon -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" -PfullSuite=true \
  :app:testDebugUnitTest --tests 'ai.xiaole.app.agent.terminal.*' --tests 'ai.xiaole.app.agent.model.AgentPromptBuilderTest' \
  --tests 'ai.xiaole.app.ui.state.WorkspaceFileStoreTest' --tests 'ai.xiaole.app.ui.state.ProjectArchiveImporterTest' :app:assembleDebug
```

Python 8 项通过。首次并行运行两个指向同一 checkout 的 Gradle 命令时，`WorkspaceFileStoreTest` 的 4 个协程内部类在加载时缺失，期间另一轮重新编译了同名测试。该次结果作废，后续对这个 checkout 串行运行。原始报告解析测试独立跑 JUnit 时复现两处误判，`0.9` 被截断为成功退出码，字符串 `"true"` 被当作验签通过。原先报告中的文件大小也未用于导出校验。

17:14 串行复测退出 0，用时 3 分 48 秒。汇总 `app/build/test-results/testDebugUnitTest/TEST-*.xml` 得 41 类 268 项，失败、错误、跳过均为 0。真实归档与 APK 样例均已提供。报告解析拒绝小数退出码、非整数大小和字符串验签标记。导出时先检查大小和摘要，大小错误、同长内容变化和越界链接均保留原目标。模拟 `content://` 提供方在写入时撤权，操作失败后只清理本次临时副本，恢复写入后可重试。无授权的 chroot 工作区拒绝访问，未回退到同名私有文件。

小乐 Debug APK 在 17:10 打包，17:14 `:app:assembleDebug` 复用该结果。`app/build/outputs/apk/debug/XiaoleAI-v4.0.0-debug.apk` 为 55705520 字节，SHA-256 `690363c5f8f205eabc859b80c49f02ff24c5d7a9b6e1e321020f5b1dc026179a`。Build-Tools 37.0.0 的 `zipalign -c -P 16 4` 和 `apksigner verify --verbose` 均退出 0，v2 验签通过。包内 `xiaole-android.py` 和 `gradle.init.gradle` 与源码逐字节相同。

## A21 工程导入

`ProjectArchiveImporterTest` 使用 Robolectric `content://` 文档流。首轮两项均在解包时遇到 `NoSuchMethodError`。开发机 `android-all-instrumented` 的 Android 16 和 17 JAR 均含旧版 `ZipFile`，缺少项目所用的 `ZipFile.Builder`。Gradle 测试依赖 `commons-compress-1.28.0.jar` 和小乐 APK 均包含 Builder。该测试类通过自定义 Runner 从项目测试依赖加载 Commons Compress，验证实际解包器。

17:10 定向重跑通过。越界 ZIP 失败后可重试，子目录内的 `gradlew` 恢复执行位，同名导入返回 `PROJECT_EXISTS` 并保留已编辑文件。复制中取消后，本次 staging 被清理，其他任务目录保留，再次导入成功。尚未通过 Android 系统选择器实测提供方行为。

## Lint

首轮 `:app:lintDebug` 退出失败，`app/build/reports/lint-results-debug.xml` 与控制台报告 133 个错误、625 个警告、4 个提示。上一轮 151 个错误中 `environment_completion.xml` 的 18 项已消失。其余为 131 个 `MissingTranslation`（记忆、引导、辅助面板和 UI 资源），`CompanionLifeScreen.kt:250` 的 `NonObservableLocale` 和 `DynamicToast.kt:123` 的 `RepeatOnLifecycleWrongUsage`。本轮未调整 lint 规则或这些模块。
