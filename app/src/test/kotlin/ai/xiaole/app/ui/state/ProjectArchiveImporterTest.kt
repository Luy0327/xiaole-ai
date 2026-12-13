package ai.xiaole.app.ui.state

import ai.xiaole.app.agent.terminal.TerminalPrivateStorage
import android.app.Application
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.model.FrameworkMethod
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.internal.bytecode.InstrumentationConfiguration

// android-all bundles an older ZipFile. Resolve Commons Compress from the app's test runtime.
class ProjectArchiveRunner(type: Class<*>) : RobolectricTestRunner(type) {
    override fun createClassLoaderConfig(method: FrameworkMethod): InstrumentationConfiguration =
        InstrumentationConfiguration.Builder(super.createClassLoaderConfig(method))
            .doNotAcquirePackage("org.apache.commons.compress.")
            .build()
}

@RunWith(ProjectArchiveRunner::class)
@Config(application = Application::class)
class ProjectArchiveImporterTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val uri = Uri.parse("content://fixture/document/archive")
    private val root get() = TerminalPrivateStorage.workspace(context.filesDir)

    private fun archive(name: String): ByteArray = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write("original".toByteArray())
        }
    }.toByteArray()

    private suspend fun importArchive(name: String): String {
        shadowOf(context.contentResolver).registerInputStream(uri, archive(name).inputStream())
        return ProjectArchiveImporter.importZip(context, uri)
    }

    @Test fun failedImportCanRetryAndDuplicateCannotOverwriteAnEditedProject() = runBlocking {
        assertEquals("ZIP_PATH", runCatching { importArchive("../escape") }.exceptionOrNull()?.message)
        assertTrue(root.list().isNullOrEmpty())
        val path = importArchive("子工程/gradlew")
        val wrapper = File(root, "$path/子工程/gradlew")
        assertTrue(wrapper.canExecute())
        wrapper.writeText("edited")
        assertEquals("PROJECT_EXISTS", runCatching { importArchive("子工程/gradlew") }.exceptionOrNull()?.message)
        assertEquals("edited", wrapper.readText())
    }

    @Test fun cancellingDuringCopyDiscardsOnlyStagingAndPermitsRetry() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val stream = object : ByteArrayInputStream(archive("gradlew")) {
            override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                started.complete(Unit)
                runBlocking { withTimeout(5000) { resume.await() } }
                return super.read(buffer, off, len)
            }
        }
        val other = File(context.cacheDir, "project-other").apply { mkdirs() }
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        val job = launch(Dispatchers.Default) { ProjectArchiveImporter.importZip(context, uri) }
        try {
            withTimeout(5000) { started.await() }
            job.cancel()
        } finally {
            resume.complete(Unit)
            job.cancelAndJoin()
        }
        assertTrue(root.list().isNullOrEmpty())
        assertEquals(listOf(other), context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("project-") })
        assertTrue(File(root, "${importArchive("gradlew")}/gradlew").canExecute())
    }
}
