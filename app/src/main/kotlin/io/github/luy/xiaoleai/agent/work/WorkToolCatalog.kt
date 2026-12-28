package io.github.luy.xiaoleai.agent.work

import io.github.luy.xiaoleai.agent.model.catalog.AgentToolSchema
import io.github.luy.xiaoleai.data.model.WorkFiles
import io.github.luy.xiaoleai.data.model.WorkKind
import org.json.JSONArray
import org.json.JSONObject

/** 模型可见的 `show_work` 定义：创建或更新作品库里的项目型或媒体型作品。 */
internal object WorkToolCatalog {
    const val TOOL_NAME = "show_work"
    const val LIST_TOOL_NAME = "works_list"
    const val READ_TOOL_NAME = "work_read"
    const val CHECK_TOOL_NAME = "check_work"
    const val MAX_FILE_CHARS = 400_000
    const val MAX_SCRIPT_CHARS = 4_000
    const val MAX_WAIT_MS = 3_000

    val names: Set<String> = setOf(TOOL_NAME, LIST_TOOL_NAME, READ_TOOL_NAME, CHECK_TOOL_NAME)

    fun appendSchemas(tools: JSONArray, enabled: (String) -> Boolean) {
        if (enabled(TOOL_NAME)) tools.put(schema())
        if (enabled(LIST_TOOL_NAME)) tools.put(listSchema())
        if (enabled(READ_TOOL_NAME)) tools.put(readSchema())
        if (enabled(CHECK_TOOL_NAME)) tools.put(checkSchema())
    }

    fun checkSchema(): JSONObject = AgentToolSchema.function(
        name = CHECK_TOOL_NAME,
        description = CHECK_DESCRIPTION,
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("work_id", JSONObject().put("type", "string").put("minLength", 1)
                        .put("description", "The work_id returned by show_work or works_list."))
                    .put("version", JSONObject().put("type", "integer").put("minimum", 1)
                        .put("description", "Version number to check. Omit for the current version."))
                    .put(
                        "script",
                        JSONObject().put("type", "string").put("maxLength", MAX_SCRIPT_CHARS)
                            .put("description", "Optional JavaScript function body run after the page loads. Return a JSON-serializable value, e.g. click a button and read the resulting state."),
                    )
                    .put(
                        "wait_ms",
                        JSONObject().put("type", "integer").put("minimum", 0).put("maximum", MAX_WAIT_MS)
                            .put("description", "Extra milliseconds to wait after load before reading state and taking the screenshot. Default 500."),
                    ),
            )
            .put("required", JSONArray().put("work_id")),
    )

    fun listSchema(): JSONObject = AgentToolSchema.function(
        name = LIST_TOOL_NAME,
        description = "List the works saved in the user's work library with their work_id, title and current version. " +
            "Use it when the user refers to a work from an earlier conversation or asks what works exist.",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject().put(
                    "limit",
                    JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 100)
                        .put("description", "Maximum number of works to return, newest first. Defaults to 50."),
                ),
            )
            .put("required", JSONArray()),
    )

    fun readSchema(): JSONObject = AgentToolSchema.function(
        name = READ_TOOL_NAME,
        description = "Read the files of one work version from the work library. " +
            "The current version is returned unless version is given. Call it before revising an existing work, especially in a new conversation, so the new version starts from the latest files.",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("work_id", JSONObject().put("type", "string").put("minLength", 1)
                        .put("description", "The work_id returned by works_list or show_work."))
                    .put("version", JSONObject().put("type", "integer").put("minimum", 1)
                        .put("description", "Version number to read. Omit for the current version.")),
            )
            .put("required", JSONArray().put("work_id")),
    )

    fun schema(): JSONObject {
        val assetProperties = JSONObject()
            .put("id", JSONObject().put("type", "string").put("maxLength", WorkFiles.MAX_ASSET_TEXT_CHARS))
            .put("path", JSONObject().put("type", "string").put("maxLength", WorkFiles.MAX_ASSET_TEXT_CHARS))
            .put("mime_type", JSONObject().put("type", "string").put("maxLength", WorkFiles.MAX_ASSET_TEXT_CHARS))
            .put("caption", JSONObject().put("type", "string").put("maxLength", WorkFiles.MAX_ASSET_TEXT_CHARS))
        val assetItem = JSONObject()
            .put("type", "object")
            .put("properties", assetProperties)
        val fileProperties = JSONObject()
            .put("path", JSONObject().put("type", "string").put("maxLength", WorkFiles.MAX_PATH_CHARS)
                .put("description", "Relative path, e.g. index.html, style.css or game.js."))
            .put("content", JSONObject().put("type", "string").put("maxLength", MAX_FILE_CHARS))
        val fileItem = JSONObject()
            .put("type", "object")
            .put("properties", fileProperties)
            .put("required", JSONArray().put("path").put("content"))
        val kindValues = JSONArray().also { array -> WorkKind.entries.forEach { array.put(it.wire) } }
        val properties = JSONObject()
            .put("title", JSONObject().put("type", "string").put("minLength", 1)
                .put("maxLength", WorkFiles.MAX_TITLE_CHARS)
                .put("description", "Name of the work in the user's language."))
            .put("kind", JSONObject().put("type", "string").put("enum", kindValues)
                .put("description", "Work kind. Use android_app only when an APK file asset was actually built; use source_project for source without an APK. Omit for an HTML app for backward compatibility."))
            .put("work_id", JSONObject().put("type", "string")
                .put("description", "Existing work id to update. Omit to create a new work."))
            .put("base_version", JSONObject().put("type", "integer").put("minimum", 1)
                .put("description", "Required when work_id is given; read it with work_read first."))
            .put("files", JSONObject().put("type", "array").put("maxItems", WorkFiles.MAX_FILES)
                .put("description", FILES_GUIDE + " For app/game/tool kinds, index.html is required; for other kinds files are optional supporting documents.")
                .put("items", fileItem))
            .put("text", JSONObject().put("type", "string").put("maxLength", WorkFiles.MAX_TEXT_CHARS)
                .put("description", "正文 for a novel, article, script or document."))
            .put("assets", JSONObject().put("type", "array").put("maxItems", WorkFiles.MAX_ASSETS)
                .put("description", "Primary or supporting image, video or audio assets.")
                .put("items", assetItem))
        return AgentToolSchema.function(
            name = TOOL_NAME,
            description = DESCRIPTION,
            parameters = JSONObject()
                .put("type", "object")
                .put("properties", properties)
                .put("required", JSONArray().put("title")),
        )
    }

    private val CHECK_DESCRIPTION = """
Run a work version in an isolated off-screen WebView and report what happened. Returns page size and load/console errors, an optional script result, and a screenshot you can inspect. Use after show_work to verify the page loads, renders and behaves before telling the user it is ready. Pass script (a JavaScript function body) to click controls, run game steps or read state after the page loads; return a JSON-serializable value. The script runs in the work's own origin with its saved data but does not touch the work the user has open. A device that cannot run the check reports ok=false with WORK_CHECK_UNAVAILABLE; that is not evidence of a page bug.
    """.trimIndent()

    private val DESCRIPTION = """
Create or update a top-level work/project in the user's work library (作品). A work is the user-visible deliverable, not every supporting file. Use kind=app/game/tool for interactive HTML projects, kind=android_app only when an actual APK artifact exists, kind=source_project for source without a built APK, kind=image/video/audio for media works, and kind=novel/document for text works.
When developing a project, keep its technical documents, screenshots, icons and demo media attached to the same work by passing the same work_id; do not create a separate work for every supporting asset. Use work_read first when revising so the new version is a complete snapshot of the files, text and assets that should remain.
Omit work_id to create a new top-level work. To change an existing work, pass work_id and base_version. For app/game/tool, index.html is required and the app must be self-contained and runnable offline. For novel/document, put the main content in text; for image/video/audio, put the primary media in assets. Old versions stay available.
The work card is shown in the conversation. Refer to the work by title in the reply; do not paste large source or manuscript content.
    """.trimIndent()

    private val FILES_GUIDE =
        "Complete files of this version. index.html is required and is the entry page. Max ${WorkFiles.MAX_FILES} files, " +
            "max $MAX_FILE_CHARS characters each."
}
