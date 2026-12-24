# 社区中心 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` or `superpowers:executing-plans` to implement this plan task-by-task. Each task is independently testable.

**Goal:** 建立一个由 GitHub 统一维护、由 xiaole-ai 分模块展示和安装的社区中心，覆盖系统提示词、Skill、MCP、角色卡和独立 APK 插件。

**Architecture:** 社区内容以一个 GitHub monorepo 为事实源，仓库中的 manifest、资源和发布产物经过 GitHub Actions 校验后生成固定版本索引。APP 复用现有 `CommunityLibraryStore`、`LibraryRemote`、`LibraryDocuments` 和各模块安装器；社区内容只增加统一目录与适配层，不为每种内容再建一套下载、投稿或审核状态。可执行插件使用独立 APK，通过受控 Binder/Intent 与 xiaole-ai 通信，禁止加载进主应用进程。

**Tech Stack:** Kotlin、Jetpack Compose、现有 MIUIX 组件、Room、GitHub HTTPS/Device Flow、GitHub Actions、Android PackageInstaller、Binder/Intent、现有 Skill/MCP/角色卡运行时。

**Spec:** 本文同时作为社区中心的设计规格和实施计划；已有 `docs/COMMUNITY_LIBRARY.md` 只作为迁移参考，新实现以本文的单仓库基线为准。

## Global Constraints

- 产品可见名称只使用 `xiaole-ai` 和 `XiaoLe_Ai`；新增页面、状态和错误文案全部进入英文、简体中文、繁体中文资源。
- 社区中心复用现有 Store、Repository、安装任务和服务调用，不建立平行状态树。
- 社区内容必须先写入临时目录并完整校验，校验失败不得进入正式目录或运行时。
- 所有下载内容都必须绑定固定版本、来源、哈希和许可证；不使用未经校验的最新分支内容。
- 独立 APK 插件不进入 xiaole-ai 主进程，不直接访问 xiaole-ai 的 Room 数据库、模型密钥或账户凭据。
- 发布前至少通过 `./gradlew :app:compileDebugKotlin`、`./gradlew :app:lintDebug`、`./gradlew :app:testDebugUnitTest`、`./gradlew :app:assembleDebug` 和 `scripts/check-i18n.py`。
- 不保留已决定退出的旧社区双库业务分支；迁移完成后只保留一个社区仓库和一套索引、下载、审核状态。

---

## 1. 当前基础与缺口

### 已有能力

- `data/library/CommunityLibraryStore.kt`：应用级社区状态、索引刷新、下载任务、GitHub 账号和投稿状态。
- `data/library/LibraryRemote.kt`：GitHub 索引、正文、Skill 下载以及投稿/审核操作。
- `data/library/LibraryDocuments.kt`：提示词和 Skill 文档解析、校验与归档。
- `agent/skill/SkillPackageInstaller.kt`：临时目录校验、替换确认、安装日志和恢复日志。
- `agent/mcp/`：HTTP、SSE、stdio MCP 客户端、工具目录和逐工具策略。
- `agent/roleplay/`：角色卡、PNG 元数据、世界书和角色私有记忆。
- `ui/screens/library/`、`ui/screens/mcp/`、角色页面和 `AppRoute`：已有模块入口可以承载对应的社区中心。
- 应用已有 `REQUEST_INSTALL_PACKAGES` 和 PackageInstaller 相关链路，可复用系统安装确认模式。

### 当前缺口

- 提示词和 Skill 仍按两个远端库维护，缺少统一的 `kind`、版本、兼容性和权限模型。
- MCP 和角色卡没有接入同一套社区索引、投稿和审核流程。
- 没有独立 APK 插件 manifest、SDK 版本、签名校验和宿主通信协议。
- 社区审核结果、安装状态、版本回退和安全诊断还没有统一的数据结构。
- 现有社区文档和旧库入口可能包含历史方案；迁移后必须清除旧入口和过期说明。

### 当前实现进度（2026-12-24）

- 已完成统一 item manifest 的 Kotlin 模型、五类内容映射、SemVer/来源/HTTPS/SHA-256/插件元数据校验。
- 已完成从注入仓库读取 `catalog/index.json` 的远端访问层，并拒绝旧 schema、无固定提交和无效条目。
- 已完成应用私有目录中的原子索引缓存、损坏缓存丢弃和写入前完整校验。
- 已完成社区产物的 HTTPS/大小/SHA-256 校验、下载预算、凭据不转发和私有文件缓存。
- 已将统一索引刷新状态接入现有 `CommunityLibraryStore.catalog`，与原有提示词/Skill 状态共用一个 App 级 Store。
- 已将社区产物下载、校验、缓存和失败状态接入 `CommunityLibraryStore.artifactTask`。
- 五类内容各有独立路由（`PromptCommunity`、`SkillCommunity`、`McpCommunity`、`CharacterCommunity`、`PluginCommunity`），进入后只有“预览 / 我的”，不再先选类型。
- 共享页面与 Store：五类复用同一套加载/错误/空态、来源与许可证详情、哈希与兼容性展示；下载与校验仍由 App 级 `CommunityLibraryStore` 持有。
- 预览动作：提示词可应用为系统提示词；Skill 复用 Skills 页 ZIP 安装器；角色卡复用现有角色导入流程；MCP 转成待确认服务器后写入现有 `McpServerRepository`；插件 APK 交给系统 PackageInstaller 确认安装，不载入宿主进程。
- “我的”聚合：提示词保存项、已安装 Skill、角色、MCP 与插件包按 `kind + id` 去重，并显示本地/已发布状态；提示词与 Skill 的投稿列表来自现有投稿状态。
- 统一索引尚未发布时，页面回退读取旧 `Maple_Prompts` 与 `Maple_Skills` 索引并投影成同一类型；统一索引出现后以统一索引为准。
- 仓库通过构建配置 `MAPLE_COMMUNITY_REPOSITORY=owner/repository` 注入；可以写入根目录 `maple.local.properties` 或构建环境变量。未配置时 APP 明确显示未配置，不会请求猜测地址。
- 仍需在 `xiaole-sq` 发布 `catalog/index.json` 并迁入旧条目；迁移前旧库只提供提示词与 Skill，MCP、角色卡、插件在统一索引发布前为空。

---

## 2. 社区仓库基线

社区中心使用一个 GitHub monorepo。仓库名称由维护者确定，本文只约定结构和协议。

```text
catalog/
  categories.json
  index.json
  schema/
    item-manifest.schema.json
    plugin-manifest.schema.json

prompts/<item-id>/
  manifest.json
  prompt.md
  preview.md

skills/<item-id>/
  manifest.json
  SKILL.md
  references/
  scripts/

mcp/<item-id>/
  manifest.json
  README.md
  config.json

characters/<item-id>/
  manifest.json
  character.json
  assets/

plugins/<item-id>/
  manifest.json
  README.md
  source/
  examples/

scripts/
  validate_catalog.py
  build_index.py
  validate_packages.py
  inspect_apk.py
```

### 内容分类

| `kind` | APP 入口 | 正式内容 | 默认安装动作 |
| --- | --- | --- | --- |
| `system_prompt` | 对话与上下文 → 社区中心 | 系统提示词、预览和适用说明 | 预览后应用或保存 |
| `skill` | Skills → 社区中心 | `SKILL.md`、参考资料、受限脚本 | 交给现有 Skill 安装器 |
| `mcp` | MCP 服务器 → 社区中心 | MCP 连接配置、工具说明、权限声明 | 创建待确认的 MCP 配置 |
| `character` | 角色 → 社区中心 | 角色卡、世界书、头像和许可证 | 交给现有角色导入流程 |
| `plugin` | 扩展与自动化 → 社区中心 | 独立 APK、插件 manifest、SDK 版本和权限 | 校验后交给系统安装确认 |

旧的提示词库和 Skill 库内容可以迁移到这个目录，但迁移后不再保留“双库分别刷新、分别投稿、分别审核”的运行逻辑。

---

## 3. 统一 manifest 和索引

每个条目必须有 `manifest.json`。内容类型特有字段放在 `content` 中，公共字段保持一致。

### 公共字段

```json
{
  "schema": "xiaole.community.item.v1",
  "id": "example-item",
  "kind": "skill",
  "title": "Example Skill",
  "summary": "One-line description",
  "version": "1.0.0",
  "author": {
    "name": "Author",
    "url": "https://github.com/example"
  },
  "license": "MIT",
  "tags": ["workflow"],
  "minAppVersion": "3.1.1",
  "compatibility": {
    "androidMinSdk": 33,
    "agentApi": "v1"
  },
  "permissions": [],
  "artifacts": [],
  "source": {
    "repository": "owner/repository",
    "commit": "<fixed-commit>"
  },
  "updatedAt": "2026-12-23T00:00:00Z"
}
```

### 约束

- `id` 只允许小写字母、数字、连字符和下划线，并在同一 `kind` 内唯一。
- `version` 使用 SemVer；同一条目禁止覆盖已有版本。
- `minAppVersion`、`agentApi` 和权限声明必须在 APP 展示给用户。
- `artifacts` 的每一项包含固定 URL、大小、SHA-256、媒体类型和用途。
- `license` 必须与仓库中的许可证文件或明确的第三方许可证匹配。
- 角色卡必须经过现有 `CharacterCardCodec` 和 PNG 元数据兼容性检查。
- Skill 必须经过现有 frontmatter、目录穿越、文件数量、大小和许可证检查。
- MCP 配置必须声明传输方式、服务地址或 stdio 启动命令、工具范围和所需权限。
- 插件必须额外声明 Android 包名、APK 版本、签名证书摘要、宿主 API 版本和所需 Android 权限。

`catalog/index.json` 由 Actions 生成，不允许人工直接修改。索引按 `kind`、分类、更新时间和版本组织，并记录生成时使用的固定提交。

---

## 4. GitHub 投稿与审核

### 投稿流程

1. APP 从本地内容生成 manifest 和投稿包。
2. 用户通过现有 GitHub Device Flow 登录；浏览和下载仍不要求登录。
3. APP Fork 社区仓库并创建投稿分支。
4. APP 提交对应分类目录、manifest、正文、预览和必要资源。
5. GitHub Actions 自动运行 schema、许可证、路径、哈希、大小、敏感字段和兼容性检查。
6. 校验成功后添加 `needs-review`；失败后添加 `needs-changes` 并把可执行修复原因写入检查结果。
7. 维护者在 APP 或 GitHub 中审核、合并、退回或关闭投稿。
8. 合并后 Actions 生成固定提交的索引；需要二进制发布时同时生成 GitHub Release 资产。

### 审核状态

```text
draft → checks_failed
draft → needs_review → accepted
needs_review → needs_changes → needs_review
needs_review → rejected
accepted → withdrawn
```

审核结果必须保存：审核人、时间、对应提交、检查报告、退回原因和适用版本。APP 不把 `accepted` 当作运行时安全许可，安装前仍执行本地校验。

### 二进制插件投稿

- 源码、manifest、示例和许可证进入 Pull Request。
- APK 由 Actions 或维护者发布到仓库的 GitHub Release 资产。
- manifest 记录 Release URL、SHA-256、包名、版本号和签名证书摘要。
- APP 只下载 manifest 指向的固定资产，不下载分支最新文件。

---

## 5. APP 社区中心架构

### 数据层

扩展现有 `CommunityLibraryStore`，使它成为唯一的社区状态入口：

- `CommunityCatalogState`：索引、分类、刷新状态、错误、缓存时间和固定提交。
- `CommunityItem`：公共 manifest 的本地模型。
- `CommunitySubmission`：投稿分支、Pull Request、检查状态、审核评论和最后提交。
- `CommunityInstallTask`：下载、校验、等待确认、安装、失败、取消和回退状态。
- `CommunityArtifactVerifier`：URL、大小、SHA-256、许可证、manifest 和包类型校验。

每种内容通过适配器接入已有模块，而不是复制下载逻辑：

| 适配器 | 复用的现有模块 |
| --- | --- |
| `SystemPromptCommunityAdapter` | 系统提示词和 `Prefs` |
| `SkillCommunityAdapter` | `SkillPackageInstaller` |
| `McpCommunityAdapter` | `McpServerManager`、`McpServerToolPolicy` |
| `CharacterCommunityAdapter` | `CharacterCardCodec`、角色导入流程 |
| `PluginCommunityAdapter` | PackageInstaller、插件仓库和权限代理 |

### UI

- 在系统提示词、Skills、MCP、角色和扩展页面内分别增加同一交互模式的“社区中心”入口。
- 列表显示标题、作者、版本、许可证、兼容性、权限、安装状态和更新时间。
- 详情页显示预览、完整权限、来源提交、检查结果、版本历史和安装/更新/回退动作。
- 下载、校验和安装使用真实阶段与进度，失败显示服务端或系统返回的可执行原因。
- 任何需要确认的动作使用现有 `GlassDialog`、`DialogActions` 和审批流程。
- 不新增平行的社区总状态页；公共索引由应用级 Store 持有，模块页面只投影对应 `kind`。

### 缓存和离线

- 首次打开先显示本地索引，再异步刷新远端索引。
- 缓存必须记录固定提交、生成时间和校验状态。
- 断网时允许浏览已缓存索引和已经下载的内容；未完成校验的内容不可安装或启用。
- 远端索引变化只追加新版本，不静默替换已安装版本。

---

## 6. 独立 APK 插件协议

### 运行形态

- 插件作为独立 APK 安装，使用独立 Android UID 和独立进程。
- xiaole-ai 不加载插件 dex，不反射调用插件内部类，不把插件代码放入主 APK。
- 插件自身的 Android 权限由系统安装流程授予；宿主能力由 xiaole-ai 的 capability broker 单独控制。
- 插件不得直接访问 xiaole-ai 的 Room、文件私有目录、模型密钥、会话令牌或账户凭据。

### manifest 增量字段

```json
{
  "schema": "xiaole.community.plugin.v1",
  "packageName": "io.example.xiaole.plugin",
  "apkVersionCode": 1,
  "apkVersionName": "1.0.0",
  "signingCertificateSha256": "<certificate-digest>",
  "hostApi": "xiaole.plugin.v1",
  "androidPermissions": [],
  "capabilities": ["work.read", "work.write"],
  "artifact": {
    "url": "<fixed-release-asset>",
    "sha256": "<apk-sha256>"
  }
}
```

### Binder/Intent 会话

协议至少提供以下操作：

- `getPluginInfo()`：返回插件 ID、版本、宿主 API 版本和能力声明。
- `openSession(capabilities, sessionToken)`：由宿主签发短生命周期会话令牌。
- `invoke(requestId, operation, payload)`：调用已授权能力。
- `cancel(requestId)`：取消长任务。
- `closeSession()`：释放会话和插件资源。

宿主统一返回结构化结果：

```text
success
plugin_not_installed
signature_mismatch
api_incompatible
permission_denied
invalid_request
timeout
crashed
cancelled
internal_error
```

第一期能力只允许通过显式 capability 暴露，例如作品读写、社区内容读取、受限文件操作、受限 MCP 调用。插件不能请求“全部工具”或通用数据库访问。

### 安装、更新和回退

1. 下载 manifest 和 APK。
2. 校验固定提交、文件大小、SHA-256、包名、版本号和签名证书摘要。
3. 展示 Android 权限、宿主能力和来源提交。
4. 交给系统 PackageInstaller，由用户确认。
5. 安装完成后执行 `getPluginInfo()` 和最小健康检查。
6. 健康检查失败时停用插件并保留旧版本。
7. 更新失败时回退到上一可用版本；卸载时清理宿主会话和授权记录。

高风险权限（无障碍、悬浮窗、安装其他 APK、设备管理、短信/通话、后台定位等）默认不自动通过社区检查，必须在详情页明确展示并由用户单独确认。

---

## 7. 实施任务

### Task 1: 固定社区协议和仓库校验

**Files:**
- Create: 社区仓库的 `catalog/`、各类 `manifest.schema.json` 和 `scripts/validate_*.py`。
- Modify: `docs/COMMUNITY_LIBRARY.md`，改为迁移说明并链接本文。

**Interfaces:**
- Produces: `catalog/index.json`、公共 item manifest schema、plugin manifest schema、校验错误码。

- [ ] 定义五类 `kind` 和公共字段。
- [ ] 定义每类内容的必填字段、许可证、大小和兼容性约束。
- [ ] 实现路径穿越、重复 ID、版本覆盖、哈希错误和许可证缺失检查。
- [ ] 实现 APK 包名、版本、签名摘要和高风险权限检查。
- [ ] 用 GitHub Actions 生成固定提交索引。
- [ ] 为每类内容增加通过、失败和重复提交测试样例。

### Task 2: 合并 APP 社区数据层

**Files:**
- Modify: `data/library/CommunityLibraryStore.kt`、`LibraryRemote.kt`、`LibraryDocuments.kt`。
- Create: `data/library/CommunityCatalogModels.kt`、`CommunityArtifactVerifier.kt` 和安装任务模型。

- [ ] 将双库索引改为单索引、多 `kind` 查询。
- [ ] 统一缓存固定提交、刷新状态、错误和下载进度。
- [ ] 所有下载先写临时目录，校验通过后再交给模块适配器。
- [ ] 统一投稿、审核、取消、重试和失败恢复状态。
- [ ] 添加旧内容迁移；迁移完成后删除双库专用分支。

### Task 3: 接入五类社区中心

**Files:**
- Modify: `ui/screens/library/`、Skills、MCP、角色和扩展相关页面。
- Modify: `ui/navigation/AppRoute.kt` 和现有各模块 Store/Repository。

- [ ] 为五类入口复用同一列表、详情、下载和错误组件。
- [ ] 接入系统提示词、Skill、MCP、角色卡的现有安装/导入流程。
- [ ] 显示版本、兼容性、许可证、权限、来源提交和校验结果。
- [ ] 确保离开页面不会中断应用级下载任务。
- [ ] 补齐英文、简体中文、繁体中文资源和深浅色状态。

### Task 4: 实现投稿和审核闭环

**Files:**
- Modify: `GitHubAccount.kt`、`LibraryRemote.kt`、`CommunityLibraryStore.kt`。
- Modify: 社区仓库的 Pull Request Actions 和审核脚本。

- [ ] 使用现有 GitHub Device Flow 创建 Fork、分支和 Pull Request。
- [ ] 将自动检查结果映射成 `needs-review`、`needs-changes`、`accepted`、`rejected`。
- [ ] 支持维护者查看检查报告、退回原因和再次提交。
- [ ] 投稿成功后显示固定提交、审核状态和可下载版本。
- [ ] 对失败的 GitHub 操作保留用户草稿，不重复创建同一投稿。

### Task 5: 实现独立 APK 插件运行时

**Files:**
- Create: `agent/plugin/`、`data/plugin/` 和 `ui/screens/plugin/`。
- Modify: `AndroidManifest.xml`、PackageInstaller 入口和权限/审批基础设施。

- [ ] 定义 `xiaole.plugin.v1` Binder/Intent 协议和结构化错误码。
- [ ] 实现插件发现、包名/签名/版本校验和安装确认。
- [ ] 实现 capability broker、短生命周期会话令牌和逐项授权。
- [ ] 实现插件健康检查、超时、崩溃隔离、停用、更新和回退。
- [ ] 确认主应用不加载插件代码、不共享私有数据库、不暴露模型密钥。
- [ ] 用测试 APK 验证安装取消、签名错误、API 不兼容、插件崩溃和回退。

### Task 6: 完成公开测试版验收

- [ ] 在 Android 13+ ARM64 真机打开五类社区中心并刷新索引。
- [ ] 下载并安装一个系统提示词、Skill、MCP、角色卡和独立 APK 插件。
- [ ] 断网打开缓存索引和已安装内容，验证未校验内容不会启用。
- [ ] 提交一个内容条目，完成校验失败、退回、修改和重新审核流程。
- [ ] 升级插件、故意触发健康检查失败并验证旧版本仍可用。
- [ ] 验证进程重启、页面离开、重复点击和网络中断时任务状态不丢失。
- [ ] 记录 APK 版本、设备、系统、仓库提交、操作步骤、截图和未测项。

---

## 8. 测试计划

### 单元测试

- manifest schema、SemVer、分类映射、许可证和权限解析。
- SHA-256、固定提交、缓存命中、断点失败和临时目录回滚。
- 投稿状态机、重复投稿去重、审核状态投影和错误消息。
- Skill、MCP、角色卡适配器的成功、拒绝和回滚路径。
- 插件协议编解码、capability broker、会话令牌过期、超时和结构化错误。

### 集成测试

- GitHub 索引刷新 → APP 缓存 → 详情页 → 下载 → 校验 → 安装/导入。
- 校验失败 → 错误展示 → 重试；网络断开 → 缓存继续可用。
- 投稿 → Actions 失败 → 修改 → 再次提交 → 审核通过 → 索引出现。
- 插件 APK 下载 → 系统安装确认 → Binder 健康检查 → 工具调用 → 回退。
- 进程被杀、重新启动和页面离开期间，应用级任务仍保持正确状态。

### 发布检查

```sh
./gradlew :app:compileDebugKotlin
./gradlew :app:lintDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
python3 scripts/check-i18n.py
```

## 9. 验收标准

- APP 中五个模块都有可到达的社区中心入口，且使用同一个索引和任务状态源。
- 用户无需登录即可浏览和下载；投稿和审核需要 GitHub 登录。
- 所有下载内容都能展示来源、版本、许可证、哈希和兼容性。
- 校验失败、网络失败、权限拒绝、安装取消和插件崩溃都有真实状态和可执行下一步。
- 未经用户确认的 APK 不会安装；未通过签名/哈希校验的 APK 不会交给系统安装器。
- 插件崩溃不会使 xiaole-ai 主进程崩溃，插件也不能直接读取主应用私有数据。
- 已安装内容可以查看版本、停用、更新和回退。
- 社区中心不破坏现有 Skill、MCP、角色卡和系统提示词的本地导入流程。

## 10. 清理清单与默认决策

在实现前先列出并确认以下历史内容，确认后再删除，不保留平行兼容方案：

- 旧提示词页的“提示词库”页签、旧 Skills 页的 Skill 库入口，以及它们与五类独立库重复的浏览/投稿路径（待确认后删除）。
- 旧的提示词库与 Skill 库双索引、双投稿和双审核逻辑（统一索引发布后再删除）。
- 只适用于旧库的文案、路由、测试和文档链接。
- 没有 manifest、版本、哈希或许可证的旧下载入口。
- 任何把社区内容直接写入正式目录、跳过临时校验或静默替换版本的路径。

默认决策：

- 社区仓库采用单一 monorepo。
- 社区内容按 `system_prompt`、`skill`、`mcp`、`character`、`plugin` 五类维护。
- 可执行插件采用独立 APK，不支持主应用进程内加载。
- APK 安装始终经过系统 PackageInstaller 和用户确认。
- 第一版插件只通过明确的 capability broker 访问宿主能力。
- 现有 Skill/MCP/角色卡运行时继续复用，社区中心只负责目录、审核、下载、校验和版本治理。
