package io.github.luy.xiaoleai.agent.work

import io.github.luy.xiaoleai.agent.model.catalog.AgentToolSchema
import io.github.luy.xiaoleai.data.model.WorkFiles
import org.json.JSONArray
import org.json.JSONObject

/** 模型可见的 `show_work` 定义：创建或更新作品库里的 HTML、CSS、JavaScript 应用。 */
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

    fun schema(): JSONObject = AgentToolSchema.function(
        name = TOOL_NAME,
        description = DESCRIPTION,
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put(
                        "title",
                        JSONObject()
                            .put("type", "string")
                            .put("minLength", 1)
                            .put("maxLength", WorkFiles.MAX_TITLE_CHARS)
                            .put("description", "Name of the work in the user's language."),
                    )
                    .put(
                        "work_id",
                        JSONObject()
                            .put("type", "string")
                            .put("description", "Existing work id to update. Omit to create a new work."),
                    )
                    .put(
                        "base_version",
                        JSONObject()
                            .put("type", "integer")
                            .put("minimum", 1)
                            .put("description", "Required when work_id is given: the version number your new files are based on. Read it with work_read first; a mismatch is reported as a conflict and your files are kept as a separate work instead of overwriting."),
                    )
                    .put(
                        "files",
                        JSONObject()
                            .put("type", "array")
                            .put("minItems", 1)
                            .put("maxItems", WorkFiles.MAX_FILES)
                            .put("description", FILES_GUIDE)
                            .put(
                                "items",
                                JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        JSONObject()
                                            .put(
                                                "path",
                                                JSONObject()
                                                    .put("type", "string")
                                                    .put("maxLength", WorkFiles.MAX_PATH_CHARS)
                                                    .put("description", "Relative path, e.g. index.html, style.css or game.js."),
                                            )
                                            .put(
                                                "content",
                                                JSONObject()
                                                    .put("type", "string")
                                                    .put("maxLength", MAX_FILE_CHARS),
                                            ),
                                    )
                                    .put("required", JSONArray().put("path").put("content")),
                            ),
                    ),
            )
            .put("required", JSONArray().put("title").put("files")),
    )

    private val CHECK_DESCRIPTION = """
Run a work version in an isolated off-screen WebView and report what happened. Returns page size and load/console errors, an optional script result, and a screenshot you can inspect. Use after show_work to verify the page loads, renders and behaves before telling the user it is ready. Pass script (a JavaScript function body) to click controls, run game steps or read state after the page loads; return a JSON-serializable value. The script runs in the work's own origin with its saved data but does not touch the work the user has open. A device that cannot run the check reports ok=false with WORK_CHECK_UNAVAILABLE; that is not evidence of a page bug.
    """.trimIndent()

    private val DESCRIPTION = """
Create or update a work: a persistent HTML/CSS/JavaScript app saved in the user's work library (作品) that they can open, play and come back to later.
Use when the user asks you to build, revise or deliver an app, tool, game, page or other interactive product they will use or keep. Do not use it for a one-off explanation diagram or a text/code answer.
Omit work_id to create a new work. To change an existing work, call work_read to get the current version, then pass its work_id, base_version = that version number, and the complete file list of the new version; every version is a full snapshot and old versions stay available. Send the complete file list every time, not a diff.
The app opens from index.html. Use relative paths, keep CSS and JavaScript inside the files, and make it self-contained so it still runs offline. The work's saved data is kept across versions and restores.
On success the work card is shown in the conversation. Refer to the work by title in the reply; do not paste its source.
    """.trimIndent()

    private val FILES_GUIDE =
        "Complete files of this version. index.html is required and is the entry page. Max ${WorkFiles.MAX_FILES} files, " +
            "max $MAX_FILE_CHARS characters each."
}
