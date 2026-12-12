# Xiaole

**简体中文** | [English](README_EN.md)

[![GitHub Releases](https://img.shields.io/github/downloads/Luy0327/xiaole-ai/total?label=Downloads)](https://github.com/Luy0327/xiaole-ai/releases) ![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?logo=android&logoColor=white) [![AGPL-3.0](https://img.shields.io/github/license/Luy0327/xiaole-ai)](LICENSE)

Xiaole 是基于 [Eta](https://github.com/Mangi-11/Eta) 二次开发的 Android AI Agent。

## 上游 Eta

Eta 原版提供数字助理入口、Android 设备工具、屏幕与跨应用操作，以及终端 / Linux、Skills、MCP 等 Agent 扩展。

## Xiaole 的二开改动

- **记忆**：独立结构化记忆；小布记忆作为可选来源。
- **陪伴**：扩展酒馆角色能力，加入关系管理、生活记录与主动互动。
- **插件**：新增 DSH 插件宿主，在 Linux / PRoot 的独立 Node 环境中运行，不加载进 Android 主进程。
- **界面与权限**：采用 Xiaole 的 Lumen 界面，并维护本项目的能力分层与操作确认策略。

## 致谢

- [Eta](https://github.com/Mangi-11/Eta)
- [Pi Coding Agent](https://github.com/earendil-works/pi)
- [OmniBot](https://github.com/omnimind-ai/OmniBot)
- [astrbot_plugin_private_companion](https://github.com/menglimi/astrbot_plugin_private_companion)
- [libxposed API](https://github.com/libxposed/api)
- [Miuix](https://github.com/compose-miuix-ui/miuix)

## 文档与下载

[下载 APK](https://github.com/Luy0327/xiaole-ai/releases) · [设备支持与权限](docs/ROOTLESS_SUPPORT.md) · [技术文档](docs/TECHNICAL.md) · [Agent Runtime](docs/AGENT_RUNTIME.md) · [第三方声明](docs/THIRD_PARTY_NOTICES.md)

## 许可证

Xiaole 组合作品按 **AGPL-3.0** 发布；Eta 上游代码保留 **GPL-3.0** 声明。本仓库包含来自 [astrbot_plugin_private_companion](https://github.com/menglimi/astrbot_plugin_private_companion) 的 AGPL-3.0 代码。详见 [LICENSE](LICENSE) 与 [LICENSE-GPL-3.0](LICENSE-GPL-3.0)。
