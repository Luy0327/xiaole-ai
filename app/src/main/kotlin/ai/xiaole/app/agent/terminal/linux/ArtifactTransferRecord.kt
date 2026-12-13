package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest

internal class ArtifactTransferRecord(private val target: File, private val artifact: VerifiedArtifact) {
    val part = File(target.absolutePath + ".part")
    private val metadata = File(part.path + ".meta")

    private fun fingerprint(url: String): String {
        val identity = listOf(artifact.id, artifact.version, artifact.sizeBytes, artifact.sha256, url).joinToString("\u0000")
        return MessageDigest.getInstance("SHA-256").digest(identity.encodeToByteArray()).toHexString()
    }

    fun validator(url: String): String? {
        if (part.length() !in 1 until artifact.sizeBytes || metadata.length() !in 1L..8192L) return null
        val lines = metadata.readLines()
        return lines.getOrNull(1)?.takeIf { lines.size == 2 && lines.first() == fingerprint(url) && it.isNotBlank() }
    }

    fun record(url: String, validator: String) {
        val temp = File(metadata.path + ".tmp")
        temp.writeText(fingerprint(url) + "\n" + validator)
        Files.move(temp.toPath(), metadata.toPath(), ATOMIC_MOVE)
    }

    fun discard() {
        Files.deleteIfExists(metadata.toPath())
        Files.deleteIfExists(part.toPath())
    }

    fun publish(): Boolean {
        Files.move(part.toPath(), target.toPath(), ATOMIC_MOVE)
        metadata.delete()
        return true
    }
}
