package ai.xiaole.app.agent.imagegen

/** Character-image request controls that are safe to keep separate from Android and provider I/O. */
internal enum class CharacterImageMode(val wireValue: String, val label: String) {
    SELFIE("selfie", "自拍"),
    PORTRAIT("portrait", "角色肖像");

    companion object {
        fun fromWireValue(value: String?): CharacterImageMode? =
            entries.firstOrNull { it.wireValue == value?.trim()?.lowercase() }
    }
}

/** Pure prompt augmentation; it never introduces an image or a local asset path. */
internal object CharacterImagePrompt {
    fun compile(
        prompt: String,
        mode: CharacterImageMode,
        characterName: String,
        characterAppearance: String,
        referenceSelected: Boolean,
    ): String {
        val name = characterName.trim().take(120)
        require(name.isNotEmpty()) { "角色身份不可用" }
        val appearance = characterAppearance.trim().take(1200)
        val modeInstruction = when (mode) {
            CharacterImageMode.SELFIE -> "生成$name 的自拍照，保持角色身份特征一致；画面呈现自然的手机自拍视角，不擅自改变年龄、发色、眼睛、标志性配饰等已确认特征。"
            CharacterImageMode.PORTRAIT -> "生成$name 的角色肖像，保持角色身份特征一致；不得擅自改变年龄、发色、眼睛、标志性配饰等已确认特征。"
        }
        return buildString {
            append(prompt.trim())
            append("\n\n角色身份要求：")
            append(modeInstruction)
            if (appearance.isNotEmpty()) append("\n角色可见外观：").append(appearance)
            if (referenceSelected) append("\n必须遵守已明确提交的本会话身份参考图，保持与参考图中同一角色一致，不可因提示词变化而替换成新人物。")
        }
    }
}

/** Strict allowlist for roleplay image references. An empty selection is never guessed. */
internal object CharacterImageReferencePolicy {
    const val LATEST_USER_IMAGE = "latest_user_image"
    const val LATEST_GENERATED_IMAGE = "latest_generated_image"

    fun validate(values: List<String>): List<String> {
        require(values.isNotEmpty()) { "角色身份一致性模式需要明确选择本会话用户图片或本会话最近生成图片作为参考。" }
        val normalized = values.map { it.trim().lowercase() }
        require(normalized.all { it == LATEST_USER_IMAGE || it == LATEST_GENERATED_IMAGE }) {
            "角色身份参考只允许本会话最新用户图片或本会话最近生成图片；不接受任意路径、远程 URL、data URL 或其他图片 ID。"
        }
        return normalized
    }
}
