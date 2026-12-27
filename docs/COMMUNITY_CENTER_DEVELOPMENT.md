# 社区中心 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` or `superpowers:executing-plans` to implement this plan task-by-task. Each task is independently testable.

**Goal:** 建立一个由 GitHub 统一维护、由 xiaole-ai 分模块展示和安装的社区中心，覆盖系统提示词、Skill、MCP、角色卡、应用内插件扩展包和 Root 模块。

**Architecture:** 社区内容以一个 GitHub monorepo 为事实源，仓库中的 manifest、资源和发布产物经过 GitHub Actions 校验后生成固定版本索引。APP 复用现有 `CommunityLibraryStore`、`LibraryRemote`、`LibraryDocuments` 和各模块安装器；社区内容只增加统一目录与适配层，不为每种内容再建一套下载、投稿或审核状态。插件以应用内扩展包分发，与 Skill 共用安装器与运行时，不安装独立 APK。

**Tech Stack:** Kotlin、Jetpack Compose、现有 MIUIX 组件、Room、GitHub HTTPS/Device Flow、GitHub Actions、现有 Skill/MCP/角色卡运行时。

**Spec:** 本文同时作为社区中心的设计规格和实施计划；已有 `docs/COMMUNITY_LIBRARY.md` 只作为迁移参考，新实现以本文的单仓库基线为准。

## Global Constraints

- 产品可见名称只使用 `xiaole-ai` 和 `XiaoLe_Ai`；新增页面、状态和错误文案全部进入英文、简体中文、繁体中文资源。
- 社区中心复用现有 Store、Repository、安装任务和服务调用，不建立平行状态树。
- 社区内容必须先写入临时目录并完整校验，校验失败不得进入正式目录或运行时。
- 所有下载内容都必须绑定固定版本、来源、哈希和许可证；不使用未经校验的最新分支内容。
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

### 当前缺口

- 提示词和 Skill 仍按两个远端库维护，缺少统一的 `kind`、版本、兼容性和权限模型。
- MCP 和角色卡没有接入同一套社区索引、投稿和审核流程。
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
- 预览动作：提示词可应用为系统提示词；Skill 复用 Skills 页 ZIP 安装器；角色卡复用现有角色导入流程；MCP 转成待确认服务器后写入现有 `McpServerRepository`；插件扩展包复用 Skill 安装器，注册来源记为 plugin。
- “我的”聚合：提示词保存项、已安装 Skill、角色、MCP 与插件包按 `kind + id` 去重，并显示本地/已发布状态；提示词与 Skill 的投稿列表来自现有投稿状态。
- 统一索引是唯一数据源：仓库尚未发布条目时显示真实空态，不回退旧双库，不保留平行旧路径。
- 仓库通过构建配置 `MAPLE_COMMUNITY_REPOSITORY=owner/repository` 注入；可以写入根目录 `maple.local.properties` 或构建环境变量；未注入时使用默认仓库 `Luy0327/xiaole-sq`，与当前基线一致。
- 仍需在 `xiaole-sq` 发布 `catalog/index.json` 并迁入旧条目；发布前六类库均显示真实空态。

### 2026-12-25 增补

- 插件以应用内扩展包（来源 `plugin`）安装，Skills 页只列 `builtin`/`user`，插件页只列 `plugin`；两页各自只允许删除本页来源的条目。
- Root 模块页与模块库接入社区 `module` 类型：校验 `module.prop` 与目录声明的 `module_id` 一致后交给检测到的 Root 管理器刷入；重启待生效的模块提供重启入口。
- Skill 库（`SkillLibrary`）保留完整入口：浏览、安装、上传投稿、投稿状态与维护者审核队列；社区中心负责跨类型浏览。
- 六个模块页顶栏统一为一个“社区中心”入口加一个本类库入口；原来页面内的重复“库”卡片已移除，库内容只在库页面展示。
- 插件页与模块页新增“分组设置”：新建分组、把已安装条目移入分组、调整分组顺序；分组独立保存，未归组条目放在“未分组”。
- 插件支持导入 ZIP 与导出 ZIP；模块支持安装 ZIP、导出模块 ZIP 到系统文件选择器，以及原有的导出并分享。

---

### 2026-12-25 插件页融合边界

- 设置和侧栏共用 `AppRoute.Plugins`。插件页只有一套导航栏，分为「扩展包」「运行插件」「插件市场」，三栏分别保留滚动位置。
- 「扩展包」管理本仓库社区协议的 ZIP 包，保留本地分组、导入导出、开关和社区入口。本文中的 `plugin` 条目、`SKILL.md` 和社区目录仅指这种扩展包。
- 「运行插件」管理带 `package.json` 的运行时插件，可导入 `.tgz` 或填写归档地址；安装、配置、启停、日志由应用级 `PluginStore` 管理。「插件市场」浏览可选来源，切换到该栏时按需加载。运行插件不写入 Skill 注册表，也不将扩展包 ZIP 交给运行时宿主。
- 验收时分别测试两类包的安装、重启、停用和移除，确认互不遮挡，任务在离开页面后仍可查看。隐私对话不向插件提供会话目录项、自动消息事件或运行工具；子代理的模型目录与实际执行都应遵守允许的服务商范围。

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
| `system_prompt` | 对话与记忆 → 社区中心 | 系统提示词、预览和适用说明 | 预览后应用或保存 |
| `skill` | Skills → 社区中心 | `SKILL.md`、参考资料、受限脚本 | 交给现有 Skill 安装器 |
| `mcp` | MCP 服务器 → 社区中心 | MCP 连接配置、工具说明、权限声明 | 创建待确认的 MCP 配置 |
| `character` | 角色 → 社区中心 | 角色卡、世界书、头像和许可证 | 交给现有角色导入流程 |
| `plugin` | 扩展管理 → 插件 → 插件库 | 扩展包（SKILL.md + scripts/references/assets） | 复用 Skill 安装器，来源记为 plugin |
| `module` | 模块 → 模块库 | 标准 Magisk/KernelSU/APatch 模块 ZIP | 校验 module.prop 后交给检测到的 Root 管理器刷入 |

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

### 插件扩展包投稿

- 扩展包（`SKILL.md` 与附属目录）与 manifest、示例和许可证一起进入 Pull Request。
- 扩展包 ZIP 由 Actions 或维护者发布到仓库的 GitHub Release 资产。
- manifest 记录 Release URL、SHA-256、版本和来源提交。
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
| `PluginCommunityAdapter` | `AgentSkillsStore` 与 Skill 安装器（来源 plugin） |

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

## 6. 应用内插件扩展包

### 运行形态

- 插件是应用内扩展包，不是独立 APK：以 ZIP 分发，解压后是 `SKILL.md` 与 `scripts/`、`references/`、`assets/`、`evals/` 目录。
- 插件与 Skill 共用同一套安装器、目录（skills 根目录）、注册表与恢复事务，由 `AgentSkillsStore` 安装、启停、分组与删除。
- 插件在注册表里的来源记为 `plugin`（`SkillRegistryEntity.source`），与 `builtin`、`user` 区分：Skills 页只列 `builtin`/`user`，插件页只列 `plugin`。
- 插件随模型运行时按需加载，与 Skill 走同一条解析、引用投影和权限链路；不加载外部 dex，不安装其他应用。

### 目录条目

社区目录里的 `plugin` 条目与 `skill` 条目字段一致：`version` 为 SemVer，`artifacts[0]` 必须是 `application/zip` 的固定提交产物，附 `sha256`、大小、来源仓库与许可证。条目不再要求 APK 包名、版本码、签名证书或宿主 API 字段。

### 安装、更新和回退

1. 在“插件 → 插件库”里浏览社区 `plugin` 条目，下载并校验固定提交、大小与 SHA-256。
2. 复用 Skill 安装器：先落入私有暂存区，校验 `SKILL.md` frontmatter 与目录路径后提交，注册来源记为 `plugin`。
3. 同名插件按来源走与 Skill 相同的替换确认；安装失败由恢复日志回滚到上一可用版本。
4. 插件页按 `plugin` 来源列出已安装插件，可启停、查看说明与移除；离开页面安装任务不中断。
5. 高风险能力沿用运行时既有授权与审批，不在插件安装时自动授予。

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
- [ ] 实现扩展包 ZIP 的路径、大小与 SKILL.md 元数据检查。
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

### Task 5: 实现应用内插件扩展包

**Files:**
- Modify: `agent/skill/`（来源常量、安装器与恢复日志）、`ui/state/AgentSkillsStore.kt`、`ui/screens/plugins/`。

- [x] 插件扩展包复用 Skill 安装器、目录与恢复事务，注册来源记为 `plugin`。
- [x] 插件页只列 `plugin` 来源条目，支持启停与移除；Skills 页不显示插件。
- [x] 社区 `plugin` 条目要求 ZIP 扩展包，安装走同一条替换确认流程。
- [ ] 插件扩展包与 Skill 在运行时按同一规则加载与授权。

### Task 6: 完成公开测试版验收

- [ ] 在 Android 13+ ARM64 真机打开五类社区中心并刷新索引。
- [ ] 下载并安装一个系统提示词、Skill、MCP、角色卡和插件扩展包。
- [ ] 断网打开缓存索引和已安装内容，验证未校验内容不会启用。
- [ ] 提交一个内容条目，完成校验失败、退回、修改和重新审核流程。
- [ ] 升级插件并验证安装失败时回滚到上一可用版本。
- [ ] 验证进程重启、页面离开、重复点击和网络中断时任务状态不丢失。
- [ ] 记录应用版本、设备、系统、仓库提交、操作步骤、截图和未测项。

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
- 插件扩展包下载 → 校验 → 安装器提交 → 启用 → 替换/回滚。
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
- 校验失败、网络失败、权限拒绝、安装取消和安装失败都有真实状态和可执行下一步。
- 未通过大小与 SHA-256 校验的扩展包不会进入正式目录；同名替换必须经用户确认。
- 插件按运行时既有授权加载，不绕过 Skill 的权限与审批链路。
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
- 社区内容按 `system_prompt`、`skill`、`mcp`、`character`、`plugin`、`module` 六类维护。
- 插件是应用内扩展包，与 Skill 共用安装器与运行时，不安装独立 APK。
- 同名插件替换始终经过用户确认，失败时由恢复日志回滚。
- 插件与 Skill 走同一套权限与审批，不自动获得额外能力。
- 现有 Skill/MCP/角色卡运行时继续复用，社区中心只负责目录、审核、下载、校验和版本治理。

---

## Root 模块（`kind: module`）

模块是手机 Root 后可刷入的 Magisk / KernelSU / APatch 模块，与应用内插件不是一回事：

- 产物是标准模块 ZIP（根目录必须有 `module.prop`），不是 APK，也不加载进 xiaole-ai 进程。
- manifest 的 `content` 至少声明 `module_id`（与 ZIP 里的 `module.prop` 一致）与可选的 `root_manager`（`magisk` / `kernelsu` / `apatch`）。
- `artifacts[0].media_type` 必须是 `application/zip`；下载仍走统一的 HTTPS、大小与 SHA-256 校验。
- 安装由 `agent/root/RootModuleStore` 执行：先探测已授权的 Root 管理器，再调用它的 `--install-module` / `module install`；没有 Root 或管理器时如实报告，不假装成功。
- 启停与卸载写 `/data/adb/modules/<id>` 下的 `disable` / `remove` 标记，由管理器在重启时生效；页面显示 `已启用 / 已停用 / 更新待重启 / 卸载待重启` 的真实状态。
- 已安装模块可导出为标准 ZIP 并通过系统分享面板上传；导出只打包普通文件，不跟随符号链接。
- 入口：设置 → 扩展管理 → 模块；社区模块在模块页右上角进入“模块库”。
