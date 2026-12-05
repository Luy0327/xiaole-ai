package ai.xiaole.app.agent.device

/** Root implementation reported by an installed manager package; su presence alone remains UNKNOWN. */
internal enum class RootBackend {
    UNKNOWN,
    MAGISK,
    KERNELSU,
    APATCH,
    BAKASU,
}

internal fun rootBackendFromPackages(
    installedPackages: Set<String>,
): RootBackend = when {
    "com.resukisu.resukisu" in installedPackages -> RootBackend.BAKASU
    "me.weishu.kernelsu" in installedPackages -> RootBackend.KERNELSU
    "me.bmax.apatch" in installedPackages -> RootBackend.APATCH
    "com.topjohnwu.magisk" in installedPackages -> RootBackend.MAGISK
    else -> RootBackend.UNKNOWN
}
