package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.commons.compress.archivers.zip.ZipFile

/** Destination is a fresh private staging directory. Links are emitted last, never followed during extraction. */
internal object AndroidToolchainArchive {
    suspend fun extract(archive: File, destination: File, maxBytes: Long, maxEntries: Int = 100000,
                        allowLinks: Boolean = false, map: (String) -> String? = { it }) {
        require(destination.mkdirs() || destination.isDirectory && destination.list()?.isEmpty() == true)
        val root = destination.canonicalFile.toPath()
        val seen = hashSetOf<Path>()
        val links = mutableMapOf<Path, Path>()
        var remaining = maxBytes
        var items = 0
        val buffer = ByteArray(65536)
        ZipFile.builder().setFile(archive).get().use { zip ->
            val entries = zip.entries
            while (entries.hasMoreElements()) {
                coroutineContext.ensureActive()
                require(++items <= maxEntries) { "ZIP_ENTRY_LIMIT" }
                val entry = entries.nextElement()
                val name = map(entry.name)?.trimEnd('/') ?: continue
                require(name.length in 1..4096 && '\\' !in name && name.split('/').none { it == ".." || it == "." || it.isBlank() }) { "ZIP_PATH" }
                val target = root.resolve(name).normalize()
                require(target.startsWith(root) && seen.add(target)) { "ZIP_DUPLICATE" }
                require(entry.size in 0..remaining && zip.canReadEntryData(entry)) { "ZIP_SIZE" }
                if (entry.isDirectory) {
                    Files.createDirectories(target)
                    continue
                }
                Files.createDirectories(target.parent)
                if (entry.isUnixSymlink) {
                    require(allowLinks && entry.size <= 4096) { "ZIP_LINK" }
                    val link = zip.getInputStream(entry).use { input ->
                        val bytes = ByteArray(entry.size.toInt())
                        java.io.DataInputStream(input).readFully(bytes)
                        require(input.read() == -1)
                        File(bytes.decodeToString()).toPath()
                    }
                    require(!link.isAbsolute && target.parent.resolve(link).normalize().startsWith(root)) { "ZIP_LINK_ESCAPE" }
                    links[target] = link
                    remaining -= entry.size
                    continue
                }
                val crc = CRC32()
                var count = 0L
                zip.getInputStream(entry).use { input ->
                    Files.newOutputStream(target, java.nio.file.StandardOpenOption.CREATE_NEW).buffered().use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            count += n
                            require(count <= entry.size) { "ZIP_SIZE" }
                            crc.update(buffer, 0, n)
                            output.write(buffer, 0, n)
                        }
                    }
                }
                require(count == entry.size && crc.value == entry.crc) { "ZIP_CRC" }
                remaining -= count
                if ((entry.unixMode and 73) != 0 || target.fileName.toString() == "gradlew") check(target.toFile().setExecutable(true, false))
            }
        }
        require(seen.isNotEmpty()) { "ZIP_EMPTY" }
        links.forEach { (target, link) ->
            require(!links.containsKey(target.parent.resolve(link).normalize()) || target.parent.resolve(link).normalize() != target)
            Files.createSymbolicLink(target, link)
        }
        links.keys.forEach { require(it.toRealPath().startsWith(root)) { "ZIP_LINK_ESCAPE" } }
    }
}
