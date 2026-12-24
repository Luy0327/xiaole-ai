package io.github.luy.xiaoleai.agent.model.catalog

import io.github.luy.xiaoleai.agent.terminal.linux.AndroidSdk
import org.json.JSONArray
import org.json.JSONObject

/** android_build 工具：手机内 Android 工程的工具链准备、构建、产物定位与安装。 */
internal object AgentAndroidToolCatalog {
    const val TOOL_NAME = "android_build"
    val names = setOf(TOOL_NAME)

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "在手机内构建 Android 项目。status 检查 Linux 环境、Android SDK/JDK 与项目就绪情况；" +
                    "prepare 安装或修复工具链（JDK 21 + Android SDK 命令行工具、platform-tools、platforms;android-36、build-tools;36.0.0，较慢，带真实进度）；" +
                    "build 在 Linux 环境后台运行 Gradle 任务并返回 job_id，用 terminal_job 的 read/wait 查看结果；" +
                    "sdk 用 sdkmanager 在后台补装其他 SDK 组件（如 platforms;android-37.2、build-tools;37.0.0）；" +
                    "apks 列出项目构建出的 APK；install 把 APK 交给系统安装确认页（需要用户确认）。" +
                    "首次构建先 status，缺少工具链先 prepare，确认就绪后再 build；构建成功后用 apks 找到产物再 install。" +
                    "项目目录应在工作区或已挂载的共享存储内，路径按 Android 侧写法传入。项目自带 gradlew 时用 Wrapper；没有 gradlew 时用工具链安装的 Gradle ${AndroidSdk.GRADLE_VERSION} 构建（缺 Wrapper 也能构建）。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("action", text("要执行的动作。").put("enum", JSONArray(listOf("status", "prepare", "build", "sdk", "apks", "install"))))
                            .put("project", text("项目根目录（Android 侧路径，工作区下的文件夹或共享存储目录）；status 可省略以查看全局环境。"))
                            .put("task", text("build 的 Gradle 任务，默认 assembleDebug；例如 :app:assembleDebug、assembleRelease。"))
                            .put("gradle_args", text("build 的额外 Gradle 参数（空格分隔），例如 --stacktrace -Pfoo=bar。"))
                            .put("timeout_ms", integer("build 的构建时间上限，默认 1800000 毫秒，最多 3600000；sdk 同理。"))
                            .put("use_wrapper", bool("build 是否优先用项目的 gradlew，默认 true；False 时用工具链随装的 Gradle 8.14.3。"))
                            .put("packages", text("sdk 要安装的 sdkmanager 包名，空格分隔，例如 platforms;android-37.2 build-tools;37.0.0。"))
                            .put("apk", text("install 要安装的 APK 路径（Android 侧）；省略时取 apks 返回的最新一个。")),
                    )
                    .put("required", JSONArray(listOf("action")))
                    .put("additionalProperties", false),
            ),
        )
    }

    private fun text(description: String) = JSONObject().put("type", "string").put("description", description)
    private fun integer(description: String) = JSONObject().put("type", "integer").put("description", description)
    private fun bool(description: String) = JSONObject().put("type", "boolean").put("description", description)
}
