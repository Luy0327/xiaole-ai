package ai.xiaole.app.agent.rootworker

/**
 * sourceType 闭集注册表（中立模块，`RootWorkerContract` 消费）。
 *
 * 新增子系统在此登记，不触碰信任边界代码。设计依据：阶段 1–3 修正案 §2"任务键"。
 */
internal object RootTaskSourceTypes {
    data class Descriptor(
        val id: String,
        val ownerSubsystem: String,
        val cancelSemantics: String,
        val rootBacked: Boolean,
        val opClass: RootWorkerOpClass,
    )

    private val registry = linkedMapOf(
        "fixed_command" to Descriptor(
            id = "fixed_command",
            ownerSubsystem = "gateway",
            cancelSemantics = "kill-process-group",
            rootBacked = true,
            opClass = RootWorkerOpClass.WRITE,
        ),
        "terminal_session" to Descriptor(
            id = "terminal_session",
            ownerSubsystem = "terminal",
            cancelSemantics = "kill-session-group",
            rootBacked = true,
            opClass = RootWorkerOpClass.SESSION,
        ),
        "detached_task" to Descriptor(
            id = "detached_task",
            ownerSubsystem = "terminal",
            cancelSemantics = "kill-process-group",
            rootBacked = true,
            opClass = RootWorkerOpClass.WRITE,
        ),
        "linux_install" to Descriptor(
            id = "linux_install",
            ownerSubsystem = "linux",
            cancelSemantics = "kill-process-group",
            rootBacked = true,
            opClass = RootWorkerOpClass.WRITE,
        ),
        "virtual_display" to Descriptor(
            id = "virtual_display",
            ownerSubsystem = "virtualdisplay",
            cancelSemantics = "kill-process-group",
            rootBacked = true,
            opClass = RootWorkerOpClass.WRITE,
        ),
        "phone_tool" to Descriptor(
            id = "phone_tool",
            ownerSubsystem = "phone",
            cancelSemantics = "kill-process-group",
            rootBacked = true,
            opClass = RootWorkerOpClass.WRITE,
        ),
        "health_probe" to Descriptor(
            id = "health_probe",
            ownerSubsystem = "rootworker",
            cancelSemantics = "none",
            rootBacked = true,
            opClass = RootWorkerOpClass.IDEMPOTENT_READ,
        ),
    )

    fun isRegistered(sourceType: String): Boolean = sourceType in registry

    fun descriptor(sourceType: String): Descriptor? = registry[sourceType]

    fun all(): Collection<Descriptor> = registry.values
}
