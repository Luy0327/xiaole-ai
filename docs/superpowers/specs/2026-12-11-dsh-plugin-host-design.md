# Xiaole DSH Plugin Host Design

**Date:** 2026-12-11

## Goal

让 Xiaole 能识别、安装、管理并通过现有 Linux/PRoot 环境运行 DeepSeek Harness（DSH）插件生态中的服务端 Node 插件，为后续 UI 提供稳定的 Kotlin 数据与操作接口。

## Scope

本阶段支持 DSH npm/Git/local package 的 manifest 识别、profile 级安装与启停管理，以及通过独立 DSH 进程运行插件。插件代码不加载进 Android 主进程，也不把 DSH Web 客户端模块自动转换为 Compose UI。

本阶段明确不支持 `.toolpkg`、`.txplugin`、任意 JavaScript 在 Android 进程内执行，以及 DSH 客户端 UI 的原生重写。

## Architecture

`DshPluginManifestParser` 只负责解析和校验插件包的 `package.json`，识别 `dsh.bundle`、`dsh.client`、入口和 Node 引擎声明，并拒绝不安全或不完整的 manifest。`DshPluginProfileStore` 负责应用私有目录中的 profile 元数据、插件包目录和启用状态；它不执行插件代码。

`DshPluginRuntime` 负责把已确认的 profile 操作转为 Linux/PRoot 中的命令。运行时使用独立 profile 和环境变量，插件由 Node/DSH 子进程加载，Android 侧只管理生命周期、结果和诊断信息。命令构造与进程执行分离，便于无 UI 测试和未来接入现有终端控制器。

Linux 工具链增加一个独立的 DSH profile，依赖现有 Node profile，并在 Linux rootfs 内安装固定版本的 pnpm 与 DSH CLI。这样 DSH 包管理器使用自己的 pnpm，不依赖宿主 Android 或用户手工配置。

## Security Boundaries

- 插件包路径必须位于 Xiaole 私有插件目录或显式允许的导入文件，manifest 相对路径不能逃逸包根目录。
- Android 进程不 `eval`、不反射加载第三方 Java/Kotlin/JavaScript 代码。
- 每个 profile 使用独立目录和 DSH home，默认不共享额外目录。
- `dsh.client` 仅记录能力和入口信息；只有 DSH Web 宿主负责加载浏览器半。
- 失败安装不改变当前已启用 profile；运行失败保留可读诊断。

## Success Criteria

- 能从合法 `package.json` 解析 DSH bundle/client 元数据。
- 能拒绝缺失入口、越界路径、非法声明和不支持的 Node 引擎约束。
- 能生成不依赖 shell 拼接注入的 profile 命令计划。
- 能持久化安装、启用、停用和移除状态。
- 单元测试覆盖解析、路径安全、状态变更和命令构造。

