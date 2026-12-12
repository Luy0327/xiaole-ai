package ai.xiaole.app.data.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DshPluginMarketParserTest {
    @Test
    fun parsesHubCompactCatalogShape() {
        val plugin = DshPluginMarketParser.parseCatalog(
            "[{\"s\":\"dshgo\",\"o\":\"xiazhi88\",\"n\":\"DSH Go\",\"vr\":\"v2.0.5\",\"c\":\"interface\",\"t\":[\"dsh\"],\"f\":[\"LAN\"],\"d\":\"Mobile access\",\"r\":{\"repo\":\"xiazhi88/dshgo\",\"npmPackage\":\"@xiazhi88/dshgo\"},\"v\":\"verified\",\"sg\":74,\"fk\":7}]",
        ).single()

        assertEquals("dshgo", plugin.slug)
        assertEquals("@xiazhi88/dshgo", plugin.npmPackage)
        assertTrue(plugin.webInstallable)
        assertEquals(74, plugin.stars)
        assertEquals(listOf("dsh"), plugin.tags)
    }

    @Test
    fun manualPluginIsNotOneClickInstallable() {
        val plugin = DshPluginMarketParser.parseCatalog(
            "[{\"s\":\"manual\",\"o\":\"owner\",\"n\":\"Manual\",\"mi\":true,\"r\":{\"repo\":\"owner/manual\",\"npmPackage\":\"manual\"}}]",
        ).single()

        assertFalse(plugin.webInstallable)
    }

    @Test
    fun filtersSearchAndCategory() {
        val snapshot = DshPluginMarketSnapshot(
            plugins = DshPluginMarketParser.parseCatalog(
                "[{\"s\":\"a\",\"o\":\"o\",\"n\":\"Alpha\",\"c\":\"tools\",\"d\":\"OCR tool\"},{\"s\":\"b\",\"o\":\"o\",\"n\":\"Beta\",\"c\":\"memory\",\"d\":\"Memory\"}]",
            ),
            stats = DshPluginMarketStats(2, 2),
            language = DshPluginMarketLanguage.ZH,
            fetchedAt = 1L,
            source = DshPluginMarketSource.CACHE,
        )

        assertEquals(listOf("Alpha"), snapshot.filter("ocr").map { it.displayName })
        assertEquals(listOf("Beta"), snapshot.filter(category = "memory").map { it.displayName })
    }
}
