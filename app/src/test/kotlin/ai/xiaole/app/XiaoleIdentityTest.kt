package ai.xiaole.app

import ai.xiaole.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class XiaoleIdentityTest {
    @Test
    fun applicationIdUsesXiaoleIdentity() {
        assertEquals("ai.xiaole.app", BuildConfig.APPLICATION_ID)
    }
}
