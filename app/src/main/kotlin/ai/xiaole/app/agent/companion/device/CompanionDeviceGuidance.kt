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
        appendLine("陪伴语境下可复用现有设备工具，但设备上下文只响应用户本轮明确请求，不可主动探查：")
        appendLine("- 用户明确要求查看现实设备信息时，调用 companion_device_context，并只请求用户点名的最小类别。")
        appendLine("- 地点、日历、通知、应用使用情况、健康摘要分别核验当前系统授权；无法证明授权时跳过，不申请权限、不改设置。")
        appendLine("- 只使用类别对应的精简摘要：不读通知正文、不暴露应用包名、不注入精确坐标或详细健康记录。")
        appendLine("- 设备上下文只允许当前前台回合的只读查询；不做后台定位、摄像头采集或自动发送。")
        appendLine("- 天气、日历/提醒、通知、屏幕和媒体等其它设备能力继续走既有授权工具，只服务当前任务。")
        appendLine("所有设备能力仍受用户授权与现有工具边界限制。")
        append("</companion_device_guidance>")
    }
}
