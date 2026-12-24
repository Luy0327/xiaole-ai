package io.github.luy.xiaoleai.agent.tool

import io.github.luy.xiaoleai.agent.approval.ApprovalCategory
import io.github.luy.xiaoleai.agent.approval.ApprovalClassifier
import io.github.luy.xiaoleai.agent.model.format.AgentTraceFormatter
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidBuildIntegrationTest {
    private val formatter = AgentTraceFormatter()

    @Test
    fun approvalClassifiesMutatingActionsAndLeavesReadOnlyActionsToRun() {
        listOf("prepare", "build", "sdk", "install").forEach { action ->
            val classified = ApprovalClassifier.classify(
                "android_build",
                JSONObject().put("action", action),
            )
            assertEquals("action=$action", ApprovalCategory.TERMINAL, classified?.category)
        }
        listOf("status", "apks").forEach { action ->
            assertNull(action, ApprovalClassifier.classify("android_build", JSONObject().put("action", action)))
        }
        assertEquals(
            "gradlew · assembleDebug · /workspace/demo",
            ApprovalClassifier.detailFor(
                ApprovalCategory.TERMINAL,
                "android_build",
                JSONObject().put("action", "build").put("task", "assembleDebug").put("project", "/workspace/demo"),
            ),
        )
        assertEquals(
            "platforms;android-37.2 build-tools;37.0.0",
            ApprovalClassifier.detailFor(
                ApprovalCategory.TERMINAL,
                "android_build",
                JSONObject().put("action", "sdk").put("packages", "platforms;android-37.2 build-tools;37.0.0"),
            ),
        )
    }

    @Test
    fun traceSummarizesArgumentsWithActionAndTask() {
        assertEquals(
            "检查 Android 构建环境",
            formatter.summarizeArguments(AgentModelClient.ToolCall("1", "android_build", "{\"action\":\"status\"}")),
        )
        assertEquals(
            "准备 Android 构建工具链",
            formatter.summarizeArguments(AgentModelClient.ToolCall("2", "android_build", "{\"action\":\"prepare\"}")),
        )
        assertEquals(
            "构建 Android 项目 · :app:assembleDebug",
            formatter.summarizeArguments(
                AgentModelClient.ToolCall("3", "android_build", "{\"action\":\"build\",\"task\":\":app:assembleDebug\"}"),
            ),
        )
        assertEquals(
            "安装 Android 应用",
            formatter.summarizeArguments(AgentModelClient.ToolCall("4", "android_build", "{\"action\":\"install\"}")),
        )
        assertEquals(
            "安装 Android SDK 组件",
            formatter.summarizeArguments(AgentModelClient.ToolCall("5", "android_build", "{\"action\":\"sdk\"}")),
        )
    }

    @Test
    fun traceSummarizesResultsAndFailures() {
        assertEquals(
            "后台构建已启动",
            formatter.summarizeResult(
                "android_build",
                AgentModelClient.ToolResult("{\"ok\":true,\"tool\":\"android_build\",\"action\":\"build\",\"job_id\":\"j1\"}"),
            ),
        )
        assertEquals(
            "Android 构建工具链已就绪",
            formatter.summarizeResult(
                "android_build",
                AgentModelClient.ToolResult("{\"ok\":true,\"tool\":\"android_build\",\"action\":\"status\",\"toolchain_ready\":true}"),
            ),
        )
        assertEquals(
            "Android 构建工具链未就绪",
            formatter.summarizeResult(
                "android_build",
                AgentModelClient.ToolResult("{\"ok\":true,\"tool\":\"android_build\",\"action\":\"status\",\"toolchain_ready\":false}"),
            ),
        )
        assertEquals(
            "SDK 组件安装已启动",
            formatter.summarizeResult(
                "android_build",
                AgentModelClient.ToolResult("{\"ok\":true,\"tool\":\"android_build\",\"action\":\"sdk\",\"job_id\":\"j2\"}"),
            ),
        )
        assertEquals(
            "找到 2 个 APK",
            formatter.summarizeResult(
                "android_build",
                AgentModelClient.ToolResult("{\"ok\":true,\"tool\":\"android_build\",\"action\":\"apks\",\"count\":2}"),
            ),
        )
        val failed = formatter.summarizeResult(
            "android_build",
            AgentModelClient.ToolResult(
                "{\"ok\":false,\"code\":\"TOOLCHAIN_NOT_READY\",\"message\":\"Android 构建工具链未就绪\"}",
            ),
        )
        assertTrue(failed, failed.contains("失败") && failed.contains("code=TOOLCHAIN_NOT_READY"))
    }
}
