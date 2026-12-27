package io.github.luy.xiaoleai.data.library

import java.net.URI
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal enum class CommunityItemKind(val wireValue: String) {
    SystemPrompt("system_prompt"),
    Skill("skill"),
    Mcp("mcp"),
    Character("character"),
    Plugin("plugin"),

    /** 手机 Root 后可刷入的模块（Magisk / KernelSU / APatch 模块 ZIP）。 */
    Module("module"),
    ;

    companion object {
        fun fromWire(value: String): CommunityItemKind? = entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
internal data class CommunityAuthor(
    val name: String,
    val url: String? = null,
)

@Serializable
internal data class CommunityCompatibility(
    @SerialName("android_min_sdk") val androidMinSdk: Int? = null,
    @SerialName("agent_api") val agentApi: String? = null,
)

@Serializable
internal data class CommunityArtifact(
    val url: String,
    val size: Long,
    val sha256: String,
    @SerialName("media_type") val mediaType: String,
)

@Serializable
internal data class CommunitySource(
    val repository: String,
    val commit: String,
)

@Serializable
internal data class CommunityItemManifest(
    val schema: String = SCHEMA,
    val id: String,
    val kind: String,
    val title: String,
    val summary: String,
    val version: String,
    val author: CommunityAuthor,
    val license: String,
    val tags: List<String> = emptyList(),
    @SerialName("min_app_version") val minAppVersion: String? = null,
    val compatibility: CommunityCompatibility = CommunityCompatibility(),
    val permissions: List<String> = emptyList(),
    val content: JsonObject = JsonObject(emptyMap()),
    val artifacts: List<CommunityArtifact> = emptyList(),
    val source: CommunitySource,
) {
    val itemKind: CommunityItemKind?
        get() = CommunityItemKind.fromWire(kind)

    /** 目录可选的插件/模块分类；字段缺失时返回 null，界面显示未声明而不是猜测。 */
    val category: String?
        get() = (content["category"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    /** Root 模块可选风险等级：low / medium / high；缺失时未声明。 */
    val riskLevel: String?
        get() = (content["risk_level"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.lowercase()?.takeIf {
            it in setOf("low", "medium", "high")
        }

    /** 官方条目：作者名或 tags 明确声明 official。 */
    val isOfficial: Boolean
        get() = tags.any { it.equals("official", ignoreCase = true) } || author.name.equals("xiaole-ai", ignoreCase = true)

    /** 免费条目：目录 tags 明确声明 free，未声明时不算付费。 */
    val isFree: Boolean
        get() = tags.any { it.equals("free", ignoreCase = true) } || !tags.any { it.equals("paid", ignoreCase = true) }

    companion object {
        const val SCHEMA = "xiaole.community.item.v1"
    }
}

@Serializable
internal data class CommunityCatalogIndex(
    val schema: String = SCHEMA,
    @SerialName("generated_at") val generatedAt: String,
    val repository: String,
    val commit: String,
    val items: List<CommunityItemManifest> = emptyList(),
) {
    companion object {
        const val SCHEMA = "xiaole.community.index.v1"
    }
}

internal enum class CommunityCatalogIssueCode {
    PARSE_ERROR,
    SCHEMA_MISMATCH,
    UNKNOWN_KIND,
    INVALID_ID,
    INVALID_TITLE,
    INVALID_SUMMARY,
    INVALID_VERSION,
    INVALID_AUTHOR,
    INVALID_LICENSE,
    INVALID_ARTIFACT,
    INVALID_SOURCE,
    INVALID_INDEX,
    DUPLICATE_ID,
    PLUGIN_METADATA_MISSING,
    MCP_METADATA_INVALID,
    MODULE_METADATA_INVALID,
}

internal data class CommunityCatalogIssue(
    val code: CommunityCatalogIssueCode,
    val field: String,
    val message: String,
)

internal class CommunityCatalogFormatException(
    val issues: List<CommunityCatalogIssue>,
) : IllegalArgumentException(
    issues.joinToString(separator = "; ") { issue ->
        "${issue.field}: ${issue.message}"
    },
)

internal val CommunityCatalogJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal object CommunityCatalogManifestParser {
    private val idRegex = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")
    private val semVerRegex = Regex(
        "^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?(\\+[0-9A-Za-z.-]+)?$",
    )
    private val sha256Regex = Regex("^[0-9a-f]{64}$")
    private val repositoryRegex = Regex("^[^/\\s]+/[^/\\s]+$")

    fun parseItem(raw: String): CommunityItemManifest {
        val manifest = try {
            CommunityCatalogJson.decodeFromString<CommunityItemManifest>(raw)
        } catch (error: SerializationException) {
            throw CommunityCatalogFormatException(
                listOf(
                    CommunityCatalogIssue(
                        code = CommunityCatalogIssueCode.PARSE_ERROR,
                        field = "manifest",
                        message = error.message ?: "manifest JSON 无法解析",
                    ),
                ),
            )
        }
        val issues = validateItem(manifest)
        if (issues.isNotEmpty()) throw CommunityCatalogFormatException(issues)
        return manifest
    }

    fun parseIndex(raw: String): CommunityCatalogIndex {
        val index = try {
            CommunityCatalogJson.decodeFromString<CommunityCatalogIndex>(raw)
        } catch (error: SerializationException) {
            throw CommunityCatalogFormatException(
                listOf(
                    CommunityCatalogIssue(
                        code = CommunityCatalogIssueCode.PARSE_ERROR,
                        field = "index",
                        message = error.message ?: "社区索引 JSON 无法解析",
                    ),
                ),
            )
        }
        val issues = validateIndex(index)
        if (issues.isNotEmpty()) throw CommunityCatalogFormatException(issues)
        return index
    }

    fun validateItem(manifest: CommunityItemManifest): List<CommunityCatalogIssue> {
        val issues = mutableListOf<CommunityCatalogIssue>()
        if (manifest.schema != CommunityItemManifest.SCHEMA) {
            issues += issue(CommunityCatalogIssueCode.SCHEMA_MISMATCH, "schema", "不支持的 manifest schema")
        }
        if (!idRegex.matches(manifest.id)) {
            issues += issue(CommunityCatalogIssueCode.INVALID_ID, "id", "只能使用小写字母、数字、下划线和连字符")
        }
        if (manifest.itemKind == null) {
            issues += issue(CommunityCatalogIssueCode.UNKNOWN_KIND, "kind", "不支持的社区内容类型")
        }
        if (manifest.title.isBlank() || manifest.title.length > 80) {
            issues += issue(CommunityCatalogIssueCode.INVALID_TITLE, "title", "标题不能为空且不能超过 80 个字符")
        }
        if (manifest.summary.isBlank() || manifest.summary.length > 240) {
            issues += issue(CommunityCatalogIssueCode.INVALID_SUMMARY, "summary", "摘要不能为空且不能超过 240 个字符")
        }
        if (!semVerRegex.matches(manifest.version) ||
            (manifest.minAppVersion != null && !semVerRegex.matches(manifest.minAppVersion))
        ) {
            issues += issue(CommunityCatalogIssueCode.INVALID_VERSION, "version", "版本必须使用 SemVer")
        }
        if (manifest.author.name.isBlank() || manifest.author.name.length > 80) {
            issues += issue(CommunityCatalogIssueCode.INVALID_AUTHOR, "author.name", "作者不能为空且不能超过 80 个字符")
        }
        if (manifest.author.url != null && !isHttpsUrl(manifest.author.url)) {
            issues += issue(CommunityCatalogIssueCode.INVALID_AUTHOR, "author.url", "作者地址必须是 HTTPS URL")
        }
        if (manifest.license.isBlank()) {
            issues += issue(CommunityCatalogIssueCode.INVALID_LICENSE, "license", "必须声明许可证")
        }
        if (manifest.artifacts.isEmpty() || manifest.artifacts.anyNot { artifact -> isValidArtifact(artifact) }) {
            issues += issue(CommunityCatalogIssueCode.INVALID_ARTIFACT, "artifacts", "必须包含有效的 HTTPS 产物和 64 位 SHA-256")
        }
        if (!repositoryRegex.matches(manifest.source.repository) || !isCommit(manifest.source.commit)) {
            issues += issue(CommunityCatalogIssueCode.INVALID_SOURCE, "source", "必须绑定 owner/repository 和固定提交")
        }
        if (manifest.itemKind == CommunityItemKind.Plugin) {
            issues += validatePluginContent(manifest)
        }
        if (manifest.itemKind == CommunityItemKind.Mcp) {
            issues += validateMcpContent(manifest.content)
        }
        if (manifest.itemKind == CommunityItemKind.Module) {
            issues += validateModuleContent(manifest)
        }
        return issues
    }

    fun validateIndex(index: CommunityCatalogIndex): List<CommunityCatalogIssue> {
        val issues = mutableListOf<CommunityCatalogIssue>()
        if (index.schema != CommunityCatalogIndex.SCHEMA) {
            issues += issue(CommunityCatalogIssueCode.SCHEMA_MISMATCH, "schema", "不支持的社区索引 schema")
        }
        if (index.generatedAt.isBlank() || !repositoryRegex.matches(index.repository) || !isCommit(index.commit)) {
            issues += issue(CommunityCatalogIssueCode.INVALID_INDEX, "index", "索引必须包含生成时间、仓库和固定提交")
        }
        index.items.forEachIndexed { indexPosition, item ->
            validateItem(item).forEach { itemIssue ->
                issues += itemIssue.copy(field = "items[$indexPosition].${itemIssue.field}")
            }
        }
        index.items.groupBy { it.kind to it.id }
            .filterValues { entries -> entries.size > 1 }
            .keys
            .forEach { (kind, id) ->
                issues += issue(CommunityCatalogIssueCode.DUPLICATE_ID, "items", "同一类型中重复的条目：$kind/$id")
            }
        return issues
    }

    /** 插件是应用内扩展包：产物必须是 ZIP，包里是 SKILL.md 与附属目录，由 Skill 安装器装入。 */
    private fun validatePluginContent(manifest: CommunityItemManifest): List<CommunityCatalogIssue> {
        val issues = mutableListOf<CommunityCatalogIssue>()
        // 产物列表本身已在 validateItem 里检查过非空；这里要求每个产物都是 ZIP，避免第 2 个产物绕过校验。
        if (manifest.artifacts.any { !it.mediaType.equals("application/zip", ignoreCase = true) }) {
            issues += issue(
                CommunityCatalogIssueCode.PLUGIN_METADATA_MISSING,
                "artifacts.media_type",
                "插件产物必须是 ZIP 扩展包",
            )
        }
        return issues
    }

    /** 模块 ZIP 必须由 Root 管理器安装，目录里要能说明它的模块 id 与目标管理器。 */
    private fun validateModuleContent(manifest: CommunityItemManifest): List<CommunityCatalogIssue> {
        val issues = mutableListOf<CommunityCatalogIssue>()
        if (manifest.artifacts.any { !it.mediaType.equals("application/zip", ignoreCase = true) }) {
            issues += issue(CommunityCatalogIssueCode.MODULE_METADATA_INVALID, "artifacts.media_type", "模块产物必须是 ZIP")
        }
        val moduleId = manifest.content.string("module_id")
        if (moduleId.isNullOrBlank() || !idRegex.matches(moduleId)) {
            issues += issue(CommunityCatalogIssueCode.MODULE_METADATA_INVALID, "content.module_id", "模块必须声明合法的 module.prop id")
        }
        val manager = manifest.content.string("root_manager")
        if (manager != null && manager !in MODULE_ROOT_MANAGERS) {
            issues += issue(
                CommunityCatalogIssueCode.MODULE_METADATA_INVALID,
                "content.root_manager",
                "root_manager 只能是 magisk、kernelsu 或 apatch",
            )
        }
        return issues
    }

    private fun validateMcpContent(content: JsonObject): List<CommunityCatalogIssue> {
        val issues = mutableListOf<CommunityCatalogIssue>()
        when (content.string("transport")) {
            "http", "sse" -> {
                if (!isHttpsUrl(content.string("url").orEmpty())) {
                    issues += issue(CommunityCatalogIssueCode.MCP_METADATA_INVALID, "content.url", "MCP 远程地址必须是 HTTPS URL")
                }
            }
            "stdio" -> {
                if (content.string("command").isNullOrBlank()) {
                    issues += issue(CommunityCatalogIssueCode.MCP_METADATA_INVALID, "content.command", "MCP stdio 配置必须声明启动命令")
                }
            }
            else -> issues += issue(
                CommunityCatalogIssueCode.MCP_METADATA_INVALID,
                "content.transport",
                "MCP 传输方式必须是 http、sse 或 stdio",
            )
        }
        val toolScope = content["tool_scope"] as? JsonArray
        if (toolScope.isNullOrEmpty() || toolScope.any { value ->
                val toolName = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                toolName.isNullOrBlank() || toolName == "*"
            }
        ) {
            issues += issue(
                CommunityCatalogIssueCode.MCP_METADATA_INVALID,
                "content.tool_scope",
                "MCP 必须声明具体工具范围，不能请求全部工具",
            )
        }
        return issues
    }

    private fun JsonObject.string(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun isValidArtifact(artifact: CommunityArtifact): Boolean =
        artifact.size >= 0L &&
            artifact.mediaType.isNotBlank() &&
            sha256Regex.matches(artifact.sha256) &&
            isHttpsUrl(artifact.url)

    private fun isHttpsUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)

    private fun isCommit(value: String): Boolean = value.matches(Regex("^[0-9a-fA-F]{7,64}$"))

    private fun issue(code: CommunityCatalogIssueCode, field: String, message: String) =
        CommunityCatalogIssue(code, field, message)
}

private inline fun <T> Iterable<T>.anyNot(predicate: (T) -> Boolean): Boolean = any { !predicate(it) }

private val MODULE_ROOT_MANAGERS = setOf("magisk", "kernelsu", "apatch")
