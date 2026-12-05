package ai.xiaole.app.agent.runtime

/** 用户任务的运行引用；通知停止只消费这里登记的任务，不接管 Root daemon。 */
internal class ExecutionLeaseRegistry {
    private data class Lease(
        val owner: Long?,
        val allowBoundFallback: Boolean,
        val label: String,
        val onStop: () -> Unit,
        val stopRequested: Boolean = false,
    )

    data class Snapshot(
        val id: String,
        val label: String,
        val isStopping: Boolean,
    )

    private val leases = linkedMapOf<String, Lease>()
    private var activeOwner: Long? = null

    @Synchronized fun acquire(
        id: String,
        allowBoundFallback: Boolean = false,
        label: String = "",
        onStop: () -> Unit,
    ): Boolean {
        require(id.isNotBlank())
        if (id in leases) return false
        leases[id] = Lease(activeOwner, allowBoundFallback, label.trim(), onStop)
        return true
    }

    @Synchronized fun release(id: String) { leases.remove(id) }
    @Synchronized fun count(): Int = leases.size
    @Synchronized fun isStopping(id: String): Boolean = leases[id]?.stopRequested == true

    @Synchronized fun snapshot(): List<Snapshot> = leases.map { (id, lease) ->
        Snapshot(id = id, label = lease.label, isStopping = lease.stopRequested)
    }

    /** 只请求执行端停止，不移除租约；通知必须保持“停止中”直到执行端 release。 */
    @Synchronized fun requestStop(id: String): List<() -> Unit> {
        val lease = leases[id] ?: return emptyList()
        if (lease.stopRequested) return emptyList()
        leases[id] = lease.copy(stopRequested = true)
        return listOf(lease.onStop)
    }

    @Synchronized fun requestStopAll(): List<() -> Unit> {
        val pending = leases.filterValues { !it.stopRequested }
        pending.keys.forEach { id ->
            leases[id] = leases.getValue(id).copy(stopRequested = true)
        }
        return pending.values.map { it.onStop }
    }

    @Synchronized fun attachOwner(owner: Long) {
        activeOwner = owner
        leases.replaceAll { _, lease -> if (lease.owner == null) lease.copy(owner = owner) else lease }
    }

    @Synchronized fun closeOwnerIfIdle(owner: Long): Boolean {
        if (leases.isNotEmpty()) return false
        if (activeOwner == owner) activeOwner = null
        return true
    }

    /** 旧服务销毁时，不能取消在其 stopSelf 之后为下一次启动登记的任务。 */
    @Synchronized fun drainOwner(owner: Long): List<() -> Unit> {
        if (activeOwner == owner) activeOwner = null
        val owned = leases.filterValues { it.owner == owner }
        owned.keys.forEach(leases::remove)
        return owned.values.filterNot { it.stopRequested }.map { it.onStop }
    }

    @Synchronized fun drain(startFailed: Boolean = false): List<() -> Unit> = leases.values
        .filterNot { startFailed && it.allowBoundFallback }
        .filterNot { it.stopRequested }
        .map { it.onStop }
        .also { leases.clear() }
}
