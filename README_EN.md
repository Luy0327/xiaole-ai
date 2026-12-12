# Xiaole

[简体中文](README.md) | **English**

[![GitHub Releases](https://img.shields.io/github/downloads/Luy0327/xiaole-ai/total?label=Downloads)](https://github.com/Luy0327/xiaole-ai/releases) ![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?logo=android&logoColor=white) [![AGPL-3.0](https://img.shields.io/github/license/Luy0327/xiaole-ai)](LICENSE)

Xiaole is an Android AI agent forked from [Eta](https://github.com/Mangi-11/Eta).

## Upstream Eta

Eta provides an Android assistant entry point, device tools, screen and cross-app actions, plus agent extensions such as terminal / Linux, Skills, and MCP.

## What Xiaole Changes

- **Memory**: Xiaole-managed structured memory, with Xiaobu Memory as an optional source.
- **Companionship**: Adds relationship management, life records, and proactive interactions to character support.
- **Plugins**: Adds a DSH plugin host. Plugins run in an isolated Node environment inside Linux / PRoot, outside the Android main process.
- **UI and permissions**: Introduces Xiaole’s Lumen UI and maintains this project’s capability tiers and action-confirmation policy.

## Acknowledgements

- [Eta](https://github.com/Mangi-11/Eta)
- [Pi Coding Agent](https://github.com/earendil-works/pi)
- [OmniBot](https://github.com/omnimind-ai/OmniBot)
- [astrbot_plugin_private_companion](https://github.com/menglimi/astrbot_plugin_private_companion)
- [libxposed API](https://github.com/libxposed/api)
- [Miuix](https://github.com/compose-miuix-ui/miuix)

## Docs and Downloads

[Download APK](https://github.com/Luy0327/xiaole-ai/releases) · [Device support and permissions](docs/ROOTLESS_SUPPORT.md) · [Technical docs](docs/TECHNICAL.md) · [Agent Runtime](docs/AGENT_RUNTIME.md) · [Third-party notices](docs/THIRD_PARTY_NOTICES.md)

## License

The combined Xiaole work is released under **AGPL-3.0**. Upstream Eta code retains its **GPL-3.0** notices. This repository also includes AGPL-3.0 code from [astrbot_plugin_private_companion](https://github.com/menglimi/astrbot_plugin_private_companion). See [LICENSE](LICENSE) and [LICENSE-GPL-3.0](LICENSE-GPL-3.0).
