package io.github.luy.xiaoleai.agent.work

import io.github.luy.xiaoleai.agent.model.catalog.AgentToolSchema
import io.github.luy.xiaoleai.data.model.WorkFiles
import org.json.JSONArray
import org.json.JSONObject

/** 模型可见的 `show_work` 定义：创建或更新作品库里的 HTML、CSS、JavaScript 应用。 */
internal object WorkToolCatalog {
    const val TOOL_NAME = "show_work"
    const val MAX_FILE_CHARS = 400_000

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

    private val DESCRIPTION = """
Create or update a work: a persistent HTML/CSS/JavaScript app saved in the user's work library (作品) that they can open, play and come back to later.
Use when the user asks you to build, revise or deliver an app, tool, game, page or other interactive product they will use or keep. Do not use it for a one-off explanation diagram or a text/code answer.
Omit work_id to create a new work. To change an existing work, pass its work_id and the complete file list of the new version; every version is a full snapshot and old versions stay available. Send the complete file list every time, not a diff.
The app opens from index.html. Use relative paths, keep CSS and JavaScript inside the files, and make it self-contained so it still runs offline. The work's saved data is kept across versions and restores.
On success the work card is shown in the conversation. Refer to the work by title in the reply; do not paste its source.
    """.trimIndent()

    private val FILES_GUIDE =
        "Complete files of this version. index.html is required and is the entry page. Max ${WorkFiles.MAX_FILES} files, " +
            "max $MAX_FILE_CHARS characters each."
}
