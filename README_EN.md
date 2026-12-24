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

**xiaole-ai is an AI agent that runs on your Android phone.** It is built on [Maple_Code](https://github.com/FengQiuFQ/Maple_Code) and keeps its local agent runtime, phone operation, terminal and Linux environment, subagents, scheduled tasks, web, image generation, characters, voice and Skills / MCP. On top of that it adds its own features for finishing tasks, delivering works and learning from tasks.

It supports ARM64 devices on Android 13 and later. The core features need no root.

## Acknowledgements

- Thanks to [Eta](https://github.com/Mangi-11/Eta) (Copyright © 2026 蛮吉 (Mangi-11), GPL-3.0) for the engineering base.
- Thanks to [Maple_Code](https://github.com/FengQiuFQ/Maple_Code), from which xiaole-ai is forked: its UI, tool chain, model access and integrations come from that project.
- Thanks to [XiaoLe_Ai](https://mapleai.dev) for model service and model access support.
- Thanks to the open-source projects [Miuix](https://github.com/compose-miuix-ui/miuix), [PRoot](https://github.com/termux/proot), [DexKit](https://github.com/LuckyPray/DexKit), REA, [JADX](https://github.com/skylot/jadx), [Apktool](https://github.com/iBotPeaches/Apktool) and others. Copyright and license notices of third-party components are in [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md) and under "Open-source licenses" in the app.

Eta's copyright notices and license, and Maple_Code's license, are kept unchanged; see [LICENSE](LICENSE).

## What xiaole-ai adds

### Works

- **Create works in chat**: the model submits HTML / CSS / JS works as versioned entries through `show_work`; `works_list` and `work_read` find existing works and their current files in a new conversation; `check_work` renders a work off-screen and returns its page size, console and load errors and a screenshot so the model can inspect and fix it.
- **Works library and versions**: a permanent "Works" entry in the sidebar stores every submitted version; work cards in chat show title, version and an open button. Each version is immutable and a new version must carry `base_version`; a version conflict keeps both results instead of overwriting silently.
- **Play and manage**: the work detail page runs the current version in an embedded player, with source view, restore of an old version (copied as a new version), switching to the latest version, ZIP export and continuing in the original conversation with a prefilled prompt.
- **Work data**: the work page's `localStorage` is mirrored into `work_data` and kept across version switches, restores and backup restores; self-contained works run offline.

### Tasks

- **Chat as tasks**: goals and plans from conversations and one-off request records (`runId` as the task ID) are gathered in the sidebar "Tasks".
- **Inspect and act**: task rows show progress, execution device, pending confirmations, result preview and duration; a task's detail shows its goal and plan steps, allows pause / resume / clear, and links back to the original conversation.
- **Failure recovery**: a failed request can be put back into the input box directly.

### Growth

- **Experience library**: records pending, verified and revoked experiences with source, applicable conditions, evidence, reuse count and version; the model writes and queries them with `experience_write` / `experience_list`, and the sidebar "Growth" page shows, verifies and revokes them.
- **Reuse**: verified experiences are injected into the conversation context by applicable conditions; cards in chat announce new, verified and revoked experiences.

### Memory and identity

- **Structured memory**: memory records distinguish seven kinds and three sources (user statement, tool observation, model inference), with correction, forgetting, search, a dedicated management page and full-backup coverage.
- **Self identity**: the user can edit xiaole-ai's self-description, which is injected into the chat context.
- **Behaviour and resource modes**: assistant / partner / autonomous behaviour modes and saving / daily / autonomous resource modes add guidance to the model; the resource mode limits model turns per run.
- **Private chats**: private conversations stay out of long-term memory, learning and sync, and can be restricted to certain model providers.

### Evolution lab

- **Memory recall ranking experiment**: records the problem to solve and acceptance criteria, compares the old and candidate ranking in an isolated copy using constructed samples, a counterexample and held-out samples, and shows the comparison; after the user confirms, the candidate is adopted with one-step restore of the original. Experiments never modify the memory in use.

### Devices and pairing

- **Device identity and grants**: local device identity registration and per-device grants that can be viewed and revoked.
- **Offline pairing**: an invite QR code and confirmation code; another device accepts the code to register, and the code can be confirmed from a notification.

### Android project builds

- **Building Android projects on the phone**: installs JDK 21 and the Android SDK (command-line tools, platform-tools, a platform and build-tools) in the Debian Linux environment; the `android_build` tool checks the tool chain, installs what is missing, runs Gradle tasks, locates APKs and hands them to the system installer for confirmation.
- Tool-chain installs share the app-level install queue with the Linux environment, with real stages, progress, logs and retry that survive leaving the page.

## Inherited from Maple_Code

### Agent and coding

- **Local agent runtime**: model turns, tool calls and the incremental conversation record all happen on the device, with queued follow-ups and live steering while a run is in progress, conversation branching, context compaction and recovery after a dropped connection.
- **Files and terminal**: read and write files, edit code, search and run commands; an Android shell (app identity or root) and a touch PTY console, with long-running background tasks.
- **Linux environment**: Alpine or Debian, through PRoot without root or chroot on rooted devices; install progress, logs and retry are all in the app.
- **Parallel subagents**: sub-tasks run in parallel in their own contexts, with built-in `explore`, `coder` and `plan` templates, custom templates and a per-template model.
- **Scheduled tasks**: one-off, recurring and cron schedules that run in the background and notify only when something changed; created and managed from a conversation.

### Phone operation

- **Interface control**: observes the screen, taps, long-presses, types and swipes through the accessibility service; on rooted or LSPosed devices cross-app tasks can run on a background virtual display that you can preview and take over at any time.
- **System capabilities**: calendar events, alarms and timers, notes, brightness, volume, do-not-disturb, Wi-Fi, Bluetooth, app freezing and more.
- **Personal context**: retrieves notification history, calendar, location, SMS codes, calls and contacts, photos, clipboard and more on demand, opened up in tiers by the permissions you grant.
- **System entry points**: as the default digital assistant it opens a full-screen assistant overlay on a long press of the power button; Live Updates on Android 16+; power-button routing and screen-search enhancements on supported LSPosed devices.

### Extensions

- **Web**: web search, page reading and a built-in agent browser you can take over at any time.
- **Image generation**: text-to-image and image-to-image, shown in the conversation and archived in a gallery.
- **Memory, Skills and MCP**: long-term memory in `MEMORY.md`; Skills installed from GitHub or a ZIP; Streamable HTTP, legacy SSE and local stdio MCP tools; expose phone tools through the built-in MCP server ([setup](docs/MCP.md)).
- **Characters**: create or import PNG / JSON character cards, with user personas, worldbooks and separate story memory.
- **Voice**: voice input in chat and read-aloud for answers, with recognition and speech services configured separately.
- **Data**: full backup and restore, conversations exported as Markdown; Simplified Chinese, Traditional Chinese and English, dark and light themes.

## Build

Requirements:

- JDK 25
- Android SDK 37.2 (`platforms;android-37.2`)
- The Gradle Wrapper in this repository

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. Release builds read the signing configuration from environment variables; see [.github/RELEASING.md](.github/RELEASING.md).

Before committing, at least `./gradlew :app:compileDebugKotlin` must pass; CI runs `lintDebug`, `testDebugUnitTest` and `assembleDebug`.

## Technical documentation

The technical documents are written in Chinese.

- [xiaole AI personal AGI architecture and plan](docs/XIAOLE_AI_AGI_PLAN.md)
- [Current gap and rollout order](docs/XIAOLE_AI_AGI_GAP.md)
- [Single-phone acceptance checklist](docs/XIAOLE_AI_SINGLE_PHONE_ACCEPTANCE.md)
- [Device support and permission boundaries](docs/ROOTLESS_SUPPORT.md): what works without root, with root and with LSPosed, and background running
- [Technical implementation](docs/TECHNICAL.md): device tools, personal-data retrieval, browser, terminal and system integration
- [Agent runtime](docs/AGENT_RUNTIME.md): agent loop, providers, steering, file tools and recovery
- [Voice](docs/VOICE.md): speech recognition and read-aloud
- [Characters](docs/CHARACTERS.md): character card compatibility, worldbooks and separate memory
- [HyperOS system entry points](docs/HYPEROS_SYSTEM_ENTRY.md): power button and screen-search adaptation
- [Terminal native components](docs/TERMINAL_NATIVE.md): building the PTY and PRoot native components
- [UI components](docs/UI_COMPONENTS.md): components for settings and management pages

## License

xiaole-ai is released under [GPL-3.0](LICENSE).

This project is built on [Maple_Code](https://github.com/FengQiuFQ/Maple_Code) (GPL-3.0), which is built on [Eta](https://github.com/Mangi-11/Eta) (Copyright © 2026 蛮吉 (Mangi-11), GPL-3.0). Eta's and Maple_Code's copyright notices and licenses are kept unchanged. The full license text is in [LICENSE](LICENSE); copyright and license notices of third-party components are in [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md).
