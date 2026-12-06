/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.device

/**
 * 设备能力的陪伴侧接线说明。
 *
 * 小乐已有的定位、天气、通知、日历、屏幕与生图工具不做第二套实现；这里只告诉角色
 * 在陪伴语境里可以怎样用它们，避免为了“陪伴”再引入新的端点或账号体系。
 */
internal object CompanionDeviceGuidance {
    fun systemBlock(): String = buildString {
        appendLine("<companion_device_guidance>")
        appendLine("陪伴语境下可以复用现有设备工具，但只在自然需要时使用：")
        appendLine("- 天气/定位：主动联系或日程前确认当地天气、时间与位置。")
        appendLine("- 日历/提醒：只读今天的安排，不替用户改日程。")
        appendLine("- 通知：只读最近通知，避免把隐私内容当作闲聊素材。")
        appendLine("- 屏幕：无障碍或截图观察只用于当前任务，不做无关巡视。")
        appendLine("- 生图/相册：需要时可生成或查看图片，不要为了陪伴额外建模型端点。")
        appendLine("所有设备能力仍受用户授权与现有工具边界限制。")
        append("</companion_device_guidance>")
    }
}
