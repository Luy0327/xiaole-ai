package io.github.luy.xiaoleai.hook.system

import io.github.luy.xiaoleai.hook.hyperos.HyperOsPowerHooks
import io.github.luy.xiaoleai.hook.support.HookInstallation
import io.github.luy.xiaoleai.core.ModuleLogger

import io.github.libxposed.api.XposedModule

internal object SystemServerHooks {

    fun install(
        module: XposedModule,
        logger: ModuleLogger,
        classLoader: ClassLoader
    ): HookInstallation = HookInstallation.combine(
        group = "SystemServer",
        installations = listOf(
            AccessibilityProtectionHooks.install(module, logger, classLoader),
            ContextualSearchHooks.install(module, logger, classLoader),
            AssistantManager.install(module, logger, classLoader),
            PowerHooks.install(module, logger, classLoader),
            HyperOsPowerHooks.install(module, logger, classLoader),
            VirtualDisplaySystemHooks.install(module, logger, classLoader)
        )
    )
}
