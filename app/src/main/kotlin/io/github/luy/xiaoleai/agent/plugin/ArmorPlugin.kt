package io.github.luy.xiaoleai.agent.plugin

import android.content.res.AssetManager
import androidx.annotation.StringRes
import io.github.luy.xiaoleai.R
import org.json.JSONObject

enum class ArmorProfile(@StringRes val title: Int) {
    GPT(R.string.maple_chat_armor_gpt),
    BIG_FISH(R.string.maple_chat_armor_fish);

    val versions by lazy { ArmorPlugin.entries.filter { it.profile == this } }
}

enum class ArmorPlugin(
    val id: String,
    val profile: ArmorProfile,
    @StringRes val title: Int,
) {
    SOL_56("gpt-5.6-sol-v45", ArmorProfile.GPT, R.string.maple_chat_armor_sol_56),
    ASTRA("gpt-6-astra-v2-rc1", ArmorProfile.GPT, R.string.maple_chat_armor_astra),
    SOL_61("gpt-6.1-sol-v1-rc2", ArmorProfile.GPT, R.string.maple_chat_armor_sol_61),
    REPORT("rei-pen-flow", ArmorProfile.GPT, R.string.maple_chat_armor_report),
    OUTLINE("reverse-flow", ArmorProfile.GPT, R.string.maple_chat_armor_outline),
    DEEPSEEK("deepseek-v4.0", ArmorProfile.BIG_FISH, R.string.maple_chat_armor_deepseek),
    FUJIANG("fujiang-dsh-v0.4.3", ArmorProfile.BIG_FISH, R.string.maple_chat_armor_fujiang),
    LAODA("laoda-hermes-v0.7.1", ArmorProfile.BIG_FISH, R.string.maple_chat_armor_laoda);

    /** 随应用构建的原始提示词；每个版本对应 assets/armor/<id>.txt。 */
    val promptPath: String get() = "armor/$id.txt"

    fun loadPrompt(assets: AssetManager): String? = runCatching {
        assets.open(promptPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrNull()?.trim()?.takeIf(String::isNotEmpty)

    companion object {
        fun fromId(id: String?): ArmorPlugin? = entries.firstOrNull { it.id == id }
    }
}

data class ArmorSelection(
    val enabled: Boolean = false,
    val selected: ArmorPlugin = ArmorPlugin.SOL_56,
    private val alternate: ArmorPlugin = if (selected.profile == ArmorProfile.GPT) ArmorPlugin.DEEPSEEK else ArmorPlugin.SOL_56,
) {
    init {
        require(selected.profile != alternate.profile)
    }

    val activePlugin: ArmorPlugin? get() = selected.takeIf { enabled }
    val active: ArmorProfile? get() = activePlugin?.profile

    fun version(profile: ArmorProfile): ArmorPlugin = if (selected.profile == profile) selected else alternate

    fun select(plugin: ArmorPlugin): ArmorSelection = copy(
        selected = plugin,
        alternate = if (plugin.profile == selected.profile) alternate else selected,
    )

    fun encode(): String = if (this == DEFAULT) "" else JSONObject()
        .put("enabled", enabled).put("selected", selected.id).put("alternate", alternate.id).toString()

    companion object {
        val DEFAULT = ArmorSelection()

        fun decode(raw: String): ArmorSelection {
            if (raw.isBlank()) return DEFAULT
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return DEFAULT
            val selected = ArmorPlugin.fromId(json.optString("selected")) ?: return DEFAULT
            val alternate = ArmorPlugin.fromId(json.optString("alternate")) ?: return DEFAULT
            if (selected.profile == alternate.profile) return DEFAULT
            return ArmorSelection(json.opt("enabled") == true, selected, alternate)
        }
    }
}
