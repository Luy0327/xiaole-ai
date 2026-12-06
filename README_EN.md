# Xiaole

[简体中文](README.md) | **English**

[![GitHub Stars](https://img.shields.io/github/stars/Luy0327/xiaole-ai?logo=github&label=Stars&color=1677FF)](https://github.com/Luy0327/xiaole-ai/stargazers)
[![Total GitHub Releases downloads](https://img.shields.io/github/downloads/Luy0327/xiaole-ai/total?logo=github&label=Downloads&color=1677FF)](https://github.com/Luy0327/xiaole-ai/releases)
![minSdk 34](https://img.shields.io/badge/minSdk-34-3DDC84?logo=android&logoColor=white)
![Deep integrations for ColorOS and HyperOS](https://img.shields.io/badge/ROM%20Integrations-ColorOS%20%26%20HyperOS-1677FF)
[![AGPL-3.0 License](https://img.shields.io/github/license/Luy0327/xiaole-ai?color=1677FF)](LICENSE)

<a href="https://trendshift.io/repositories/116433"><img src="https://trendshift.io/api/badge/trendshift/repositories/116433/daily?language=Kotlin" alt="Xiaole · Trendshift Kotlin Daily" width="250" height="55"></a>

**A system-level AI assistant for Android in the LLM era—and a mobile agent that actually gets things done.**

Xiaole doesn't stop at the chat box. It brings the autonomy of coding agents like [Codex](https://openai.com/codex/) and the cross-app fluency of [Doubao Phone Assistant](https://o.doubao.com/) into Android's system layer—so the model can actually get things done on your phone:

- **System entry points**: Set Xiaole as your default digital assistant and long-press the power button to talk with the current screen in context; compatible ROMs add power-button routing (Xiaole or Gemini) and Google Circle to Search, plus Android 16+ Live Updates on supported devices.
- **Personal context**: Retrieve notifications, SMS & OTPs, calls, photos (OCR text & visual search), recording summaries, notes, health data, clipboard, and chat images, along with bills, itineraries, and delivery orders; on ColorOS, it also connects directly to **Xiaobu Memory** and its saved Xiaohongshu, Douyin, and Bilibili content.
- **Real device control**: Call Android and first-party APIs to manage calendars, alarms, timers, notes, and system toggles; with Root or LSPosed, cross-app tasks run silently on a trusted background **virtual display**.
- **A complete agent runtime**: A self-built agent loop with parallel Subagents, scheduled tasks, a mobile PTY terminal with Linux, AI image generation, long-term memory, Skills, MCP, and Tavern character companionship.

**The goal is simple: combine the deep integration of a built-in assistant with the freedom of a third-party agent—on one phone.**

Models are yours to choose: bring an **API key (BYOK)** or sign in with a **Codex (ChatGPT) / Grok subscription**. Requires **Android 14+** on any brand, with core features available without root; Root and LSPosed unlock the background virtual display, deep personal context, and enhanced system entry points.

This repository is a derivative work based on [Eta](https://github.com/Mangi-11/Eta) by [蛮吉 (Mangi-11)](https://github.com/Mangi-11); the upstream Eta portions remain under **GPL-3.0**. It also contains AGPL-3.0 code from [astrbot_plugin_private_companion](https://github.com/menglimi/astrbot_plugin_private_companion), and the combined work is released under **AGPL-3.0**.

[Download APK](https://github.com/Luy0327/xiaole-ai/releases) · [Use Cases](#what-you-can-ask-xiaole) · [Capabilities](#core-capabilities) · [Permissions](#permissions--device-support) · [Getting Started](#getting-started) · [Why I Built Xiaole](docs/WHY_XIAOLE_EN.md)

## What You Can Ask Xiaole

- **Power-button screen Q&A & in-place actions** — *Long-press the power button to ask directly about what's on screen, or have Xiaole fill out forms, write and submit delivery reviews, and handle other tasks right in the current app.*
- **On-device Android tinkering & Magisk modules** — *"Inspect my phone's current system properties and config files, write a Magisk module tailored to this device, package it, and flash it directly."*
- **Device troubleshooting & live debugging** — *Hit a weird phone issue like battery drain, missing notifications, permission conflicts, or an app crash? Have Xiaole inspect system state, pull recent logcat logs, or analyze the APK to pinpoint and resolve it.*
- **Vibe Coding right on your phone** — *Write code, build projects, clone repos, and run tests anywhere using a full Linux environment and Android's own root shell, or run Claude Code and Codex in the touch PTY terminal; when building Android apps or system modules, the agent can inspect live device state, system internals, and even decompile system components right on the device.*
- **Tap into Xiaobu Memory & personal data** — *"Pull my saved Xiaohongshu guides, Douyin video summaries, bills, and flight orders from Xiaobu Memory, build next week's itinerary into my calendar, and set an alarm for departure morning."*
- **Run cross-app tasks quietly in the background** — *Skip hunting through menus in unfamiliar or rarely used apps—for example, "Open my airline app, find seat selection, and pick a window seat while I keep watching my video; hand it over at the confirmation screen."*
- **Scheduled briefings & parallel research** — *"Every morning at 8 AM, compile yesterday's notifications and today's schedule and alert me on changes—or spin up multiple Subagents to research in parallel."*
- **Emotional companionship & character roleplay** — *Create your own character or import SillyTavern cards with worldbooks and isolated story memory; backed by your phone's personal context, your companion understands your daily life and can check your schedule, set alarms, or operate apps directly.*

## See It in Action

| Native Power-Button Wake | Background Virtual Display | Live Virtual Display Preview & Takeover |
| :---: | :---: | :---: |
| ![Native Power-Button Wake](docs/Screenshots/assistant_wake.jpg) | ![Background Virtual Display](docs/Screenshots/virtual_display_capsule.jpg) | ![Live Virtual Display Preview & Takeover](docs/Screenshots/virtual_display_preview.jpg) |

| Comprehensive Personal Context | Mobile Vibe Coding | Touch PTY Terminal |
| :---: | :---: | :---: |
| ![Comprehensive Personal Context](docs/Screenshots/personal_context.jpg) | ![Mobile Vibe Coding](docs/Screenshots/vibe_coding.jpg) | ![Touch PTY Terminal](docs/Screenshots/terminal_tui.jpg) |

| Settings | Breeno Takeover (Legacy) | Characters & Companionship |
| :---: | :---: | :---: |
| ![Settings](docs/Screenshots/settings.jpg) | ![Breeno Takeover (Legacy)](docs/Screenshots/chat_breeno_analysis.jpg) | ![Characters & Companionship](docs/Screenshots/characters.jpg) |

## Core Capabilities

### System-Level Assistant & Personal Context

- **Comprehensive Personal Context**: Retrieves notification history, calendar, location, SMS & OTPs, contacts, call logs, photos (OCR text & visual search), recordings, clipboard, health summaries, and chat images. On ColorOS, Xiaole also connects directly to **Xiaobu Memory** and **ColorOS Aggregated Search Service (DMP)**—opening up your saved Xiaohongshu / Douyin / Bilibili posts and video summaries, voice notes, memory collections, bills, itineraries, delivery orders, notes, recording summaries, and saved places to any model you choose.
- **Native System & 1st-Party Actions**: Calls Android and first-party app APIs directly to manage calendars, alarms, timers, system notes, and device controls (brightness, volume, DND, flashlight, Wi-Fi, Bluetooth, hotspot, NFC, app freezing, etc.).
- **Native Digital Assistant & Entry Points**: Set Xiaole as Android's default digital assistant for power-button wake with screen context (succeeding earlier Xposed hooks for Breeno and Super XiaoAI); supports Android 16+ Live Updates / Fluid Cloud / Super Island, hold-to-talk ASR (Qwen / Doubao / MiMo / DeepSeek), and multi-engine TTS; compatible ROMs add power-button routing (Xiaole, Gemini, or OEM default, with automatic default-assistant syncing) and Google Circle to Search (handle long press / two-finger press).
- **GUI & Background Virtual Display**: Combines accessibility and lossless screenshots for cross-app control; operates in place on the main screen, or defaults to a silent trusted background virtual display with Root or LSPosed, with a live miniature preview in the top capsule for instant takeover or one-tap handoff to the main screen.

### Autonomous Orchestration & Mobile Toolbox

- **Parallel Subagents**: Runs multiple isolated Subagents concurrently (built-in `explore`, `coder`, `plan`, plus custom templates), with optional lighter Secondary Model selection and live step inspection in chat.
- **Scheduled Tasks**: Supports one-time, recurring, and Cron background execution with change-only alerts or silent archiving—creatable and manageable directly in conversation.
- **Mobile Terminal, Linux & Vibe Coding**: Delivers full desktop-grade Coding Agent capabilities—file editing, search, and shell execution—backed by a complete Alpine / Debian Linux environment (rootless PRoot or root chroot) so you can write code and build projects freely on your phone; also includes a PTY console independently redesigned and built for mobile touch devices that runs TUIs such as Claude Code and Codex, alongside background daemons and file management.
- **Web Browser & AI Image Generation**: Web search plus a takeover-ready built-in browser; native text-to-image and image editing across 6 providers (Gemini, OpenAI, xAI, Doubao, Qwen, SiliconFlow) with chat cards and a gallery.

### Models, Extensions & Daily UX

- **Model Ecosystem**: Supports OpenAI (Chat Completions / Responses), Anthropic, and Gemini (including Google Cloud Vertex AI) protocols; includes 12 built-in providers, custom endpoints, `models.dev` catalog import, and **Codex (ChatGPT) / Grok subscription sign-in**.
- **Emotional Companionship & Tavern Ecosystem**: Create custom characters and stay compatible with the SillyTavern ecosystem—supporting PNG / JSON character card import & export, user personas, embedded worldbooks, isolated story memory, and in-place editing/regeneration—while still accessing your phone's personal context and tools.
- **Memory & Extensions**: Local `MEMORY.md` long-term memory, Skills from GitHub or ZIP, and remote Streamable HTTP MCP tools.
- **Native Polish**: Mid-run queuing and steering, conversation branching, native LaTeX math rendering, a native **Miuix** UI, and English / Simplified / Traditional Chinese localization.

## Where Xiaole Fits

Most mobile AI tools today fall into two camps:

- **Built-in OEM assistants** have native power-button entry points, first-party APIs, and private on-device data, but remain closed—locked to vendor models and predefined workflows.
- **Third-party mobile agents** already do well with BYOK models, Linux sandboxes, Skills, and standard OS permissions, yet most remain standalone apps built on generic interfaces—rarely reaching deep into Android internals, OEM ecosystems, or system-level entry points.

**Xiaole aims to bridge both worlds**: pairing open model choice and full autonomous agent capabilities (parallel Subagents, scheduled tasks, a touch PTY terminal & Linux, AI image generation, Skills, MCP, and Tavern character companionship) with deep Android and ROM integration—bringing a native digital assistant entry point, trusted background virtual display, comprehensive personal context, and root-level device control into one runtime.

> Read the full story behind Xiaole, mobile AI ecosystem boundaries, and our long-term vision in **[Why I Built Xiaole](docs/WHY_XIAOLE_EN.md)**.

## Permissions & Device Support

- **Standard Device (No Root)**: Full chat & models, emotional companionship & Tavern character cards, AI image gen, Subagents, scheduled tasks, memory / Skills / MCP, web & browser, standard terminal & PRoot Linux, calendar / notifications / location / app usage, main-screen GUI, and Xiaole native digital assistant.
- **Rooted Device**: Background virtual display, system controls & native 1st-party actions (alarm management / notes), app management, deep personal context (SMS / calls / photo content search / health / chat images), and root shell & chroot.
- **LSPosed + Compatible ROM**: Background virtual display, ColorOS / HyperOS power-button routing (Xiaole or Gemini), direct Xiaobu Memory access, and Google Circle to Search (handle long press / two-finger press).

See [Device Support & Permissions](docs/ROOTLESS_SUPPORT.md) for full details.

## Getting Started

1. Download and install the APK from [Releases](https://github.com/Luy0327/xiaole-ai/releases), then open **Model providers** to configure an API key (or sign in with Codex / Grok) and add a model.
2. Open **Permissions** to grant the permissions you need, and enable autostart and lock Xiaole in Recents in your system settings.
3. *(Optional)* Open **Linux tool environment** to install a Linux distribution and common tools.
4. *(Optional, for Root / LSPosed devices)* Grant Root access to Xiaole, activate the Xiaole module in LSPosed Manager, select the required scopes, and reboot your device.

> **Privacy note**: Task context, images, and tool outputs are sent to your configured model provider. Raw results from sensitive and MCP tools are excluded from local chat history, and conversations support Markdown export and full backup/restore.

## Documentation

*(Implementation docs below are in Chinese unless noted otherwise.)*

- [Why I Built Xiaole](docs/WHY_XIAOLE_EN.md) — Motivation, mobile AI ecosystem observations, and Agentic OS vision *(English)*
- [Device Support & Permissions](docs/ROOTLESS_SUPPORT.md) — Rootless / Root / LSPosed scope and background limits
- [Technical Implementation](docs/TECHNICAL.md) — Device tools, personal data retrieval, browser, terminal, and system integration
- [Agent Runtime](docs/AGENT_RUNTIME.md) — Agent loop, providers, steering, file tools, and recovery
- [Voice Setup](docs/VOICE.md) — Online speech recognition and synthesis configuration
- [Characters](docs/CHARACTERS.md) — Tavern card compatibility, worldbooks, and story memory
- [HyperOS System Entry](docs/HYPEROS_SYSTEM_ENTRY.md) — Power-button routing and Circle to Search on HyperOS
- [Native Terminal Components](docs/TERMINAL_NATIVE.md) — Building bundled PTY and PRoot components

## Pull Requests and Contributing

External pull requests are closed; only collaborator commits are accepted.

In the AI era, handling external PRs has become harder than before: among the many AI-generated PRs, model capabilities and contributor skill levels vary widely, making it easy for AI slop to slip in. Coupled with a tedious workflow—aligning on architecture, going back and forth in discussions, and still having to review the code and test it ourselves—it is exhausting and costs far more than implementing an issue internally with AI. It is easier to just write it ourselves.

For feature requests, bug reports, or contributions, feel free to share your ideas or **prompts** directly in [Issues](https://github.com/Luy0327/xiaole-ai/issues) and issue comments so AI can read the context and implement them directly. Thank you for your understanding and support!

## Star History

<p align="center">
  <a href="https://www.star-history.com/#Luy0327/xiaole-ai&amp;Date">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=Luy0327/xiaole-ai&amp;type=Date&amp;theme=dark">
      <img src="https://api.star-history.com/svg?repos=Luy0327/xiaole-ai&amp;type=Date" alt="Xiaole Star History" width="800">
    </picture>
  </a>
</p>

## References and Acknowledgements

- [Pi Coding Agent](https://github.com/earendil-works/pi): the main reference for Xiaole's agent runtime, including the agent loop, tool calling, steering, and transcript state management.
- [OmniBot](https://github.com/omnimind-ai/OmniBot): a reference project for AI agents on Android.
- [libxposed API](https://github.com/libxposed/api): the modern Xposed API.
- [Miuix](https://github.com/compose-miuix-ui/miuix): UI component library.

## License

This repository is a derivative work based on [Eta](https://github.com/Mangi-11/Eta) by [蛮吉 (Mangi-11)](https://github.com/Mangi-11), and contains AGPL-3.0 code from [astrbot_plugin_private_companion](https://github.com/menglimi/astrbot_plugin_private_companion). The combined work is released under the **AGPL-3.0** license; the upstream Eta portions remain under **GPL-3.0**. Upstream copyright and license notices are retained. The Eta license text is preserved in [LICENSE-GPL-3.0](LICENSE-GPL-3.0).

Copyright © 2026 [蛮吉 (Mangi-11)](https://github.com/Mangi-11)

See [LICENSE](LICENSE) for details.

<sub>Community: <a href="https://linux.do">LINUX DO</a></sub>
