package ai.xiaole.app.agent.terminal

import org.json.JSONObject

internal data class VerifiedBuildArtifact(
    val path: String,
    val sha256: String,
    val size: Long,
    val targetAbis: List<String>,
    val signatureVerified: Boolean,
    val alignmentVerified: Boolean,
)

internal data class BuildArtifactReport(val jobId: String, val outcome: String, val artifacts: List<VerifiedBuildArtifact>) {
    companion object {
        const val FILE_NAME = "xiaole-build.json"
        const val MAX_BYTES = 1024 * 1024

        fun parse(text: String): BuildArtifactReport {
            require(text.length <= MAX_BYTES)
            val document = JSONObject(text)
            val jobId = document.getString("jobId")
            require(jobId.matches(Regex("[0-9a-f]{32}")))
            val outcome = document.getString("outcome")
            if (outcome != "succeeded" || document.opt("exitCode") != 0) {
                return BuildArtifactReport(jobId, if (outcome == "running") outcome else "failed", emptyList())
            }
            val entries = document.getJSONArray("artifacts")
            require(entries.length() <= 256)
            val artifacts = List(entries.length()) { index ->
                val item = entries.getJSONObject(index)
                val absolute = item.getString("path")
                require(absolute.startsWith("/workspace/") && item.getString("kind") == "apk")
                val path = absolute.removePrefix("/workspace/")
                require(path.endsWith(".apk") && !path.startsWith("mounts/") && path.none { it.isISOControl() })
                require(path.split('/').none { it.isBlank() || it == "." || it == ".." })
                val sha = item.getString("sha256")
                val rawSize = item.opt("size")
                require(rawSize is Int || rawSize is Long) { "INVALID_ARTIFACT_SIZE" }
                val size = (rawSize as Number).toLong()
                require(sha.matches(Regex("[a-f0-9]{64}")) && size > 0 && item.opt("manifest") == true)
                val abis = item.getJSONArray("targetAbis")
                VerifiedBuildArtifact(path, sha, size, List(abis.length()) { abis.getString(it) },
                    item.opt("signatureVerified") == true, item.opt("alignmentVerified") == true)
            }
            require(artifacts.distinctBy { it.path }.size == artifacts.size)
            return BuildArtifactReport(jobId, outcome, artifacts)
        }
    }
}
