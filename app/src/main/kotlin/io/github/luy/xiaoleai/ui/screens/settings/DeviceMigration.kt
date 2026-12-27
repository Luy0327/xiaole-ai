package io.github.luy.xiaoleai.ui.screens.settings

import io.github.luy.xiaoleai.data.model.PairedDevice

internal enum class MigrationStep { EXPORT, INSTALL, PAIR, IMPORT, VERIFY }

internal fun migrationStep(
    requested: MigrationStep,
    deviceId: String?,
    devices: List<PairedDevice>,
): MigrationStep = when {
    requested <= MigrationStep.PAIR -> requested
    devices.any { it.id == deviceId && it.role == io.github.luy.xiaoleai.data.model.DeviceRole.LINK && !it.revoked } -> requested
    else -> MigrationStep.PAIR
}

internal fun migrationStepIndex(
    requested: Int,
    deviceId: String?,
    devices: List<PairedDevice>,
): Int {
    val safe = requested.coerceIn(MigrationStep.EXPORT.ordinal, MigrationStep.VERIFY.ordinal)
    return migrationStep(MigrationStep.entries[safe], deviceId, devices).ordinal
}
