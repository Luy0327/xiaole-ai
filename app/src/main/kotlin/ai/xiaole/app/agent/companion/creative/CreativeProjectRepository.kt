package ai.xiaole.app.agent.companion.creative

import android.content.Context
import android.util.AtomicFile
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/**
 * Owner-scoped local creative shelf. This class contains only project storage and
 * optimistic-concurrency rules; it never invokes a model, network, or platform API.
 */
internal class CreativeProjectRepository(private val rootDirectory: File) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, ROOT_DIRECTORY))

    fun memoryEvents(owner: MemoryOwnerKey): List<CreativeMemoryEvent> = withOwnerLock(owner) {
        val projects = readStore(owner).getJSONArray(KEY_PROJECTS)
        (0 until projects.length()).flatMap { index ->
            CreativeMemoryEventProjector.all(projects.getJSONObject(index))
        }
    }

    fun list(owner: MemoryOwnerKey, offset: Int = 0, limit: Int = DEFAULT_PAGE_SIZE): JSONObject =
        withOwnerLock(owner) {
            val projects = readStore(owner).getJSONArray(KEY_PROJECTS)
            val safeOffset = offset.coerceAtLeast(0)
            val safeLimit = limit.coerceIn(1, MAX_PAGE_SIZE)
            val rows = JSONArray()
            val sorted = (0 until projects.length())
                .map(projects::getJSONObject)
                .sortedByDescending { it.optLong("updated_at") }
            sorted.drop(safeOffset).take(safeLimit).forEach { rows.put(summary(it)) }
            JSONObject()
                .put("ok", true)
                .put("projects", rows)
                .put("total", projects.length())
                .put("offset", safeOffset)
                .put("limit", safeLimit)
        }

    fun get(owner: MemoryOwnerKey, projectId: String): JSONObject = withOwnerLock(owner) {
        if (projectId.isBlank() || projectId.length > MAX_PROJECT_ID_CHARS) {
            return@withOwnerLock failure("INVALID_PROJECT_ID", "project_id 为空或过长")
        }
        val project = findProject(readStore(owner).getJSONArray(KEY_PROJECTS), projectId)
            ?: return@withOwnerLock failure("PROJECT_NOT_FOUND", "没有找到这个创作项目")
        JSONObject().put("ok", true).put("project", JSONObject(project.toString()))
    }

    fun create(owner: MemoryOwnerKey, input: JSONObject): JSONObject = withOwnerLock(owner) {
        if (input.opt("title") !is String) {
            return@withOwnerLock failure("INVALID_TITLE", "title 必须是字符串")
        }
        val title = input.optString("title").trim()
        if (title.isEmpty() || title.length > MAX_TITLE_CHARS) {
            return@withOwnerLock failure("INVALID_TITLE", "标题不能为空且不能超过 $MAX_TITLE_CHARS 个字符")
        }
        validateOptionalText(input, "work_type", MAX_WORK_TYPE_CHARS)?.let { return@withOwnerLock it }
        validateOptionalText(input, "premise", MAX_SETTING_CHARS)?.let { return@withOwnerLock it }
        validateOptionalText(input, "tone", MAX_TONE_CHARS)?.let { return@withOwnerLock it }
        validateOptionalText(input, "point_of_view", MAX_POV_CHARS)?.let { return@withOwnerLock it }
        if (input.has("target_chars") && !isIntegerInRange(input.opt("target_chars"), MIN_TARGET_CHARS, MAX_TARGET_CHARS)) {
            return@withOwnerLock failure("INVALID_TARGET", "target_chars 必须是 $MIN_TARGET_CHARS 到 $MAX_TARGET_CHARS 之间的整数")
        }
        if (input.opt("request_id") !is String) {
            return@withOwnerLock failure("INVALID_REQUEST_ID", "创建项目必须提供字符串 request_id")
        }
        val requestId = input.optString("request_id").trim()
        if (requestId.isEmpty() || requestId.length > MAX_REQUEST_ID_CHARS) {
            return@withOwnerLock failure("INVALID_REQUEST_ID", "创建项目必须提供非空 request_id（最多 $MAX_REQUEST_ID_CHARS 个字符）")
        }
        val store = readStore(owner)
        val projects = store.getJSONArray(KEY_PROJECTS)
        val createRequests = store.optJSONObject(KEY_CREATE_REQUESTS)
            ?: JSONObject().also { store.put(KEY_CREATE_REQUESTS, it) }
        val fingerprint = createFingerprint(input)
        if (createRequests.has(requestId)) {
            val previous = createRequests.optJSONObject(requestId)
            if (previous == null || previous.optString("fingerprint") != fingerprint) {
                return@withOwnerLock failure("IDEMPOTENCY_KEY_REUSED", "request_id 已用于不同的项目内容，请换一个新值")
            }
            val existing = findProject(projects, previous.optString("project_id"))
                ?: return@withOwnerLock failure("STORAGE_INCONSISTENT", "创建记录对应的项目不存在")
            return@withOwnerLock JSONObject()
                .put("ok", true)
                .put("duplicate", true)
                .put("project", JSONObject(existing.toString()))
        }
        if (projects.length() >= MAX_PROJECTS) {
            return@withOwnerLock failure("PROJECT_LIMIT", "创作书柜已达到本地项目上限")
        }
        if (createRequests.length() >= MAX_CREATE_REQUESTS) {
            // Keep the most recent keys for retry protection while bounding file growth.
            val oldestKey = createRequests.keys().asSequence()
                .minByOrNull { key -> createRequests.optJSONObject(key)?.optLong("created_at") ?: Long.MIN_VALUE }
            if (oldestKey != null) createRequests.remove(oldestKey)
        }
        val project = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("title", title)
            .put("work_type", bounded(input.optString("work_type", DEFAULT_WORK_TYPE), MAX_WORK_TYPE_CHARS, DEFAULT_WORK_TYPE))
            .put("premise", bounded(input.optString("premise"), MAX_SETTING_CHARS))
            .put("tone", bounded(input.optString("tone"), MAX_TONE_CHARS))
            .put("point_of_view", bounded(input.optString("point_of_view"), MAX_POV_CHARS))
            .put("target_chars", input.optInt("target_chars", DEFAULT_TARGET_CHARS).coerceIn(MIN_TARGET_CHARS, MAX_TARGET_CHARS))
            .put("current_chars", 0)
            .put("status", STATUS_DRAFTING)
            .put("version", 1)
            .put("created_at", System.currentTimeMillis())
            .put("updated_at", System.currentTimeMillis())
            .put("draft_chunks", JSONArray())
            .put("append_requests", JSONObject())
        projects.put(project)
        createRequests.put(
            requestId,
            JSONObject()
                .put("fingerprint", fingerprint)
                .put("project_id", project.getString("id"))
                .put("created_at", project.getLong("created_at")),

        )
        val saved = writeStore(owner, store)
            ?: return@withOwnerLock failure("STORAGE_LIMIT", "本地创作数据已达到存储上限，未保存项目")
        val savedProject = findProject(saved.getJSONArray(KEY_PROJECTS), project.getString("id"))!!
        JSONObject().put("ok", true).put("project", JSONObject(savedProject.toString()))
    }

    fun update(owner: MemoryOwnerKey, projectId: String, expectedVersion: Int, patch: JSONObject): JSONObject =
        withOwnerLock(owner) {
            if (projectId.isBlank() || projectId.length > MAX_PROJECT_ID_CHARS) {
                return@withOwnerLock failure("INVALID_PROJECT_ID", "project_id 为空或过长")
            }
            if (expectedVersion < 1) return@withOwnerLock failure("INVALID_VERSION", "expected_version 必须是正整数")
            val store = readStore(owner)
            val projects = store.getJSONArray(KEY_PROJECTS)
            val project = findProject(projects, projectId)
                ?: return@withOwnerLock failure("PROJECT_NOT_FOUND", "没有找到这个创作项目")
            val currentVersion = project.optInt("version", 1)
            if (expectedVersion != currentVersion) {
                return@withOwnerLock conflict(currentVersion)
            }
            val editableFields = listOf("title", "work_type", "premise", "tone", "point_of_view", "target_chars")
            if (editableFields.none(patch::has)) {
                return@withOwnerLock failure("EMPTY_UPDATE", "至少提供一个需要更新的项目字段")
            }
            validateOptionalText(patch, "work_type", MAX_WORK_TYPE_CHARS)?.let { return@withOwnerLock it }
            validateOptionalText(patch, "premise", MAX_SETTING_CHARS)?.let { return@withOwnerLock it }
            validateOptionalText(patch, "tone", MAX_TONE_CHARS)?.let { return@withOwnerLock it }
            validateOptionalText(patch, "point_of_view", MAX_POV_CHARS)?.let { return@withOwnerLock it }
            if (patch.has("title")) {
                if (patch.opt("title") !is String) {
                    return@withOwnerLock failure("INVALID_TITLE", "title 必须是字符串")
                }
                val value = patch.optString("title").trim()
                if (value.isEmpty() || value.length > MAX_TITLE_CHARS) {
                    return@withOwnerLock failure("INVALID_TITLE", "标题不能为空且不能超过 $MAX_TITLE_CHARS 个字符")
                }
                project.put("title", value)
            }
            if (patch.has("work_type")) project.put("work_type", bounded(patch.optString("work_type"), MAX_WORK_TYPE_CHARS, DEFAULT_WORK_TYPE))
            if (patch.has("premise")) project.put("premise", bounded(patch.optString("premise"), MAX_SETTING_CHARS))
            if (patch.has("tone")) project.put("tone", bounded(patch.optString("tone"), MAX_TONE_CHARS))
            if (patch.has("point_of_view")) project.put("point_of_view", bounded(patch.optString("point_of_view"), MAX_POV_CHARS))
            if (patch.has("target_chars")) {
                val target = patch.opt("target_chars")
                if (!isIntegerInRange(target, MIN_TARGET_CHARS, MAX_TARGET_CHARS)) {
                    return@withOwnerLock failure("INVALID_TARGET", "target_chars 必须是 $MIN_TARGET_CHARS 到 $MAX_TARGET_CHARS 之间的整数")
                }
                project.put("target_chars", (target as Number).toInt())
            }
            project.put("version", currentVersion + 1)
            project.put("updated_at", System.currentTimeMillis())
            val saved = writeStore(owner, store)
                ?: return@withOwnerLock failure("STORAGE_LIMIT", "本地创作数据已达到存储上限，未保存修改")
            val savedProject = findProject(saved.getJSONArray(KEY_PROJECTS), projectId)!!
            JSONObject().put("ok", true).put("project", JSONObject(savedProject.toString()))
        }

    fun append(owner: MemoryOwnerKey, projectId: String, expectedVersion: Int, requestId: String, text: String): JSONObject =
        withOwnerLock(owner) {
            if (projectId.isBlank() || projectId.length > MAX_PROJECT_ID_CHARS) {
                return@withOwnerLock failure("INVALID_PROJECT_ID", "project_id 为空或过长")
            }
            if (expectedVersion < 1) return@withOwnerLock failure("INVALID_VERSION", "expected_version 必须是正整数")
            val cleanText = text.trim()
            if (cleanText.isEmpty() || cleanText.length > MAX_CHUNK_CHARS) {
                return@withOwnerLock failure("INVALID_CHUNK", "片段不能为空且不能超过 $MAX_CHUNK_CHARS 个字符")
            }
            val cleanRequestId = requestId.trim()
            if (cleanRequestId.isEmpty() || cleanRequestId.length > MAX_REQUEST_ID_CHARS) {
                return@withOwnerLock failure("INVALID_REQUEST_ID", "request_id 不能为空且不能超过 $MAX_REQUEST_ID_CHARS 个字符")
            }
            val store = readStore(owner)
            val project = findProject(store.getJSONArray(KEY_PROJECTS), projectId)
                ?: return@withOwnerLock failure("PROJECT_NOT_FOUND", "没有找到这个创作项目")
            val requests = project.optJSONObject("append_requests") ?: JSONObject().also { project.put("append_requests", it) }
            val bodyFingerprint = textFingerprint(cleanText)
            if (requests.has(cleanRequestId)) {
                val previousFingerprint = requests.optJSONObject(cleanRequestId)?.optString("fingerprint")
                return@withOwnerLock if (previousFingerprint == bodyFingerprint) {
                    JSONObject()
                        .put("ok", true)
                        .put("duplicate", true)
                        .put("project", JSONObject(project.toString()))
                } else {
                    failure("IDEMPOTENCY_KEY_REUSED", "request_id 已用于不同正文，请换一个新值")
                }
            }
            val currentVersion = project.optInt("version", 1)
            if (expectedVersion != currentVersion) return@withOwnerLock conflict(currentVersion)
            val chunks = project.optJSONArray("draft_chunks") ?: JSONArray().also { project.put("draft_chunks", it) }
            if (chunks.length() >= MAX_CHUNKS) {
                return@withOwnerLock failure("CHUNK_LIMIT", "项目已达到片段上限，请先整理或创建新项目")
            }
            val now = System.currentTimeMillis()
            val nextChars = project.optInt("current_chars") + cleanText.length
            chunks.put(
                JSONObject()
                    .put("text", cleanText)
                    .put("created_at", now)
                    .put("request_id", cleanRequestId)
                    .put("target_chars", project.optInt("target_chars", DEFAULT_TARGET_CHARS))
                    .put("current_chars", nextChars),
            )
            requests.put(cleanRequestId, JSONObject().put("fingerprint", bodyFingerprint))
            project.put("current_chars", nextChars)
            project.put("version", currentVersion + 1)
            project.put("updated_at", now)
            val saved = writeStore(owner, store)
                ?: return@withOwnerLock failure("STORAGE_LIMIT", "本地创作数据已达到存储上限，未保存片段")
            val savedProject = findProject(saved.getJSONArray(KEY_PROJECTS), projectId)!!
            JSONObject().put("ok", true).put("duplicate", false).put("project", JSONObject(savedProject.toString()))
        }

    private fun <T> withOwnerLock(owner: MemoryOwnerKey, block: () -> T): T {
        require(CreativeToolCatalog.isRoleOwner(owner.value)) { "owner must be a character role" }
        val lockObject = processLock(owner)
        return synchronized(lockObject) {
            val root = rootDirectory.canonicalFile
            if (!root.isDirectory && !root.mkdirs()) throw IOException("creative store directory is unavailable")
            val lockFile = File(root, "${ownerDigest(owner)}.lock")
            if (lockFile.canonicalFile.parentFile?.path != root.path) throw IOException("creative lock path escaped its root")
            FileOutputStream(lockFile, true).use { stream ->
                val fileLock = stream.channel.lock()
                try {
                    block()
                } finally {
                    fileLock.release()
                }
            }
        }
    }

    private fun processLock(owner: MemoryOwnerKey): Any =
        processLocks.computeIfAbsent(ownerDigest(owner)) { Any() }

    private fun ownerDigest(owner: MemoryOwnerKey): String =
        MessageDigest.getInstance("SHA-256").digest(owner.value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun readStore(owner: MemoryOwnerKey): JSONObject {
        require(owner.value.isNotBlank()) { "owner must not be blank" }
        val atomic = AtomicFile(validatedStoreFile(owner))
        val baseFile = atomic.baseFile
        // AtomicFile may have a recoverable backup while the base path is absent.
        if (!baseFile.exists() && !File(baseFile.path + ".bak").exists()) return emptyStore()
        val bytes = atomic.openRead().use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_STORE_BYTES) throw IOException("creative store exceeds size limit")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        val store = JSONObject(String(bytes, Charsets.UTF_8))
        require(store.optInt("schema_version") == SCHEMA_VERSION) { "unsupported creative store schema" }
        require(store.optJSONArray(KEY_PROJECTS) != null) { "creative store has invalid projects" }
        return store
    }

    private fun writeStore(owner: MemoryOwnerKey, store: JSONObject): JSONObject? {
        store.put("schema_version", SCHEMA_VERSION)
        val bytes = store.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_STORE_BYTES) return null
        val atomic = AtomicFile(validatedStoreFile(owner, createParent = true))
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            output.fd.sync()
            atomic.finishWrite(output)
        } catch (failure: Throwable) {
            atomic.failWrite(output)
            throw failure
        }
        return store
    }

    private fun fileFor(owner: MemoryOwnerKey): File =
        File(File(rootDirectory, ownerDigest(owner)), STORE_FILE)

    private fun validatedStoreFile(owner: MemoryOwnerKey, createParent: Boolean = false): File {
        val root = rootDirectory.canonicalFile
        val parent = fileFor(owner).parentFile?.canonicalFile
            ?: throw IOException("creative store directory is unavailable")
        if (!parent.path.startsWith(root.path + File.separator)) {
            throw IOException("creative store path escaped its root")
        }
        if (createParent && !parent.isDirectory && !parent.mkdirs()) {
            throw IOException("creative store directory is unavailable")
        }
        return File(parent, STORE_FILE)
    }

    private fun textFingerprint(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun createFingerprint(input: JSONObject): String {
        val canonical = JSONObject()
            .put("title", input.optString("title").trim())
            .put("work_type", bounded(input.optString("work_type", DEFAULT_WORK_TYPE), MAX_WORK_TYPE_CHARS, DEFAULT_WORK_TYPE))
            .put("premise", bounded(input.optString("premise"), MAX_SETTING_CHARS))
            .put("tone", bounded(input.optString("tone"), MAX_TONE_CHARS))
            .put("point_of_view", bounded(input.optString("point_of_view"), MAX_POV_CHARS))
            .put("target_chars", input.optInt("target_chars", DEFAULT_TARGET_CHARS))
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun validateOptionalText(input: JSONObject, key: String, maxChars: Int): JSONObject? {
        if (!input.has(key)) return null
        val value = input.opt(key)
        if (value !is String || value.length > maxChars) {
            return failure("INVALID_FIELD", "$key 必须是字符串且不能超过 $maxChars 个字符")
        }
        return null
    }

    private fun isIntegerInRange(value: Any?, minimum: Int, maximum: Int): Boolean =
        value is Number && value.toDouble().isFinite() && value.toDouble() % 1.0 == 0.0 &&
            value.toDouble() in minimum.toDouble()..maximum.toDouble()

    private fun emptyStore() = JSONObject().put("schema_version", SCHEMA_VERSION).put(KEY_PROJECTS, JSONArray())

    private fun findProject(projects: JSONArray, projectId: String): JSONObject? =
        (0 until projects.length()).asSequence()
            .map(projects::getJSONObject)
            .firstOrNull { it.optString("id") == projectId }

    private fun summary(project: JSONObject): JSONObject = JSONObject()
        .put("id", project.optString("id"))
        .put("title", project.optString("title"))
        .put("work_type", project.optString("work_type"))
        .put("premise", project.optString("premise"))
        .put("status", project.optString("status"))
        .put("current_chars", project.optInt("current_chars"))
        .put("target_chars", project.optInt("target_chars"))
        .put("version", project.optInt("version"))
        .put("created_at", project.optLong("created_at"))
        .put("updated_at", project.optLong("updated_at"))

    private fun conflict(currentVersion: Int) = failure("VERSION_CONFLICT", "项目已被更新，请重新读取后重试")
        .put("current_version", currentVersion)

    private fun failure(code: String, message: String) = JSONObject()
        .put("ok", false)
        .put("code", code)
        .put("message", message)

    private fun bounded(value: String?, limit: Int, default: String = ""): String =
        (value ?: default).trim().take(limit)

    companion object {
        private const val ROOT_DIRECTORY = "creative_projects"
        private const val STORE_FILE = "projects.json"
        private const val KEY_PROJECTS = "projects"
        private const val KEY_CREATE_REQUESTS = "create_requests"
        private const val SCHEMA_VERSION = 1
        private const val MAX_STORE_BYTES = 16 * 1024 * 1024
        private const val MAX_PROJECTS = 100
        private const val MAX_CREATE_REQUESTS = 200
        private const val MAX_PAGE_SIZE = 50
        private const val DEFAULT_PAGE_SIZE = 20
        private const val MAX_CHUNKS = 200
        private const val MAX_TITLE_CHARS = 120
        private const val MAX_WORK_TYPE_CHARS = 40
        private const val MAX_SETTING_CHARS = 2_000
        private const val MAX_TONE_CHARS = 120
        private const val MAX_POV_CHARS = 80
        private const val MAX_CHUNK_CHARS = 10_000
        private const val MAX_REQUEST_ID_CHARS = 80
        private const val MAX_PROJECT_ID_CHARS = 80
        private const val MIN_TARGET_CHARS = 100
        private const val MAX_TARGET_CHARS = 100_000
        private const val DEFAULT_TARGET_CHARS = 2_400
        private const val DEFAULT_WORK_TYPE = "短篇小说"
        private const val STATUS_DRAFTING = "drafting"
        private val processLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
    }
}
