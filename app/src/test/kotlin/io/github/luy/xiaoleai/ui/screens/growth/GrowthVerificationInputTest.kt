package io.github.luy.xiaoleai.ui.screens.growth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrowthVerificationInputTest {
    @Test
    fun blankEvidenceCannotConfirmVerification() {
        assertFalse(canConfirmExperienceVerification("   "))
    }

    @Test
    fun nonBlankEvidenceCanConfirmVerification() {
        assertTrue(canConfirmExperienceVerification("reproduced after returning from background"))
    }
}
