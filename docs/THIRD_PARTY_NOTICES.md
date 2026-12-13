# 第三方声明

## 陪伴与记忆移植

Xiaole 的长期记忆与陪伴能力参考并移植自 [astrbot_plugin_private_companion](https://github.com/menglimi/astrbot_plugin_private_companion) 7.5.3（引用版本提交 `b98df81f0890bf5fc0aae08537ce586b4229b59b`）。上游采用 **GNU Affero General Public License v3.0（AGPL-3.0）**，版权归 menglimi 及贡献者所有。

Xiaole 对其记忆领域模型、来源/证据/revision 结构、召回与反思流程进行 Kotlin/Room 移植，并按 AGPL-3.0 分发组合作品。上游源代码与许可证全文见上述仓库；本地 AGPL 全文随 APK 保存在 [`assets/licenses/AGPL-3.0.txt`](../app/src/main/assets/licenses/AGPL-3.0.txt)，Xiaole 的修改源码随仓库及发行页提供。

## 长期记忆扩展

Xiaole 的长期记忆增强参考并移植自 [astrbot_plugin_memory_companion](https://github.com/menglimi/astrbot_plugin_memory_companion) 2.6.15（引用版本提交 `65b63ef9c67972ce101aef362a4d5509476a7114`）。该仓库采用 **MIT License**，版权归 Copyright (c) 2026 menglimi。MIT 代码与 AGPL-3.0 组合作品兼容；Xiaole 保留其版权与许可声明。

Xiaole 会将其断言层、人物卡/分量、阶段总结、检索路由、拟人化注入和记忆面板等核心能力适配到本机会话与角色模型，不引入 AstrBot、QQ 或 Web 管理界面。

## 其余 Companion 扩展参考

以下能力仅依据上游功能说明与公开接口进行 Xiaole 原生实现；未复制其代码、页面或实现细节，也未引入 AstrBot、Python、平台账号或设备网关运行时。项目元数据没有足够的许可声明时，不推定其许可；发行前仍应由维护者核对每个上游仓库的正式许可与归属。

| 上游参考 | 本机适配范围 | 实现边界 | 许可核验 |
| --- | --- | --- | --- |
| [astrbot_plugin_screen_companion](https://github.com/menglimi/astrbot_plugin_screen_companion)（3.3.1，参考快照 `dda3c07c66d63b5879855dbc3f15f264a5fb0682`） | 复用 Xiaole 已有屏幕观察工具；新增按次运行隔离、30 秒失效的屏幕协作元数据投影。 | 不自动巡视、不读窗口标题/界面文本、不返回应用包名/图片/路径；GUI 动作或释放后立即失效。 | 仓库 README 声明 AGPL-3.0-or-later；未复制上游源码，仍请发布前核对仓库随附 NOTICE/许可文本。 |
| [astrbot_plugin_together_companion](https://github.com/menglimi/astrbot_plugin_together_companion)（0.8.4，参考快照 `79dea555f5da9456027c95ee9f52b25a1d90e9a5`） | 本地共同活动记录、状态、进度及结束时成长条目。 | `voice/watch/work` 仅为记录标签；不会拨号、采集音视频、播放媒体或代替真实协作。 | 本地参考副本未找到许可证文件或 `metadata.yaml` 许可证字段；仅参考描述、未复制实现。 |
| [astrbot_plugin_content_companion](https://github.com/menglimi/astrbot_plugin_content_companion)（0.2.2，参考快照 `78d8889ccc984834069244f37cab9766e0b58950`） | 角色隔离的本地创作书柜：项目设定、版本检查、片段保存与幂等重试。 | 内容由当前已配置对话模型按用户任务生成/审校，插件工具只负责本地保存；不做 QQ 空间或外发。 | 本地参考副本未发现许可证文件或元数据许可声明；仅参考功能描述，未复制源码。 |
| [astrbot_plugin_reality_companion](https://github.com/menglimi/astrbot_plugin_reality_companion)（0.4.0，参考快照 `7bf630a5f685143739dece9ea618d6f03f392d76`） | 用户明确请求时，使用已有权限源返回类别化、脱敏的前台设备摘要。 | 每类读取前核验权限；不给坐标、通知正文、日历标题、应用包名；无已确认摘要的类别返回未验证状态，不启动后台采集。 | 本地参考副本未发现许可证文件或元数据许可声明；仅参考接口/行为说明，未复制实现。 |
| [astrbot_plugin_image_companion](https://github.com/menglimi/astrbot_plugin_image_companion)（0.4.5，参考快照 `58ed7442c9720595144fd207ddf380ac604216df`） | 复用 Xiaole 已有生图/改图后端，角色会话可显式请求自拍或角色肖像。 | 需明确指定本会话已授权参考图；不自动选头像、不接受任意文件、缺少支持时明确失败。 | 本地参考副本未发现许可证文件或元数据许可声明；仅参考功能描述，未复制上游代码。 |

以上其余扩展尚无完整一对一领域移植或源码级同等功能声明；本表仅记录当前本机实现的窄化范围，具体代码和数据边界以仓库源码为准。新加的本机实现按 Xiaole 现有项目许可证分发；上游项目不因此获得或授予未声明的许可证。修订参考源码前，必须先确认对应仓库的授权与适用条款。

## 终端原生组件

Xiaole 的免 Root Linux 后端以独立进程运行 [PRoot](https://github.com/termux/proot)，并静态链接 [talloc](https://talloc.samba.org/) 与 [libandroid-shmem](https://github.com/termux/libandroid-shmem)。PRoot 源码采用 GPL-2.0-or-later；talloc 采用 LGPL-3.0-or-later；libandroid-shmem 采用 BSD-3-Clause。附带的组合 PRoot 可执行程序按 GPL-3.0-or-later 分发，各组件版权与许可证保留。

APK 的 `assets/native-sources` 附带校验过的原始源码，以及从实际构建入口自动生成的脚本、PTY 源码和补丁包；`assets/licenses` 附带许可证全文。构建脚本与说明位于 [终端原生组件](TERMINAL_NATIVE.md)。这些独立第三方程序继续适用各自许可证。

## models.dev 模型目录

Xiaole 的离线模型目录快照来自 [models.dev](https://models.dev/api.json)，由 `scripts/update-models-dev-catalog.py` 获取原始 JSON 并压缩后随 APK 分发。models.dev 的目录数据和源码采用 [MIT License](https://github.com/anomalyco/models.dev/blob/dev/LICENSE)，版权归 © 2025 models.dev。版权与许可全文随 APK 保存在 [`assets/licenses/models-dev-MIT.txt`](../app/src/main/assets/licenses/models-dev-MIT.txt)。

## 网页正文解析

Xiaole 使用 [jsoup](https://jsoup.org/) 在本机解析已经下载的 HTML。jsoup 采用 MIT License，版权归 Jonathan Hedley；许可全文随 APK 保存在 [`assets/licenses/jsoup-MIT.txt`](../app/src/main/assets/licenses/jsoup-MIT.txt)。依赖版本以 `gradle/libs.versions.toml` 为准。

Android 标准库兼容使用 [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs) 的 NIO 规格，按 GNU GPL v2 with Classpath Exception 分发，许可全文保存在 [`assets/licenses/desugar-jdk-libs-LICENSE.txt`](../app/src/main/assets/licenses/desugar-jdk-libs-LICENSE.txt)。这些组件保留各自许可证权利。

## 账号身份验证

Xiaole 使用 [Nimbus JOSE + JWT](https://connect2id.com/products/nimbus-jose-jwt) 校验 OAuth 登录的签名和身份声明。该库由 Connect2id Ltd. 维护，采用 Apache License 2.0；许可全文随 APK 保存在 [`assets/licenses/nimbus-jose-jwt-Apache-2.0.txt`](../app/src/main/assets/licenses/nimbus-jose-jwt-Apache-2.0.txt)。依赖版本以 `gradle/libs.versions.toml` 为准。

## Miuix

Xiaole 的应用界面使用 [Miuix](https://github.com/compose-miuix-ui/miuix)（采用 [Apache License 2.0](https://github.com/compose-miuix-ui/miuix/blob/main/LICENSE)）。依赖版本以 `gradle/libs.versions.toml` 为准。

## DexKit

Xiaole 使用 [DexKit](https://github.com/LuckyPray/DexKit) 解析系统应用的 DEX 特征，定位经过混淆的 Hook 目标。依赖版本以 `gradle/libs.versions.toml` 为准，官方发布记录见 [Releases](https://github.com/LuckyPray/DexKit/releases)。

DexKit 的 JVM 接口等非 `Core/` 代码采用 [Apache License 2.0](https://github.com/LuckyPray/DexKit/blob/2.2.0/LICENSE)，`Core/` 原生解析代码采用 [GNU LGPL v3](https://github.com/LuckyPray/DexKit/blob/2.2.0/Core/LICENSE)。Xiaole 通过官方 AAR 使用其独立原生动态库；上游源码、构建配置与版权声明可在 [官方源码](https://github.com/LuckyPray/DexKit/tree/2.2.0) 获取。这些第三方组件继续适用各自许可证。

## JetBrains Mono

终端界面使用 [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) 2.304 的无连字版本（Regular、Bold），以字体资源随 APK 分发。该字体采用 SIL Open Font License 1.1，版权归 The JetBrains Mono Project Authors；许可全文随 APK 保存在 [`assets/licenses/jetbrains-mono-OFL.txt`](../app/src/main/assets/licenses/jetbrains-mono-OFL.txt)。

## Material Icons

Xiaole 的功能图标使用 AndroidX Compose Material Icons 的 Rounded 系列，通过 `material-icons-extended` 依赖提供。图标及其 AndroidX 实现采用 [Apache License 2.0](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt)，来源见 [Material Design Icons](https://github.com/google/material-design-icons)。

## 应用图标

Xiaole 的应用图标取材自 Google [AI Edge Gallery](https://github.com/google-ai-edge/gallery) 的应用图标，转换为 VectorDrawable 并保留安全留白，通知图标为其单色变体。AI Edge Gallery 采用 [Apache License 2.0](https://github.com/google-ai-edge/gallery/blob/main/LICENSE)。

## Lucide Atom

思考图标使用 [Lucide Atom](https://github.com/lucide-icons/lucide/blob/main/icons/atom.svg)，以本地 VectorDrawable 资源保存，不依赖 Lucide 图标库。该图标采用 ISC License：

```text
ISC License

Copyright (c) 2026 Lucide Icons and Contributors

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.
```

## 可选端侧语义记忆模型

Xiaole 集成 Google AI Edge LiteRT-LM Android 运行时（Maven 版本 0.20.1），采用 Apache License 2.0。运行时随 APK 分发；其许可证与源代码见 [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM)。依赖哈希由 Gradle verification metadata 固定。

EmbeddingGemma 2 Text 270M（LiteRT-LM 格式）是可选用户下载模型，不包含在 APK。用户点选下载后，应用从固定的 Hugging Face revision 获取文件并校验大小与 SHA-256；模型采用 Apache License 2.0，版权与许可见 [模型卡](https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm)。模型文件只保存在应用私有目录，移除模型时同时删除该模型派生的记忆向量缓存。

| 模型文件 | Revision | 大小 | SHA-256 |
| --- | --- | ---: | --- |
| embeddinggemma-2-text-270m.litertlm | 9be6e8b90982095dc05c2bd162e4b954ee4dbac7 | 164,626,432 bytes | 2d079ee2f6f066b1f368e8d7c819f55214eaef1d0513b312321901f30ab286fb |

## Android Hidden API Bypass

Xiaole 使用 [Android Hidden API Bypass](https://github.com/LSPosed/AndroidHiddenApiBypass) 应用用户选择的预测性返回设置。该库采用 [Apache License 2.0](https://github.com/LSPosed/AndroidHiddenApiBypass/blob/main/LICENSE)。

## Lobe Icons

模型与提供商品牌图标来自
[Lobe Icons](https://github.com/lobehub/lobe-icons) 的
`@lobehub/icons-static-avatar` 1.13.0。原始 1280×1280 WebP 素材在不改变颜色和比例的前提下，无损缩放为 128×128 后随 Xiaole 本地打包。

| Xiaole 资源 | Lobe Icons Avatar |
| --- | --- |
| `provider_logo_openai.webp` | `openai.webp` |
| `provider_logo_anthropic.webp` | `anthropic.webp` |
| `provider_logo_bailian.webp` | `bailian.webp` |
| `provider_logo_deepseek.webp` | `deepseek.webp` |
| `provider_logo_kimi.webp` | `kimi.webp` |
| `provider_logo_mimo.webp` | `xiaomimimo.webp` |
| `provider_logo_minimax.webp` | `minimax.webp` |
| `provider_logo_stepfun.webp` | `stepfun.webp` |
| `provider_logo_siliconflow.webp` | `siliconcloud.webp` |
| `provider_logo_openrouter.webp` | `openrouter.webp` |
| `model_logo_claude.webp` | `claude.webp` |
| `model_logo_qwen.webp` | `qwen.webp` |
| `model_logo_zai.webp` | `zai.webp` |
| `model_logo_chatglm.webp` | `chatglm.webp` |
| `model_logo_gemini.webp` | `gemini.webp` |
| `model_logo_gemma.webp` | `gemma.webp` |
| `model_logo_grok.webp` | `grok.webp` |
| `model_logo_meta.webp` | `meta.webp` |
| `model_logo_mistral.webp` | `mistral.webp` |
| `model_logo_doubao.webp` | `doubao.webp` |
| `model_logo_hunyuan.webp` | `hunyuan.webp` |
| `model_logo_yi.webp` | `yi.webp` |

Lobe Icons 使用 MIT License：

```text
MIT License

Copyright (c) 2023 LobeHub

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

OpenAI、Anthropic、Claude、阿里云百炼、Qwen、DeepSeek、Kimi、Xiaomi MiMo、MiniMax、StepFun、Z.ai、ChatGLM、Gemini、Gemma、Grok、Meta、Mistral、豆包、混元、Yi、硅基流动和 OpenRouter 的名称、图标及其他品牌标识归各自权利人所有。Xiaole 展示这些图标仅用于准确标识用户正在配置的模型服务，不表示这些厂商对 Xiaole 的赞助、认可或合作关系。OpenAI 图标的使用还应遵循其[品牌规范](https://openai.com/brand/)。

## 可选语言运行时

Xiaole 不把 uv 或 Node.js 打包进 APK。用户主动安装对应 profile 时，Xiaole 下载当前固定的最新正式版制品；Debian 使用 Node.js 官方 Linux glibc 发行包，Alpine 使用其稳定仓库中的 `nodejs-current`，uv 按所选发行版下载官方 glibc 或 musl 制品。

| 工具 | 来源 | 许可证 |
| --- | --- | --- |
| uv / uvx | [astral-sh/uv](https://github.com/astral-sh/uv) | Apache License 2.0 / MIT |
| Node.js / npm / npx | [nodejs/node](https://github.com/nodejs/node) | MIT 及发行包内第三方许可证 |

## 可选 APK 分析工具

Xiaole 不把下列工具打包进 APK。用户在 Linux 工具环境页面主动安装“APK 分析”时，Xiaole 从固定官方 Release 下载并校验制品；工具保存在用户当前选择的 Alpine 或 Debian 环境中，适用各自许可证：

| 工具 | 来源 | 许可证 |
| --- | --- | --- |
| JADX | [skylot/jadx](https://github.com/skylot/jadx) | Apache License 2.0 |
| Apktool | [iBotPeaches/Apktool](https://github.com/iBotPeaches/Apktool) | Apache License 2.0 |
| smali / baksmali | [google/smali](https://github.com/google/smali) | BSD 3-Clause License |

JADX 的发行包许可证会随所需 CLI 文件一并保留；Apktool、smali 与 baksmali 的许可证和第三方声明保留在各自 JAR 制品中。Xiaole 仅提供经过校验的安装、命令入口和能力边界，不对这些工具重新授权。

GitHub 的实际制品域名不可达或较慢时，安装器可能通过 `gh-proxy.com` 请求同一个公开 Release URL；Node.js 制品可能先通过 `cdn.npmmirror.com` 请求。下载入口会获知用户的网络地址及所请求的公开制品；Xiaole 不向其发送账号、Cookie、API Key 或其他 Xiaole 数据，并在落盘前继续校验内置的官方制品大小与 SHA-256。不希望使用下载入口的用户可以不安装对应可选档案。
