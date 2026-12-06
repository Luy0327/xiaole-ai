/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

/** 阻止凭据类正文进入来源或事实库；宁可少记一条，也不把秘密写入长期数据。 */
internal object MemorySensitiveContent {
    private val pattern = Regex(
        "password|passwd|验证码|动态码|校验码|密码|密钥|私钥|口令|" +
            "api[_ -]?key|secret|private[_ -]?key|身份证|护照|银行卡|信用卡|cvv|otp",
        RegexOption.IGNORE_CASE,
    )

    fun contains(text: String): Boolean = pattern.containsMatchIn(text)
}
