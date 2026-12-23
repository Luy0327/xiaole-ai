# 单手机验收检查表（V1.0 第 3.2 节）

**依据**：`docs/XIAOLE_AI_AGI_PLAN.md`（V1.0，2026-12-15）第 3.2、7 节
**代码基线**：本次会话完成的实现，包名 `io.github.luy.xiaoleai`
**状态**：所有步骤的代码已编译通过，**尚未在真机执行**（本机 Bionic 环境的 AAPT2 无法启动，无法打包/安装与跑 Robolectric）。验收时逐项如实记录结果、设备环境、安装包版本。

## 0. 前置条件

- 普通未 Root 的 Android 13+ ARM64 手机，安装 xiaole-ai 安装包
- 已配置可用的生成模型服务商（模型需要支持工具调用）
- 可选的断网测试：飞行模式或关闭 Wi‑Fi/移动数据

## 1. 单手机验收步骤

| # | 操作 | 预期结果 | 代码入口 | 真机结果 |
| --- | --- | --- | --- | --- |
| 1 | 新建对话，发送“做一个原创跳跃小游戏，手机能玩” | 模型调用 `show_work` 创建作品；对话出现作品卡片（标题、版本、打开按钮）；侧栏「作品」出现同名条目 | `agent/work/WorkToolExecutor.kt`、`ui/components/chat/WorkCard.kt` | 待验 |
| 2 | 观察模型是否自动调用 `check_work` | 返回页面尺寸、控制台/加载错误、可选脚本结果与截图；模型依据截图继续修正 | `agent/work/WorkChecker.kt`、`agent/work/WorkCheckHost.kt` | 待验 |
| 3 | 若有错误，模型再次 `show_work`（带 `work_id`、`base_version`、完整文件清单） | 追加新版本，旧版本保留；对话出现新版本作品卡片 | `WorkToolExecutor.show`、`WorkRepository.appendVersionChecked` | 待验 |
| 4 | 点作品卡片「打开」 | 进入作品详情，WebView 运行当前版本；触摸/键盘可控 | `ui/screens/works/WorkDetailScreen.kt`、`ui/components/work/WorkPlayer.kt` | 待验 |
| 5 | 在作品详情点「继续修改」 | 回到原对话，输入框预填“继续修改作品《…》第 N 版：”，可继续提要求 | `WorkDetailScreen`、`AgentAppState.openConversationWithDraft` | 待验 |
| 6 | 新会话中要求“把上次那个跳跃游戏加两关” | 模型先 `works_list` 找到作品，`work_read` 读当前文件与版本号，再 `show_work` 以 `base_version` 提交完整新版 | `WorkToolCatalog`（list/read/schema）、模型指引 | 待验 |
| 7 | 在详情页版本列表点旧版本，点「恢复此版本」并确认 | 复制旧版成新版本 N+1，当前版本指向它；旧版本都在列表中；作品数据（localStorage）保持 | `WorkRepository.restoreVersion`、`WorkDetailScreen` | 待验 |
| 8 | 杀进程重启，打开侧栏「作品」 | 作品与全部版本仍在；卡片/详情可再次打开 | Room `works` 表、JSON/DB 持久化 | 待验 |
| 9 | 飞行模式打开已缓存的作品 | 页面全部文件由本地 `shouldInterceptRequest` 提供，外部请求被拒绝，仍可运行 | `agent/work/WorkWeb.kt` | 待验 |
| 10 | 打开作品后试玩触控（可选） | 触摸、拖动、按钮响应正常；作品内数据（localStorage）重启后仍在 | 作品 WebView 的 DOM storage + 独立子域 | 待验 |

## 2. 结果记录要求

每项记录：

- 安装包版本与构建号（`app/build.gradle.kts`）、设备型号与系统版本、是否开启 Root/无障碍
- 操作步骤、实际结果、未测项
- 若有失败：保存截图、对话记录、工具调用结果（含 `check_work` 的 `errors` 与 `script`）

开发侧自动化测试与真机复测的结果分开记录。

## 3. 当前已知局限与待补

1. **作品数据**：播放器每 1.5 秒（及页面隐藏/离开）把 localStorage 镜像到 `work_data`，备份恢复后会作为种子注入页面；`check_work` 脚本直接改 localStorage 不会同步回 `work_data`。
2. **自动修复依赖模型**：没有“一键自动测试并修复”的独立按钮；`check_work` 的脚本要模型给出，触控测试靠模型构造的 script。
3. **检查工具未真机验证**：`WorkCheckHost` 复用私有渲染面，若某机型的 `BrowserLiveSurfaceHost` 无法启动，`check_work` 会返回 `WORK_CHECK_UNAVAILABLE`（明确说明不是 bug）。
4. **版本冲突会另存作品**：`WORK_VERSION_CONFLICT` 时把候选文件另存为独立作品并保留当前版本，需模型/用户合并；测试前建议避免两处同时改同一作品。
5. **WebView 外部资源**：`WorkWeb` 拒绝一切外部请求，作品必须是自包含 HTML/CSS/JS；含外链 CDN 的作品离线/在线都打不开。
6. **多文件仅通过相对路径**：`index.html` 引用 `style.css` / `game.js` 可工作；无打包工具、无 `import` 映射。
7. **用户数据与作品**：删除对话不会删除作品（`works.conversation_id` 无外键级联）；但“回到原对话”会因会话不存在而不可用。

## 4. 其它验收组合（未开始）

| 组合 | 状态 |
| --- | --- |
| 双手机（小乐 Link） | 未实现：无 Link 客户端、配对、加密连接、缓存与待发消息 |
| 手机和电脑 | 未实现：无电脑扩展端 |
| 多设备 | 未实现：无设备注册/授权、跨设备调度、主脑换机交接 |
| 进化实验室 | 首个记忆召回排序实验已实现（隔离副本、对照样例、反例、确认后采用、可回退） |
| 升级继承 | 整库备份已扩展到作品、经验、任务、结构化记忆、会话目标；技能、定时任务、作品 localStorage 未覆盖 |
