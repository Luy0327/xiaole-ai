package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution

internal enum class AndroidToolchainComponent { BUILD, NATIVE }

internal object AndroidToolchainManifest {
    const val sdkApi = 36
    const val buildToolsVersion = "37.0.0"
    const val ndkVersion = "31.0.16996043-beta1"
    const val bundleId = "api$sdkApi-bt$buildToolsVersion-ndk$ndkVersion-1"
    private const val repository = "https://dl.google.com/android/repository/"

    private val build = listOf(
        VerifiedArtifact(
            "cmdline-tools", "24.0", "commandlinetools-linux-17093898_latest.zip",
            "${repository}commandlinetools-linux-17093898_latest.zip",
            "c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3", 172_115_615L,
        ),
        VerifiedArtifact(
            "platform", "36_r02", "platform-36_r02.zip", "${repository}platform-36_r02.zip",
            "37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e", 65_878_410L,
        ),
        VerifiedArtifact(
            "build-tools", buildToolsVersion, "build-tools_r37_linux.zip", "${repository}build-tools_r37_linux.zip",
            "01af179347cbcd9c208b7f8171f7b21f6dd1d2f85bcd15e88caa51d5d7b86060", 66_135_704L,
        ),
        VerifiedArtifact(
            "build-tools-arm64", "37.0.0", "android-sdk-tools-static-aarch64.zip",
            "https://github.com/lzhiyong/android-sdk-tools/releases/download/37.0.0/android-sdk-tools-static-aarch64.zip",
            "f6a4783f86e4edb164df6e5444681f817039f5a75f626299e55904e82795e234", 17_503_522L,
        ),
    )
    private val ndk = VerifiedArtifact(
        "ndk", ndkVersion, "android-ndk-r31-beta1-linux-arm64.zip", "${repository}android-ndk-r31-beta1-linux-arm64.zip",
        "5f11af4de8ab987d2f63ae485c3bc1fc0f90dffcc41716fe0ef70a6f581847f9", 687_475_634L,
    )

    fun artifacts(component: AndroidToolchainComponent): List<VerifiedArtifact> = when (component) {
        AndroidToolchainComponent.BUILD -> build
        AndroidToolchainComponent.NATIVE -> build + ndk
    }

    fun supports(component: AndroidToolchainComponent, distribution: LinuxDistribution, abi: String, pageSize: Long): Boolean =
        distribution == LinuxDistribution.DEBIAN && abi == "arm64-v8a" && when (component) {
            AndroidToolchainComponent.BUILD -> pageSize == 4096L || pageSize == 16384L
            AndroidToolchainComponent.NATIVE -> pageSize == 4096L // r31 beta 1 host allocator, android/ndk#2272
        }
}
