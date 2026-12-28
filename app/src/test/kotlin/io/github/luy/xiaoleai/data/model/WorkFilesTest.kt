package io.github.luy.xiaoleai.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkFilesTest {
    @Test
    fun encodesAndDecodesFiles() {
        val files = listOf(
            WorkFile("index.html", "<h1>hello</h1>"),
            WorkFile("app.js", "console.log('hi')"),
        )

        assertEquals(files, WorkFiles.decode(WorkFiles.encode(files)))
    }

    @Test
    fun rejectsMissingEntryFileAndUnsafePaths() {
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(listOf(WorkFile("app.js", "console.log('hi')")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(listOf(WorkFile("../index.html", "<h1>hello</h1>")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(listOf(WorkFile("/index.html", "<h1>hello</h1>")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalize(
                listOf(
                    WorkFile("index.html", "<h1>hello</h1>"),
                    WorkFile("index.html", "<h1>again</h1>"),
                ),
            )
        }
    }

    @Test
    fun normalizesTitleWhitespaceAndKeepsCase() {
        assertEquals("Jump Game", WorkFiles.normalizeTitle("  Jump   Game\n"))
    }

    @Test
    fun encodesAndDecodesTextWorkPayload() {
        val payload = WorkPayload(
            kind = WorkKind.NOVEL.wire,
            text = "第一章\n风从海上来",
            files = listOf(WorkFile("notes.md", "设定")),
        )
        val decoded = WorkFiles.decodePayload(WorkFiles.encodePayload(payload))
        assertEquals(WorkKind.NOVEL, decoded.workKind)
        assertEquals(payload.text, decoded.text)
        assertEquals(payload.files, decoded.files)
    }

    @Test
    fun allowsSupportingAssetsWithoutTreatingThemAsTopLevelFiles() {
        val payload = WorkFiles.normalizePayload(
            WorkPayload(
                kind = WorkKind.IMAGE.wire,
                assets = listOf(WorkAsset(id = "img_123", caption = "封面")),
            ),
        )
        assertEquals(WorkKind.IMAGE, payload.workKind)
        assertEquals("img_123", payload.assets.single().id)
    }

    @Test
    fun nativeAndroidAppRequiresAnApkAssetButSourceProjectDoesNot() {
        assertThrows(IllegalArgumentException::class.java) {
            WorkFiles.normalizePayload(
                WorkPayload(kind = WorkKind.ANDROID_APP.wire, assets = listOf(WorkAsset(path = "icon.png"))),
            )
        }
        val apk = WorkFiles.normalizePayload(
            WorkPayload(kind = WorkKind.ANDROID_APP.wire, assets = listOf(WorkAsset(path = "app-release.apk"))),
        )
        assertEquals(WorkKind.ANDROID_APP, apk.workKind)

        val source = WorkFiles.normalizePayload(
            WorkPayload(kind = WorkKind.SOURCE_PROJECT.wire, files = listOf(WorkFile("MainActivity.kt", "class MainActivity"))),
        )
        assertEquals(WorkKind.SOURCE_PROJECT, source.workKind)
    }
}
