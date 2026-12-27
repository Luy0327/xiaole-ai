package io.github.luy.xiaoleai.ui.screens.settings

import io.github.luy.xiaoleai.data.model.DeviceRole
import io.github.luy.xiaoleai.data.model.PairedDevice
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceMigrationTest {
    private val phone = PairedDevice("phone", "Phone", DeviceRole.LINK, emptySet(), 5)

    @Test fun oldOrRevokedPairCannotVerifyNewPhone() {
        assertEquals(MigrationStep.PAIR, migrationStep(MigrationStep.IMPORT, null, listOf(phone)))
        assertEquals(MigrationStep.PAIR, migrationStep(MigrationStep.VERIFY, "new", listOf(phone)))
        assertEquals(MigrationStep.PAIR, migrationStep(MigrationStep.VERIFY, "phone", listOf(phone.copy(revoked = true))))
        assertEquals(MigrationStep.VERIFY, migrationStep(MigrationStep.VERIFY, "phone", listOf(phone)))
        assertEquals(MigrationStep.INSTALL, migrationStep(MigrationStep.INSTALL, null, emptyList()))
        assertEquals(MigrationStep.PAIR.ordinal, migrationStepIndex(4, "new", listOf(phone)))
        assertEquals(MigrationStep.VERIFY.ordinal, migrationStepIndex(4, "phone", listOf(phone)))
    }
}
