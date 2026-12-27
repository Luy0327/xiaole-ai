package io.github.luy.xiaoleai.agent.model.provider

import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.core.AppStrings
import org.json.JSONObject

internal data class BuiltinInferenceError(val summary: String, val details: String) {
    companion object {
        private val requestSuffix = Regex("""(?i)\s*\(request id: ([\w.:-]{1,160})\)$""")
        private val codeSuffix = Regex("""(?i)\s*\(code: [\w.:-]+\)$""")
        private val machineCode = Regex("""[A-Z0-9]+|[\w.:-]*[_.:-][\w.:-]+""")

        fun describe(
            failure: AgentModelFailure,
            status: Int?,
            error: JSONObject?,
            response: JSONObject?,
            body: String,
        ): BuiltinInferenceError {
            val raw = error.text("message") ?: response.text("error") ?: body.trim().takeIf {
                response == null && it.firstOrNull() !in listOf('<', '{', '[')
            }.orEmpty()
            val suffix = requestSuffix.find(raw)
            val requestId = error.text("request_id") ?: error.text("requestId")
                ?: response.text("request_id") ?: response.text("requestId") ?: suffix?.groupValues?.get(1)
            val message = raw.removeSuffix(suffix?.value.orEmpty()).replace(codeSuffix, "").trim()
            val code = error.text("code")
            val gatewayReason = reason(message.substringBefore(": "))
            val summary = when {
                failure.balanceExhausted || failure.keyQuotaExhausted || failure.code == AgentModelFailure.CYBER_BLOCKED ||
                    failure.code == "CONTEXT_OVERFLOW" || failure.code == "PROVIDER_AUTH_FAILED" -> failure.message.orEmpty()
                else -> reason(code) ?: gatewayReason ?: reason(error.text("status"))
                    ?: reason((status ?: error?.opt("code") as? Number)?.toString()) ?: reason(error.text("type"))
                    ?: AppStrings.get(R.string.model_err_service_failed, "模型服务这次没有完成请求。")
            }
            val detail = if (gatewayReason != null) message.substringAfter(": ", "") else message
            val details = listOfNotNull(
                status?.let { "HTTP $it" },
                ProviderParameterDiagnostics.describe(error, includeCode = false),
                detail.takeUnless {
                    it.isBlank() || it == code || it == summary || machineCode.matches(it) ||
                        it.equals("Insufficient balance", ignoreCase = true) || it.equals("token quota insufficient", ignoreCase = true)
                },
                requestId?.let { AppStrings.get(R.string.maple_inference_request_id, "请求 ID：%1\$s", it) },
            ).joinToString("\n")
            return BuiltinInferenceError(summary, details)
        }

        private fun JSONObject?.text(key: String): String? = (this?.opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }

        private fun reason(value: String?): String? = when (value?.uppercase()) {
            "INVALID_API_KEY", "INVALID API KEY", "AUTHENTICATION_ERROR", "UNAUTHENTICATED", "401" ->
                AppStrings.get(R.string.maple_inference_invalid_key, "当前 API Key 无效，请重新同步密钥或检查手动填写的密钥。")
            "API_KEY_REQUIRED" -> AppStrings.get(R.string.maple_inference_missing_key, "请求缺少 API Key，请先同步或填写密钥。")
            "TOKEN_DISABLED" -> AppStrings.get(R.string.maple_inference_key_disabled, "当前 API Key 已停用，请在控制台启用或换用其他密钥。")
            "TOKEN_EXPIRED" -> AppStrings.get(R.string.maple_inference_key_expired, "当前 API Key 已过期，请更新有效期或换用其他密钥。")
            "ACCESS_DENIED", "ACCESS DENIED", "PERMISSION_ERROR", "PERMISSION_DENIED", "403" ->
                AppStrings.get(R.string.maple_inference_access_denied, "请求被拒绝，请检查账户、密钥和模型的访问权限。")
            "MODEL_NOT_FOUND", "NOT_FOUND_ERROR", "NOT_FOUND", "404" ->
                AppStrings.get(R.string.model_err_model_unavailable, "当前密钥或分组下没有这个模型，请换一个模型或切换分组。")
            "MODEL_UNAVAILABLE", "THE REQUESTED MODEL IS TEMPORARILY UNAVAILABLE, PLEASE RETRY LATER" ->
                AppStrings.get(R.string.maple_inference_model_unavailable, "当前模型暂时不可用，请稍后重试或切换模型。")
            "INVALID_REQUEST", "THE REQUEST IS INVALID", "INVALID_REQUEST_ERROR", "INVALID_ARGUMENT", "FAILED_PRECONDITION", "400", "422" ->
                AppStrings.get(R.string.maple_inference_invalid_request, "模型请求无效，请检查输入和模型参数。")
            "ABORTED", "409" -> AppStrings.get(R.string.maple_inference_aborted, "请求与当前状态冲突，请重新提交。")
            "UNIMPLEMENTED", "501" -> AppStrings.get(R.string.maple_inference_unsupported, "模型服务不支持此操作。")
            "REQUEST_TOO_LARGE", "413" -> AppStrings.get(R.string.maple_inference_request_too_large, "请求内容过大，请缩短输入或减少附件。")
            "CONTENT_BLOCKED", "PROMPT_BLOCKED", "SENSITIVE_WORDS_DETECTED" ->
                AppStrings.get(R.string.maple_inference_content_blocked, "请求被内容策略拦截。")
            "REQUEST_REJECTED" -> AppStrings.get(R.string.model_err_request_rejected, "模型服务拒绝了这次请求。")
            "RESPONSE_REJECTED" -> AppStrings.get(R.string.maple_inference_response_rejected, "模型回复被服务端拦截。")
            "REQUEST_PLUGIN_FAILED" -> AppStrings.get(R.string.maple_inference_plugin_failed, "服务端处理请求时插件出错。")
            "RATE_LIMITED", "RATE_LIMIT_ERROR", "RATE_LIMIT_EXCEEDED", "RESOURCE_EXHAUSTED", "429" ->
                AppStrings.get(R.string.maple_inference_rate_limited, "请求已达到频率限制，请稍后重试。")
            "UPSTREAM_UNAVAILABLE", "PROVIDER_UNAVAILABLE", "SERVICE_UNAVAILABLE", "UNAVAILABLE", "503" ->
                AppStrings.get(R.string.maple_inference_unavailable, "模型服务暂时不可用，请稍后重试。")
            "UPSTREAM_ERROR", "API_ERROR", "502" -> AppStrings.get(R.string.maple_inference_upstream_error, "模型服务返回错误，请稍后重试。")
            "UPSTREAM_TIMEOUT", "DEADLINE_EXCEEDED", "408", "504", "524" ->
                AppStrings.get(R.string.maple_inference_timeout, "模型服务响应超时，请稍后重试。")
            "GET_CHANNEL_FAILED", "CHANNEL:NO_AVAILABLE_KEY", "OVERLOADED", "OVERLOADED_ERROR", "529" ->
                AppStrings.get(R.string.model_err_service_busy, "模型服务暂时繁忙。")
            "INTERNAL_ERROR", "INTERNAL", "500" -> AppStrings.get(R.string.maple_inference_internal, "模型服务发生内部错误，请稍后重试。")
            else -> null
        }
    }
}
