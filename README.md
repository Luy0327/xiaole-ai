# xiaole-ai

**简体中文** | [English](README_EN.md)

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="assets/banner-light.png">
    <img src="assets/banner-light.png" alt="xiaole-ai" width="100%">
  </picture>
</p>

![minSdk 33](https://img.shields.io/badge/minSdk-33-3DDC84?logo=android&logoColor=white)
![ABI arm64-v8a](https://img.shields.io/badge/ABI-arm64--v8a-3DDC84)
[![GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue)](LICENSE)

**xiaole-ai 是运行在 Android 手机上的 AI Agent。** 它由 [Maple_Code](https://github.com/FengQiuFQ/Maple_Code) 二次开发而来，保留其本地 Agent Runtime、手机操作、终端与 Linux 环境、Subagent、定时任务、网页、生图、角色、语音与 Skills / MCP 等能力，并围绕「把任务做完、把作品交付、从任务中积累经验」加入了自己的功能。

支持 Android 13 及以上的 ARM64 设备，基础功能不需要 Root。

## 致谢

- 感谢 [Eta](https://github.com/Mangi-11/Eta)（Copyright © 2026 蛮吉 (Mangi-11)，GPL-3.0）提供的工程基底。
- 感谢 [Maple_Code](https://github.com/FengQiuFQ/Maple_Code) 提供的二次开发基础：xiaole-ai 的界面、工具链、模型接入与集成能力来自该项目。
- 感谢 [XiaoLe_Ai](https://mapleai.dev) 提供的模型服务与模型接入支持。
- 感谢 [Miuix](https://github.com/compose-miuix-ui/miuix)、[PRoot](https://github.com/termux/proot)、[DexKit](https://github.com/LuckyPray/DexKit)、REA、[JADX](https://github.com/skylot/jadx)、[Apktool](https://github.com/iBotPeaches/Apktool) 等开源项目。各第三方组件的版权与许可见 [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md) 与应用内「开源许可」页面。

Eta 的版权声明与许可证、Maple_Code 的许可证均保持不变，详见 [LICENSE](LICENSE)。

## xiaole-ai 新增功能

### 作品空间

- **在对话中创建作品**：模型通过 `show_work` 把 HTML / CSS / JS 作品提交为带版本的条目；`works_list` 与 `work_read` 可在新会话里找回已有作品和当前文件；`check_work` 在后台渲染作品，返回页面尺寸、控制台与加载错误及截图，供模型检查和修正。
- **作品库与版本**：侧栏常驻「作品」入口，保存每次提交的版本；对话中的作品卡片显示标题、版本和打开按钮。每个版本不可变，提交新版本必须带 `base_version`；版本冲突时保留两份成果，不静默覆盖。
- **试玩与管理**：作品详情页内嵌播放器运行当前版本，支持查看源码、恢复旧版本（复制为新版本）、切换到最新版、导出 ZIP，以及带着预填提示回到原对话继续修改。
- **作品数据**：作品页面的 `localStorage` 定期镜像到 `work_data`，在切换版本、恢复与备份恢复时保留；自包含作品可断网运行。

### 任务空间

- **对话即任务**：对话中的目标与计划，以及一次性请求记录（以 `runId` 作为任务标识），统一汇入侧栏「任务」。
- **查看与操作**：任务行显示进度、执行设备、待确认事项与结果预览、耗时；任务详情可查看目标与计划步骤，暂停 / 恢复 / 清除，或回到原对话。
- **失败恢复**：失败的请求可直接把原始请求填回输入框，无需重新复述。

### 成长空间

- **经验库**：记录待验证、已验证与已撤回的经验，包含来源、适用条件、依据、复用次数与版本；模型通过 `experience_write` / `experience_list` 写入和查询，侧栏「成长」页面可查看、验证与撤回。
- **经验复用**：已验证的经验按适用条件注入对话上下文；对话里以卡片提示新写入、验证与撤回状态。

### 记忆与身份

- **结构化记忆**：记忆记录区分七类内容与三种来源（用户陈述、工具观测、模型推断），支持纠错、遗忘、搜索与独立管理页面，并随整库备份保存。
- **自我身份**：用户可编辑小乐的自我认识，内容注入对话上下文。
- **行为与资源模式**：提供助手 / 伙伴 / 自主三种行为模式与节能 / 日常 / 自主三种资源模式，向模型注入对应指引；资源模式按运行限制模型回合数。
- **隐私对话**：隐私对话不进入长期记忆、学习与同步，可限制隐私对话可用的模型服务商。

### 进化实验室

- **记忆召回排序实验**：记录待解决问题与验收条件，用构造样例、反例和留出样例在隔离副本中对比旧版与候选版排序，展示对照结果；用户确认后采用候选实现，可一键恢复原版，实验不修改正在使用的记忆。

### 设备登记与配对

- **设备身份与授权**：本机设备身份登记、逐设备授权查看与撤销。
- **离线配对**：生成邀请二维码与确认码，另一台设备接受配对码完成登记，可在通知中直接确认。

### Android 工程构建

- **手机内构建 Android 项目**：在 Debian Linux 环境中安装 JDK 21 与 Android SDK（含命令行工具、platform-tools、platform 与 build-tools），由 `android_build` 工具检查工具链状态、按需安装、执行 Gradle 任务、定位 APK 并提交系统安装确认。
- 工具链安装与 Linux 环境共用应用级安装队列，具备真实阶段、进度、日志与重试，离开页面不中断。

## 继承自 Maple_Code 的功能

### Agent 与编程

- **本地 Agent Runtime**：模型回合、工具调用与增量对话记录都在本机完成；支持运行中排队与实时插话（Steer）、对话分支、上下文压缩和断线恢复。
- **文件与终端**：读写文件、代码编辑、搜索与命令执行；Android Shell（普通身份或 Root）与触控 PTY 控制台，支持后台常驻任务。
- **Linux 环境**：Alpine 或 Debian，免 Root 使用 PRoot，Root 设备可用 chroot；安装进度、日志与重试都在应用内完成。
- **并发 Subagent**：在独立上下文中并行运行子任务，内置 `explore`、`coder`、`plan` 模板，也可自定义，并可单独指定模型。
- **定时任务**：单次、周期与 Cron 计划，在后台运行，只在有变化时通知；可以直接在对话里创建和管理。

### 手机操作

- **界面操作**：通过无障碍服务观察屏幕、点击、长按、输入与滑动；Root 或 LSPosed 设备上，跨应用任务可在后台虚拟屏中运行，并可随时预览和接管。
- **系统能力**：日历日程、闹钟与计时器、便签、亮度、音量、勿扰、Wi-Fi、蓝牙、应用冻结等。
- **个人上下文**：按需检索通知历史、日历、位置、短信验证码、通话与通讯录、相册、剪贴板等，按授权分层开放。
- **系统入口**：设为默认数字助理后长按电源键唤起全屏助理浮窗；Android 16+ 支持实时活动；LSPosed 适配机型支持电源键路由与识屏搜索增强。

### 扩展

- **网页**：网页搜索、正文读取，以及可随时接管的内置 Agent 浏览器。
- **AI 生图**：文生图与图生图，结果直接显示在对话中并归档到画廊。
- **记忆、Skills 与 MCP**：`MEMORY.md` 长期记忆；从 GitHub 或 ZIP 安装 Skills；连接 Streamable HTTP、SSE 或本地 stdio MCP 工具，也可将手机工具作为 MCP 服务供电脑调用（[配置说明](docs/MCP.md)）。
- **角色**：创建或导入 PNG / JSON 角色卡，支持用户人设、世界书与独立剧情记忆。
- **语音**：聊天语音输入与回答朗读，识别和播报服务分别配置。
- **数据**：整库备份与恢复、对话导出为 Markdown；界面支持简体中文、繁体中文与英文，深色与浅色主题。

## 构建

环境要求：

- JDK 25
- Android SDK 37.2（`platforms;android-37.2`）
- 使用仓库自带的 Gradle Wrapper

```bash
./gradlew :app:assembleDebug
```

产物位于 `app/build/outputs/apk/debug/`。Release 构建从环境变量读取签名配置，流程见 [.github/RELEASING.md](.github/RELEASING.md)。

提交前至少通过 `./gradlew :app:compileDebugKotlin`；CI 运行 `lintDebug`、`testDebugUnitTest` 与 `assembleDebug`。

## 技术文档

- [小乐 AI 个人 AGI 总体架构与演进方案](docs/XIAOLE_AI_AGI_PLAN.md)
- [社区中心开发方案](docs/COMMUNITY_CENTER_DEVELOPMENT.md)
- [方案现状差距与落地顺序](docs/XIAOLE_AI_AGI_GAP.md)
- [单手机验收检查表](docs/XIAOLE_AI_SINGLE_PHONE_ACCEPTANCE.md)
- [设备支持与权限边界](docs/ROOTLESS_SUPPORT.md)：免 Root / Root / LSPosed 能力范围与后台运行
- [技术实现](docs/TECHNICAL.md)：设备工具、个人数据检索、浏览器、终端与系统集成
- [Agent Runtime](docs/AGENT_RUNTIME.md)：Agent Loop、Provider、Steer、文件工具与断线恢复
- [语音配置](docs/VOICE.md)：语音识别与语音播报
- [角色功能](docs/CHARACTERS.md)：角色卡兼容、世界书与独立记忆
- [HyperOS 系统入口](docs/HYPEROS_SYSTEM_ENTRY.md)：电源键与识屏搜索适配
- [终端原生组件](docs/TERMINAL_NATIVE.md)：PTY 与 PRoot 原生组件构建
- [界面组件](docs/UI_COMPONENTS.md)：设置与管理页面组件

## 许可证

xiaole-ai 以 [GPL-3.0](LICENSE) 发布。

本项目基于 [Maple_Code](https://github.com/FengQiuFQ/Maple_Code)（GPL-3.0）二次开发，Maple_Code 基于 [Eta](https://github.com/Mangi-11/Eta)（Copyright © 2026 蛮吉 (Mangi-11)，GPL-3.0）开发。Eta 与 Maple_Code 的版权声明和许可证保持不变。许可证全文见 [LICENSE](LICENSE)，第三方组件的版权与许可见 [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md)。
