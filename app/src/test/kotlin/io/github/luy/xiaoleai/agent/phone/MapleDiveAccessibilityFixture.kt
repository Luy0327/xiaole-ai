package io.github.luy.xiaoleai.agent.phone

import io.github.luy.xiaoleai.agent.accessibility.AgentAccessibilityService
import org.robolectric.Robolectric
import org.robolectric.util.ReflectionHelpers

internal fun connectMapleDiveAccessibility() =
    Robolectric.buildService(AgentAccessibilityService::class.java).create().also {
        ReflectionHelpers.callInstanceMethod<Unit>(it.get(), "onServiceConnected")
    }
