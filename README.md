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

**xiaole-ai 是一款运行在 Android 手机上的个人 AI 助手。** 你可以在对话里让它查资料、操作应用、编写代码，也可以让它做一个能直接使用的小工具。

比如，发一句「做个记账本，按月统计开销，账目存在手机上」。打开对话里的作品卡片就能记账。以后想加一张分类图表，从「作品」里找到记账本就能接着改。

支持 **Android 13 及以上的 ARM64 设备**，基础功能无需 Root。任务由手机调度，模型推理由你配置的服务提供。

## QQ 交流群

**群号：567058874**。在 QQ 中搜索群号，或打开「扫一扫」扫描二维码入群。

<details>
<summary>显示入群二维码</summary>

<img src="assets/qq-group-qr.jpg" alt="xiaole-ai QQ 交流群入群二维码" width="320">

</details>

## 目前已实现

- **对话与任务**：切换模型，使用语音、网页搜索和 AI 生图。可以设定定时任务，也可以让多个子助手并行处理不同步骤。
- **手机操作**：授权后可通过无障碍服务点击、输入和滑动，也可以查询通知、添加日程、设置闹钟。
- **作品与开发**：在手机上运行 HTML/CSS/JS 作品，查看源码、恢复旧版或导出 ZIP。内置终端支持 Alpine 和 Debian，可在 Debian 中构建 Android 项目。
- **记忆与成长**：可以搜索、纠正或删除记忆，验证或撤回任务经验。已验证的经验可在类似任务中复用，隐私对话不写入长期记忆。
- **社区与扩展**：社区中心可搜索提示词、Skills、MCP、角色卡、插件扩展包和 Root 模块。插件页支持管理扩展包、启停运行插件和浏览插件市场。
- **设备管理**：两台设备连上同一 Wi-Fi，在「设置 → 应用设置 → 设备」中，一台点「显示配对二维码」，另一台点「扫码绑定」，无需填写确认码。也可以离线配对，按设备管理和撤销授权。

## 未来规划

1. **先做好单机体验**：让长任务中断后能从上次完成的步骤继续，换机时能完整迁移作品、数据和技能。
2. **让手机与电脑接力**：计划支持在另一台手机上继续对话，把编译和测试交给已授权的电脑，再回到手机查看结果。
3. **从重复任务中学习**：把常用操作整理成可测试、可回退的技能，逐步支持更多离线任务。

[架构与路线图](docs/XIAOLE_AI_AGI_PLAN.md) · [单机验收清单](docs/XIAOLE_AI_SINGLE_PHONE_ACCEPTANCE.md) · [设备与权限](docs/ROOTLESS_SUPPORT.md)

<details>
<summary>源码构建与技术文档</summary>

构建 xiaole-ai 需要 JDK 25 和 Android SDK 37.2（`platforms;android-37.2`）。运行 `./gradlew :app:assembleDebug`，APK 输出到 `app/build/outputs/apk/debug/`。

- [实现进度与差距](docs/XIAOLE_AI_AGI_GAP.md) · [技术实现](docs/TECHNICAL.md) · [Agent 运行时](docs/AGENT_RUNTIME.md) · [终端](docs/TERMINAL_NATIVE.md) · [界面组件](docs/UI_COMPONENTS.md) · [发布流程](.github/RELEASING.md)
- [社区中心](docs/COMMUNITY_CENTER_DEVELOPMENT.md) · [MCP](docs/MCP.md) · [角色](docs/CHARACTERS.md) · [语音](docs/VOICE.md) · [HyperOS 系统入口](docs/HYPEROS_SYSTEM_ENTRY.md)

</details>

## 致敬与感谢

xiaole-ai 基于 [Maple_Code](https://github.com/FengQiuFQ/Maple_Code) 二次开发，Maple_Code 源自 [Eta](https://github.com/Mangi-11/Eta)（Copyright © 2026 蛮吉 (Mangi-11)）。感谢两个项目的作者和贡献者，为手机上的 Agent 运行、工具调用和模型接入打下基础。

感谢 [dsh-Go](https://github.com/ccch1mneyyy/dsh-Go) 的插件协议与工具包、[Mika](https://github.com/wangzan101/Mika) 的无线调试实现、[Artseek](https://github.com/std-microblock/artseek) 的运行时工具，以及 [FinaSU](https://github.com/LyraVoid/FinaSU) 和 [SukiSU Nova](https://github.com/SukiSU-Nova/SukiSU-Nova) 的主题方案。

感谢 XiaoLe_Ai 对模型接入的支持，以及 Aether 为任务复盘和经验筛选提供的设计思路。

向 [Miuix](https://github.com/compose-miuix-ui/miuix)、[PRoot](https://github.com/termux/proot)、[DexKit](https://github.com/LuckyPray/DexKit)、REA、[JADX](https://github.com/skylot/jadx)、[Apktool](https://github.com/iBotPeaches/Apktool) 以及所有上游项目、技能、字体和图标的作者与维护者致敬。

xiaole-ai 采用 [GPL-3.0](LICENSE)，保留上游版权和许可声明。详见[第三方声明](docs/THIRD_PARTY_NOTICES.md)、[内置技能声明](app/src/main/assets/licenses/BUILTIN_SKILL_NOTICES.md)和[随应用分发的许可文件](app/src/main/assets/licenses/)。
