package io.github.luy.xiaoleai.data.model

/** 设备在个人 AGI 中的角色。 */
internal enum class DeviceRole(val wire: String) {
    PRIMARY("primary"),
    LINK("link"),
    DESKTOP("desktop");

    companion object {
        fun fromWire(value: String?): DeviceRole? = entries.firstOrNull { it.wire == value }
    }
}

/** 配对设备被允许的能力；未授予的能力一律不可用（默认拒绝）。 */
internal enum class DeviceCapability(val wire: String) {
    FILES("files"),
    SHARE("share"),
    NOTIFICATIONS("notifications"),
    APP_CONTROL("app_control");

    companion object {
        fun fromWire(value: String?): DeviceCapability? = entries.firstOrNull { it.wire == value }
    }
}

internal data class PairedDevice(
    val id: String,
    val name: String,
    val role: DeviceRole,
    val capabilities: Set<String>,
    val pairedAtMs: Long,
    val lastSeenAtMs: Long? = null,
    val revoked: Boolean = false,
) {
    fun allows(capability: DeviceCapability): Boolean =
        !revoked && capability.wire in capabilities
}
