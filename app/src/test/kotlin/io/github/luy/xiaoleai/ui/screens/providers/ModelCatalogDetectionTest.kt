package io.github.luy.xiaoleai.ui.screens.providers

import io.github.luy.xiaoleai.data.provider.BuiltinProviders
import io.github.luy.xiaoleai.data.provider.ModelVendorMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelCatalogDetectionTest {
    private val provider = requireNotNull(BuiltinProviders.providerById(BuiltinProviders.MAPLE_AI_ID))

    @Test
    fun explicitCatalogDetectionStillReadsVendorPreset() {
        assertEquals(
            ModelCatalogDetection.Detected(1_050_000, true),
            ModelCatalogDetection.detect(provider, "gpt-6.1-sol"),
        )
    }

    @Test
    fun vendorMappingRecognizesKnownModelPrefixes() {
        assertEquals("openai", ModelVendorMapping.vendorOf("gpt-6.1-sol"))
        assertNull(ModelVendorMapping.vendorOf("house-model"))
    }

    @Test
    fun unknownAndEmptyModelsRemainUndetected() {
        assertNull(ModelCatalogDetection.detect(provider, "house-model"))
        assertNull(ModelCatalogDetection.detect(provider, " "))
    }
}
