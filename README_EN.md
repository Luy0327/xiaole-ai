# xiaole-ai

[简体中文](README.md) | **English**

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

**xiaole-ai is a personal AI assistant for Android.** Ask it to research a topic, operate apps, write code, or build a small tool you can use right in the conversation.

For example, ask it to build an expense tracker that saves entries on your phone and totals them by month. Open the card in chat to start logging expenses. Later, reopen the tracker from **Works** and ask for a chart by category.

Runs on **ARM64 devices with Android 13 or later**. Core features work without root. Your phone coordinates tasks, and the model service you configure handles inference.

## QQ community group

**Group number: 567058874.** Search for this number in QQ or scan the QR code to join.

<details>
<summary>Show the QR code</summary>

<img src="assets/qq-group-qr.jpg" alt="QR code for the xiaole-ai QQ community group" width="320">

</details>

## Available now

- **Chat and tasks**: Switch models, use voice, search the web, and generate images. Schedule tasks or let several subagents work in parallel.
- **Phone controls**: With permission, use the accessibility service to tap, type, and swipe. Read notifications, add calendar events, and set alarms.
- **Works and development**: Run HTML/CSS/JS projects on your phone, inspect source files, restore earlier versions, or export a ZIP. The terminal supports Alpine and Debian, with Android project builds available in Debian.
- **Memory and learning**: Search, correct, or delete memories. Verify or revoke lessons from past tasks. Verified lessons can inform similar tasks. Private chats stay out of long-term memory.
- **Community and extensions**: Search the Community center for prompts, Skills, MCP servers, character cards, extension packs, and root modules. Manage extensions, start or stop runtime plugins, and browse the marketplace under Plugins.
- **Devices**: Connect both devices to the same Wi-Fi and open Settings → App settings → Devices. Tap “Show pairing QR code” on one device and “Scan to pair” on the other. No typing is needed. You can also pair offline and manage or revoke permissions per device.

## Roadmap

1. **Single-phone reliability**: Resume long tasks from the last completed step and carry projects, data, and skills over to a new phone.
2. **Cross-device handoff**: Continue a conversation on a second phone, send builds and tests to an authorized computer, and review the results on your phone.
3. **Learn from repeated tasks**: Turn frequent actions into skills you can test and roll back, and bring more tasks offline.

[Architecture and roadmap](docs/XIAOLE_AI_AGI_PLAN.md) · [Single-phone acceptance checklist](docs/XIAOLE_AI_SINGLE_PHONE_ACCEPTANCE.md) · [Devices and permissions](docs/ROOTLESS_SUPPORT.md)

<details>
<summary>Build from source and technical documentation</summary>

Building xiaole-ai requires JDK 25 and Android SDK 37.2 (`platforms;android-37.2`). Run `./gradlew :app:assembleDebug` to generate the APK in `app/build/outputs/apk/debug/`. The technical guides are in Chinese.

- [Progress and gaps](docs/XIAOLE_AI_AGI_GAP.md) · [Implementation](docs/TECHNICAL.md) · [Agent runtime](docs/AGENT_RUNTIME.md) · [Terminal](docs/TERMINAL_NATIVE.md) · [UI components](docs/UI_COMPONENTS.md) · [Release process](.github/RELEASING.md)
- [Community center](docs/COMMUNITY_CENTER_DEVELOPMENT.md) · [MCP](docs/MCP.md) · [Characters](docs/CHARACTERS.md) · [Voice](docs/VOICE.md) · [HyperOS integration](docs/HYPEROS_SYSTEM_ENTRY.md)

</details>

## Acknowledgements

xiaole-ai is a fork of [Maple_Code](https://github.com/FengQiuFQ/Maple_Code), which is based on [Eta](https://github.com/Mangi-11/Eta) (Copyright © 2026 蛮吉 (Mangi-11)). We thank the authors and contributors of both projects for the on-device agent runtime, tools, and model integrations.

Thanks to [dsh-Go](https://github.com/ccch1mneyyy/dsh-Go) for the plugin protocol and toolkit, [Mika](https://github.com/wangzan101/Mika) for wireless debugging, [Artseek](https://github.com/std-microblock/artseek) for runtime inspection, and [FinaSU](https://github.com/LyraVoid/FinaSU) and [SukiSU Nova](https://github.com/SukiSU-Nova/SukiSU-Nova) for their theme formats.

Thanks to XiaoLe_Ai for supporting model integration and to Aether for inspiring the design of task reviews and how lessons are selected for reuse.

We also thank [Miuix](https://github.com/compose-miuix-ui/miuix), [PRoot](https://github.com/termux/proot), [DexKit](https://github.com/LuckyPray/DexKit), REA, [JADX](https://github.com/skylot/jadx), [Apktool](https://github.com/iBotPeaches/Apktool), and everyone who creates and maintains the upstream projects, skills, fonts, and icons used here.

xiaole-ai is licensed under [GPL-3.0](LICENSE) and retains upstream copyright and license notices. See the [third-party notices](docs/THIRD_PARTY_NOTICES.md), [built-in skill credits](app/src/main/assets/licenses/BUILTIN_SKILL_NOTICES.md), and [licenses distributed with the app](app/src/main/assets/licenses/).
