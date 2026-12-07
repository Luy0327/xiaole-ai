package ai.xiaole.app.agent.companion

import ai.xiaole.app.agent.companion.device.CompanionDeviceContextExecutor
import org.json.JSONObject
import java.util.Locale

/** Host-derived intent gates. Tool arguments may narrow a request, never grant one. */
internal object CompanionToolInvocationPolicy {
    fun explicitDeviceCapabilities(prompt: String): Set<CompanionDeviceContextExecutor.Capability> {
        val text = prompt.normalized()
        if (text.isBlank() || containsNegatedRequest(text) || !hasExplicitReadIntent(text)) return emptySet()
        return buildSet {
            if (hasAny(text, "位置", "地点", "我在哪", "当前在哪", "当前位置", "定位", "location", "where am i")) {
                add(CompanionDeviceContextExecutor.Capability.LOCATION)
            }
            if (hasAny(text, "日历", "行程", "今天安排", "日程安排", "calendar", "schedule")) {
                add(CompanionDeviceContextExecutor.Capability.CALENDAR)
            }
            if (hasAny(text, "通知", "通知栏", "通知摘要", "notifications")) {
                add(CompanionDeviceContextExecutor.Capability.NOTIFICATIONS)
            }
            if (hasAny(text, "应用使用情况", "使用时长", "屏幕使用时间", "app usage", "screen time")) {
                add(CompanionDeviceContextExecutor.Capability.APP_USAGE)
            }
            if (hasAny(text, "健康摘要", "健康数据", "步数", "睡眠数据", "运动数据", "心率", "health summary", "health data")) {
                add(CompanionDeviceContextExecutor.Capability.HEALTH)
            }
            if (hasAny(text, "设备状态", "电量", "勿扰状态", "铃声模式", "网络状态", "battery status", "device state")) {
                add(CompanionDeviceContextExecutor.Capability.DEVICE_STATE)
            }
        }
    }

    fun allowsAnyCreativeWrite(prompt: String): Boolean = allowsCreativeIntent(prompt)

    private fun allowsCreativeIntent(prompt: String): Boolean {
        val text = prompt.normalized()
        return text.isNotBlank() && !containsNegatedRequest(text) && hasAny(
            text,
            "创作", "写一篇", "写个故事", "写一个故事", "写小说", "写故事", "写剧本", "续写", "继续写", "接着写",
            "保存作品", "保存章节", "保存正文", "保存这段", "保存到书柜", "写入书柜", "存入书柜",
            "新建作品", "新建一个作品", "创建作品", "创建一个作品", "建立作品", "新建小说", "新建一个小说", "新建项目", "建个故事项目",
            "修改作品", "更新作品", "修改项目", "更新项目", "编辑作品", "改一下设定",
            "append to the story", "continue writing", "create a story", "save this chapter", "store this draft",
        )
    }

    fun allowsCreativeWrite(prompt: String, args: JSONObject): Boolean {
        if (!ai.xiaole.app.agent.companion.creative.CreativeToolCatalog.isWriteAction(args)) return true
        val text = prompt.normalized()
        if (!allowsCreativeIntent(text)) return false
        val action = args.optString("action").trim().lowercase(Locale.ROOT)
        return when (action) {
            "create" -> !hasAny(text, "不要新建", "别新建", "不要创建", "别创建", "do not create", "don't create") &&
                hasAny(text, "新建作品", "创建作品", "建立作品", "新建小说", "新建创作项目", "创建创作项目", "start a story project", "create a story")
            "update" -> !hasAny(text, "不要修改", "别修改", "不要更新", "别更新", "do not update", "don't update") &&
                hasAny(text, "修改作品", "更新作品", "修改项目设定", "更新项目设定", "调整故事设定", "update the story project", "revise the project")
            "append" -> !hasAny(text, "不要续写", "别续写", "不要保存", "别保存", "不要写", "别写", "do not continue", "don't continue", "do not append", "don't append") &&
                hasAny(text, "写一篇", "写个故事", "写一个故事", "写小说", "写故事", "写剧本", "续写", "继续写", "接着写", "保存作品", "保存章节", "保存正文", "append to the story", "continue writing")
            else -> false
        }
    }

    fun allowsLegacyCompanionWrite(prompt: String, toolName: String, args: JSONObject): Boolean {
        val text = prompt.normalized()
        if (text.isBlank()) return false
        return when (toolName) {
            "companion_plan" -> when (args.optString("action").trim().lowercase(Locale.ROOT)) {
                "add" -> hasAny(text, "安排日程", "加入日程", "记入日程", "添加日程", "给你安排", "add a plan", "schedule this")
                "complete" -> hasAny(text, "标记日程完成", "把日程标记为完成", "完成这条日程", "mark the plan complete", "complete the plan")
                else -> true
            }
            "companion_journal" -> hasAny(text, "写日记", "写进日记", "记录日记", "记下日记", "记录梦境", "写下梦境", "write a diary", "write a journal")
            "companion_together" -> hasAny(text, "记下我们一起", "记录我们一起", "记录一起", "记下这次一起", "record that we", "log our activity")
            "companion_game" -> hasAny(text, "玩猜拳", "玩个游戏", "玩游戏", "来一局", "play rock paper scissors", "play a game")
            else -> true
        }
    }

    fun allowsTogetherWrite(prompt: String, args: JSONObject): Boolean {
        if (!ai.xiaole.app.agent.companion.together.CompanionTogetherToolCatalog.isWriteAction(args)) return true
        val text = prompt.normalized()
        val action = args.optString("action").trim().lowercase(Locale.ROOT)
        val mode = args.optString("mode").trim().lowercase(Locale.ROOT)
        if (text.isBlank()) return false
        return when (action) {
            "begin" -> when (mode) {
                "voice" -> !hasAny(text, "不要打电话", "别打电话", "不要通话", "别通话", "do not call", "don't call") &&
                    hasAny(text, "打电话", "通话", "语音通话", "一起聊天", "call me", "voice call")
                "watch" -> !hasAny(text, "不要一起看", "别一起看", "不要观影", "don't watch") &&
                    hasAny(text, "一起看", "陪我看", "共同观影", "一起观影", "watch together")
                "work" -> !hasAny(text, "不要协作", "别协作", "不要一起工作", "don't work together") &&
                    hasAny(text, "一起工作", "陪我工作", "协作", "陪我学习", "一起学习", "work together")
                else -> false
            }
            "update" -> !hasAny(text, "不要更新", "别更新", "不要记录", "别记录", "don't update", "don't log") &&
                hasAny(text, "更新进度", "记录进度", "更新当前步骤", "更新会话记录", "update progress")
            "end" -> !hasAny(text, "不要结束", "别结束", "不要挂断", "别挂断", "don't end", "do not end") &&
                hasAny(text, "结束记录", "结束共同活动", "停止记录", "结束通话", "挂断", "结束观影记录", "结束协作记录", "end the session")
            else -> false
        }
    }

    private fun containsNegatedDeviceRequest(text: String): Boolean = containsNegatedRequest(text)

    private fun containsNegatedRequest(text: String): Boolean = hasAny(
        text,
        "不要读取", "不要查看", "别读取", "别查看", "不需要读取", "不需要查看", "不要用位置", "无需查看",
        "不要读", "别读", "不要看", "别看", "不要记录", "别记录", "不要保存", "别保存", "不需要保存",
        "不要写", "别写", "不要创作", "不需要创作", "不要添加", "别添加", "不要开始", "别开始", "不要结束", "别结束",
        "don't read", "do not read", "don't check", "do not check", "don't save", "do not save", "don't write", "do not write",
    )

    private fun hasExplicitReadIntent(text: String): Boolean = hasAny(
        text,
        "查看", "读取", "读一下", "查一下", "查查", "告诉我", "看看我的", "汇总", "统计",
        "显示", "查询", "帮我看", "帮我查", "想知道", "了解一下", "看一下", "读一读",
        "show me", "check my", "read my", "look up", "tell me my", "summarize my", "how many",
    )

    private fun String.normalized(): String = trim().lowercase(Locale.ROOT)

    private fun hasAny(text: String, vararg phrases: String): Boolean = phrases.any(text::contains)
}
