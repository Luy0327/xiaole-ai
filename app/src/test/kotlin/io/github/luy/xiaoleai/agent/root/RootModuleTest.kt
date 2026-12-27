package io.github.luy.xiaoleai.agent.root

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootModuleTest {
    @Test
    fun parsesModulePropAndRejectsInvalidIds() {
        val info = RootModule.parseProp(
            """
            id=sample_module
            name=Sample Module
            version=1.2.0
            versionCode=12
            author=XiaoLe
            description=Adds a feature
            """.trimIndent(),
        )

        assertEquals("sample_module", info?.id)
        assertEquals("Sample Module", info?.name)
        assertEquals(12L, info?.versionCode)

        assertNull(RootModule.parseProp("id=Bad Id\nname=Bad"))
        assertNull(RootModule.parseProp("name=Missing id"))
    }

    @Test
    fun readsModulePropFromZipRoot() {
        val file = File.createTempFile("root-module", ".zip")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("module.prop"))
                zip.write("id=sample_module\nname=Sample\nversion=1.0.0\n".toByteArray())
                zip.closeEntry()
            }

            val info = RootModule.readPackage(file)

            assertEquals("sample_module", info?.id)
        } finally {
            file.delete()
        }
    }

    @Test
    fun probeReportsManagerAndModuleState() {
        val probe = RootModule.parseProbe(
            """
            bin.magisk=/sbin/magisk
            ver.magisk=26.4
            module.sample_module.dir=1
            module.other_module.dir=1
            module.other_module.disable=1
            """.trimIndent(),
            listOf("sample_module", "other_module", "missing_module"),
        )

        assertEquals(RootManagerKind.MAGISK, probe.manager?.kind)
        assertEquals(RootModule.ModuleState.ENABLED, probe.modules["sample_module"])
        assertEquals(RootModule.ModuleState.DISABLED, probe.modules["other_module"])
        assertEquals(RootModule.ModuleState.NONE, probe.modules["missing_module"])
    }

    @Test
    fun safeModeScriptDisablesOnlyValidModules() {
        val script = RootModule.disableAllScript(listOf("sample_module", "bad id", "other_module"))

        assertTrue(script.contains("/data/adb/modules/sample_module"))
        assertTrue(script.contains("/data/adb/modules/other_module"))
        assertTrue(script.contains("touch"))
        assertTrue(!script.contains("bad id"))
        assertTrue(script.contains("echo \"sample_module\""))
    }

    @Test
    fun removeAndEnableScriptsTargetTheModuleDirectory() {
        val remove = RootModule.removeScript("sample_module")
        val disable = RootModule.setEnabledScript("sample_module", enabled = false)

        assertTrue(remove.contains("/data/adb/modules/sample_module"))
        assertTrue(remove.contains("/data/adb/modules_update/sample_module"))
        assertTrue(remove.contains("remove"))
        assertTrue(disable.contains("touch"))
        assertTrue(disable.contains("disable"))
        assertTrue(disable.contains("/data/adb/modules_update/sample_module"))
    }
}
