package io.github.luy.xiaoleai.ui.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.core.AndroidAgentLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 桌面图标选项。每个选项是清单里一个指向 [LauncherActivity] 的 activity-alias，同一时刻只启用一个。
 *
 * [componentClass] 发布后不能改名：桌面上的图标按组件名记录，改名会让用户摆在桌面上的图标失效。
 * [Initial] 沿用此前的启动入口名 `ui.MainActivity`，升级后桌面上已有的图标不受影响。
 * 图标资源由 tools/render_xiaole_icons.py 生成。
 */
internal enum class MapleAppIcon(
    val componentClass: String,
    @StringRes val labelRes: Int,
    @DrawableRes val previewRes: Int,
) {
    Initial("io.github.luy.xiaoleai.ui.MainActivity", R.string.maple_app_icon_initial, R.drawable.app_icon_preview_initial),
    Code("io.github.luy.xiaoleai.launcher.IconCode", R.string.maple_app_icon_code, R.drawable.app_icon_preview_code),
    Glass("io.github.luy.xiaoleai.launcher.IconGlass", R.string.maple_app_icon_glass, R.drawable.app_icon_preview_glass),
    Source("io.github.luy.xiaoleai.launcher.IconSource", R.string.maple_app_icon_source, R.drawable.app_icon_preview_source),
    Dawn("io.github.luy.xiaoleai.launcher.IconDawn", R.string.maple_app_icon_dawn, R.drawable.app_icon_preview_dawn),
    Prompt("io.github.luy.xiaoleai.launcher.IconPrompt", R.string.maple_app_icon_prompt, R.drawable.app_icon_preview_prompt),
    Paper("io.github.luy.xiaoleai.launcher.IconPaper", R.string.maple_app_icon_paper, R.drawable.app_icon_preview_paper),
    Ink("io.github.luy.xiaoleai.launcher.IconInk", R.string.maple_app_icon_ink, R.drawable.app_icon_preview_ink),
    Badge("io.github.luy.xiaoleai.launcher.IconBadge", R.string.maple_app_icon_badge, R.drawable.app_icon_preview_badge),
    Neon("io.github.luy.xiaoleai.launcher.IconNeon", R.string.maple_app_icon_neon, R.drawable.app_icon_preview_neon),
}

/** 别名只启动这个无界面入口，实际任务的根始终是 MainActivity，不随图标切换而失效。 */
class LauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent.makeMainActivity(ComponentName(this, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

internal sealed interface AppIconSwitch {
    data object Applied : AppIconSwitch
    data class Failed(val reason: String) : AppIconSwitch
}

internal object MapleAppIcons {
    fun current(context: Context): MapleAppIcon {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        val enabled = context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo.name }
        return MapleAppIcon.entries.firstOrNull { it.componentClass in enabled } ?: MapleAppIcon.Initial
    }

    // minSdk 34：把所有别名一次提交给系统，失败时不会留下半套切换状态。
    suspend fun switchTo(context: Context, icon: MapleAppIcon): AppIconSwitch = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        try {
            app.packageManager.setComponentEnabledSettings(MapleAppIcon.entries.map { entry ->
                PackageManager.ComponentEnabledSetting(
                    ComponentName(app, entry.componentClass),
                    if (entry == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP or PackageManager.SYNCHRONOUS,
                )
            })
            AppIconSwitch.Applied
        } catch (failure: RuntimeException) {
            AndroidAgentLogger.warn("App icon switch failed: target=${icon.name} type=${failure.javaClass.simpleName}")
            AppIconSwitch.Failed(failure.message?.takeIf(String::isNotBlank) ?: failure.javaClass.simpleName)
        }
    }
}
