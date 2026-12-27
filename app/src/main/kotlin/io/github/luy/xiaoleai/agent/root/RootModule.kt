package io.github.luy.xiaoleai.agent.root

import java.io.File
import java.util.zip.ZipFile

/**
 * Root 模块（Magisk / KernelSU / APatch）的纯逻辑：从 ZIP 读 module.prop，生成探测、启停与卸载脚本。
 *
 * 不访问 Android API，也不执行命令；执行仍统一走 [io.github.luy.xiaoleai.agent.device.BoundedRootCommandExecutor]。
 */
internal object RootModule {
    const val MODULES_DIR = "/data/adb/modules"
    const val MODULES_UPDATE_DIR = "/data/adb/modules_update"
    const val PROP_FILE = "module.prop"

    /** ZIP 里允许出现的最大 module.prop 大小；超出视为损坏的模块包。 */
    private const val MAX_PROP_BYTES = 64 * 1024

    internal val ModuleIdRegex = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")

    /** 一个模块 ZIP 的最小识别信息。 */
    internal data class PackageInfo(
        val id: String,
        val name: String,
        val version: String,
        val versionCode: Long,
        val author: String,
        val description: String,
    )

    /**
     * 读取 ZIP 根目录的 module.prop。找不到、id 不合规或文件过大时返回 null，
     * 由调用方给出“不是模块包”的说明。
     */
    fun readPackage(file: File): PackageInfo? = runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.entries().asSequence()
                .firstOrNull { it.name == PROP_FILE || it.name == "./$PROP_FILE" }
                ?: return@runCatching null
            if (entry.size > MAX_PROP_BYTES) return@runCatching null
            val bytes = zip.getInputStream(entry).use { input -> input.readNBytes(MAX_PROP_BYTES + 1) }
            if (bytes.size > MAX_PROP_BYTES) return@runCatching null
            parseProp(bytes.toString(Charsets.UTF_8))
        }
    }.getOrNull()

    /** 解析 module.prop；id 必须是小写字母、数字、下划线和连字符组成的非空值。 */
    fun parseProp(text: String): PackageInfo? {
        val values = linkedMapOf<String, String>()
        text.removePrefix("\uFEFF").lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val separator = line.indexOf('=')
            if (separator <= 0) return@forEach
            val key = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim()
            if (key.isNotEmpty() && key !in values) values[key] = value
        }
        val id = values["id"].orEmpty()
        if (!ModuleIdRegex.matches(id)) return null
        return PackageInfo(
            id = id,
            name = values["name"].orEmpty().ifBlank { id },
            version = values["version"].orEmpty(),
            versionCode = values["versionCode"]?.toLongOrNull() ?: 0L,
            author = values["author"].orEmpty(),
            description = values["description"].orEmpty(),
        )
    }

    /**
     * 一次性探测 Root 管理器、模块目录与启停标记。每行输出 `key=value`：
     * - `bin.<manager>=<path>` 与 `ver.<manager>=<text>`
     * - `metamodule=<id>`
     * - `module.<id>.dir=1` 生效目录存在
     * - `module.<id>.update=1` 待生效的更新目录存在
     * - `module.<id>.disable=1` / `module.<id>.remove=1` 标记
     */
    fun probeScript(ids: Collection<String>): String = buildString {
        append("pick() { n=\"\$1\"; shift; p=\$(command -v \"\$n\" 2>/dev/null); ")
        append("case \"\$p\" in /*) echo \"\$p\"; return 0;; esac; ")
        append("for c in \"\$@\"; do [ -x \"\$c\" ] && { echo \"\$c\"; return 0; }; done; return 1; }\n")
        append("p=\$(pick magisk /debug_ramdisk/magisk /sbin/magisk /system/bin/magisk) && ")
        append("echo \"bin.magisk=\$p\" && echo \"ver.magisk=\$(\"\$p\" -v 2>&1 | head -n 1)\"\n")
        append("p=\$(pick ksud /data/adb/ksud /data/adb/ksu/bin/ksud) && ")
        append("echo \"bin.ksud=\$p\" && echo \"ver.ksud=\$(\"\$p\" -V 2>&1 | head -n 1)\"\n")
        append("p=\$(pick apd /data/adb/apd /data/adb/ap/bin/apd) && ")
        append("echo \"bin.apd=\$p\" && echo \"ver.apd=\$(\"\$p\" -V 2>&1 | head -n 1)\"\n")
        append("if [ -L /data/adb/metamodule ] || [ -d /data/adb/metamodule ]; then ")
        append("t=\$(readlink /data/adb/metamodule 2>/dev/null); [ -n \"\$t\" ] || t=metamodule; ")
        append("echo \"metamodule=\${t##*/}\"; fi\n")
        ids.distinct().filter(ModuleIdRegex::matches).sorted().forEach { id ->
            val module = SystemizerModule.quote("$MODULES_DIR/$id")
            val update = SystemizerModule.quote("$MODULES_UPDATE_DIR/$id")
            append("[ -d $module ] && echo \"module.$id.dir=1\"\n")
            append("[ -d $update ] && echo \"module.$id.update=1\"\n")
            append("[ -e $module/disable ] && echo \"module.$id.disable=1\"\n")
            append("[ -e $module/remove ] && echo \"module.$id.remove=1\"\n")
        }
        append("exit 0")
    }

    internal data class Probe(
        val manager: RootManagerInfo?,
        val modules: Map<String, ModuleState>,
    )

    internal enum class ModuleState {
        /** 没有这个模块。 */
        NONE,

        /** 已安装并启用。 */
        ENABLED,

        /** 已安装但被停用（disable 标记）。 */
        DISABLED,

        /** 有更新目录，重启后生效。 */
        PENDING_UPDATE,

        /** 已标记移除，重启后删除。 */
        PENDING_REMOVAL,
    }

    fun parseProbe(output: String, ids: Collection<String>): Probe {
        val values = mutableMapOf<String, MutableList<String>>()
        output.lineSequence().forEach { line ->
            val separator = line.indexOf('=')
            if (separator <= 0) return@forEach
            values.getOrPut(line.substring(0, separator)) { mutableListOf() }
                .add(line.substring(separator + 1))
        }
        fun first(key: String): String? = values[key]?.firstOrNull()?.takeIf { it.isNotBlank() }
        val manager = when {
            first("bin.magisk") != null -> RootManagerInfo(
                kind = RootManagerKind.MAGISK,
                binary = first("bin.magisk").orEmpty(),
                version = first("ver.magisk").orEmpty(),
                metamodule = null,
            )
            first("bin.ksud") != null -> RootManagerInfo(
                kind = RootManagerKind.KERNELSU,
                binary = first("bin.ksud").orEmpty(),
                version = first("ver.ksud").orEmpty(),
                metamodule = first("metamodule"),
            )
            first("bin.apd") != null -> RootManagerInfo(
                kind = RootManagerKind.APATCH,
                binary = first("bin.apd").orEmpty(),
                version = first("ver.apd").orEmpty(),
                metamodule = null,
            )
            else -> null
        }
        val flag = { key: String -> values[key].orEmpty().any { it == "1" } }
        val modules = ids.distinct().associateWith { id ->
            when {
                flag("module.$id.remove") -> ModuleState.PENDING_REMOVAL
                flag("module.$id.update") -> ModuleState.PENDING_UPDATE
                flag("module.$id.disable") -> ModuleState.DISABLED
                flag("module.$id.dir") -> ModuleState.ENABLED
                else -> ModuleState.NONE
            }
        }
        return Probe(manager, modules)
    }

    /**
     * 启停：写/删 disable 标记。更新目录存在时同步处理更新目录里的副本，
     * 否则重启后更新生效时会把刚才的选择覆盖回去。
     */
    fun setEnabledScript(id: String, enabled: Boolean): String {
        val module = SystemizerModule.quote("$MODULES_DIR/$id")
        val update = SystemizerModule.quote("$MODULES_UPDATE_DIR/$id")
        val action = if (enabled) {
            "rm -f \"\$d/disable\""
        } else {
            "touch \"\$d/disable\""
        }
        return "found=0; for d in $module $update; do [ -d \"\$d\" ] || continue; found=1; $action || exit 1; done; " +
            "[ \"\$found\" = 1 ] || { echo 'module not installed' >&2; exit 1; }; echo ${if (enabled) "enabled" else "disabled"}"
    }

    /**
     * 安全模式：把所有仍启用的模块打上 disable 标记。
     * 只处理 [ids] 中当前未停用的模块，调用方负责记录这次被停用的集合，关闭时原样恢复。
     */
    fun disableAllScript(ids: Collection<String>): String = buildString {
        append("changed=\n")
        ids.distinct().filter(ModuleIdRegex::matches).sorted().forEach { id ->
            val module = SystemizerModule.quote("$MODULES_DIR/$id")
            val update = SystemizerModule.quote("$MODULES_UPDATE_DIR/$id")
            append("hit=0; for d in $module $update; do [ -d \"\$d\" ] || continue; hit=1; ")
            append("[ -e \"\$d/disable\" ] || { touch \"\$d/disable\" || exit 1; }; done; ")
            append("[ \"\$hit\" = 0 ] || echo \"$id\"\n")
        }
        append("exit 0")
    }

    /**
     * 卸载：更新目录直接删除，生效目录打 remove 标记，重启后由管理器清理。
     * 只有更新目录（尚未重启生效）的模块也算卸载成功，不能报“未安装”。
     */
    fun removeScript(id: String): String {
        val module = SystemizerModule.quote("$MODULES_DIR/$id")
        val update = SystemizerModule.quote("$MODULES_UPDATE_DIR/$id")
        return "had=0; if [ -d $update ]; then rm -rf $update || exit 1; had=1; fi; " +
            "if [ -d $module ]; then touch $module/remove || exit 1; had=1; fi; " +
            "if [ \"\$had\" = 1 ]; then echo removed; else echo 'module not installed' >&2; exit 1; fi"
    }

    /** 已安装模块的目录列表；输出每行一个 id，用于发现不是从社区安装的模块。 */
    val LIST_SCRIPT: String =
        "for d in $MODULES_DIR/*; do [ -d \"\$d\" ] || continue; [ -f \"\$d/$PROP_FILE\" ] || continue; " +
            "echo \"\${d##*/}\"; done; exit 0"

    /** 读取一个模块的 module.prop 原文；调用方负责解析。 */
    fun readPropScript(id: String): String {
        val file = SystemizerModule.quote("$MODULES_DIR/$id/$PROP_FILE")
        return "if [ -f $file ]; then cat $file; else echo 'module not installed' >&2; exit 1; fi"
    }

    /** Root 管理器安装 ZIP 的命令；与 Systemizer 使用同一套调用方式。 */
    fun installCommand(manager: RootManagerInfo, zipPath: String): String = manager.installCommand(zipPath)
}
