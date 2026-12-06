package ai.xiaole.app.autonomy

import android.content.Context

/**
 * 进程内唯一 AutonomyPolicyRepository。
 * UI 与 Runtime 必须读取同一实例，避免页面切换后各自持有旧策略。
 */
internal object AutonomyPolicyStoreProvider {
    @Volatile
    private var repository: AutonomyPolicyRepository? = null

    fun get(context: Context): AutonomyPolicyRepository =
        repository ?: synchronized(this) {
            repository ?: AutonomyPolicyRepository(
                SharedPreferencesAutonomyPolicyStorage(context.applicationContext),
            ).also { repository = it }
        }
}
