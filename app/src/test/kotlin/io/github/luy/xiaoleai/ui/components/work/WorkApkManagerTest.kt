package io.github.luy.xiaoleai.ui.components.work

import io.github.luy.xiaoleai.data.model.WorkAsset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkApkManagerTest {
    @Test
    fun recognizesApkAssetsByExtensionOrMimeType() {
        assertTrue(WorkApkManager.isApkAsset(WorkAsset(path = "/exports/app-release.apk")))
        assertTrue(
            WorkApkManager.isApkAsset(
                WorkAsset(path = "content://downloads/42", mimeType = "application/vnd.android.package-archive"),
            ),
        )
        assertFalse(WorkApkManager.isApkAsset(WorkAsset(path = "/exports/project.zip")))
    }
}
