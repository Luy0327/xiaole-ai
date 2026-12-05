package ai.xiaole.app.autonomy

import android.content.Context

/**
 * AutonomyPolicy 的独立偏好文件。
 * 不改写 Prefs 的工具开关，也不从 SharedPreferences 导入旧能力状态。
 */
class SharedPreferencesAutonomyPolicyStorage(context: Context) : AutonomyPolicyStorage {
    private val preferences = context.applicationContext.getSharedPreferences(
        "xiaole_autonomy_policy_v1",
        Context.MODE_PRIVATE,
    )

    override fun load(): AutonomyPolicy = runCatching {
        val values = preferences.all.mapNotNull { (key, value) ->
            (value as? String)?.let { key to it }
        }.toMap()
        AutonomyPolicyCodec.decode(values)
    }.getOrDefault(AutonomyPolicy())

    override fun save(policy: AutonomyPolicy) {
        val editor = preferences.edit()
        // 专用于 AutonomyPolicy 的独立文件；清除只针对本策略，避免陈旧例外/到期残留。
        editor.clear()
        AutonomyPolicyCodec.encode(policy).forEach { (key, value) ->
            editor.putString(key, value)
        }
        check(editor.commit()) { "Failed to save AutonomyPolicy" }
    }
}
