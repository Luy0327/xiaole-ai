package io.github.luy.xiaoleai.data.repository

import io.github.luy.xiaoleai.data.model.AnthropicProviderSetting
import io.github.luy.xiaoleai.data.model.Model
import io.github.luy.xiaoleai.data.model.OpenAiCompatibleProviderSetting
import io.github.luy.xiaoleai.data.provider.BuiltinProviders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderConfigTransferTest {
    private val local = OpenAiCompatibleProviderSetting(
        id = "local-1",
        name = "My Service",
        baseUrl = "https://api.example.com/v1/",
        apiKey = "sk-local",
        models = listOf(Model(id = "m1", modelId = "gpt-a", displayName = "A")),
    )

    @Test
    fun exportIncludesAllProvidersAndDropsKeysUnlessIncluded() {
        val maple = OpenAiCompatibleProviderSetting(id = BuiltinProviders.MAPLE_AI_ID, name = "x", baseUrl = "https://x", apiKey = "sk-maple")
        val withoutKeys = ProviderConfigTransfer.export(listOf(local, maple), { listOf("sk-backup") }, includeKeys = false)
        assertFalse(withoutKeys.contains("sk-local"))
        assertFalse(withoutKeys.contains("sk-backup"))
        val parsed = ProviderConfigTransfer.parse(withoutKeys).getOrThrow()
        assertEquals(2, parsed.providers.size)
        assertTrue(parsed.providers.all { it.provider.apiKey.isEmpty() })

        val withKeys = ProviderConfigTransfer.export(listOf(local, maple), { listOf("sk-backup") }, includeKeys = true)
        val parsedWithKeys = ProviderConfigTransfer.parse(withKeys).getOrThrow()
        assertEquals(setOf("sk-local", "sk-maple"), parsedWithKeys.providers.map { it.provider.apiKey }.toSet())
        assertTrue(parsedWithKeys.providers.all { it.backupKeys == listOf("sk-backup") })
    }

    @Test
    fun parseRejectsOtherFormats() {
        assertTrue(ProviderConfigTransfer.parse("""{"format":"other","providers":[]}""").isFailure)
        assertTrue(ProviderConfigTransfer.parse("not json").isFailure)
    }

    @Test
    fun planDetectsAddMergeAndDuplicates() {
        val sameNoChange = local.copy(id = "remote-1", baseUrl = "https://API.example.com/v1", apiKey = "")
        val sameWithNewModel = local.copy(
            id = "remote-2",
            models = local.models + Model(id = "m9", modelId = "gpt-b", displayName = "B"),
        )
        val different = AnthropicProviderSetting(id = "remote-3", name = "Other", baseUrl = "https://other.example.com")
        val file = ProviderTransferFile(
            providers = listOf(
                ProviderTransferEntry(sameNoChange),
                ProviderTransferEntry(different),
            ),
        )
        val plan = ProviderConfigTransfer.plan(listOf(local), file)
        assertEquals(ProviderImportAction.SkipDuplicate("local-1"), plan[0].action)
        assertEquals(ProviderImportAction.Add, plan[1].action)

        val mergePlan = ProviderConfigTransfer.plan(listOf(local), ProviderTransferFile(providers = listOf(ProviderTransferEntry(sameWithNewModel))))
        assertEquals(ProviderImportAction.Merge("local-1", newModels = 1, fillsApiKey = false, newBackupKeys = 0), mergePlan.single().action)

        val keyless = local.copy(apiKey = "")
        val keyPlan = ProviderConfigTransfer.plan(
            listOf(keyless),
            ProviderTransferFile(providers = listOf(ProviderTransferEntry(local.copy(id = "r"), backupKeys = listOf("sk-2")))),
        )
        assertEquals(ProviderImportAction.Merge("local-1", newModels = 0, fillsApiKey = true, newBackupKeys = 1), keyPlan.single().action)
    }

    @Test
    fun builtInEntriesCanBeImported() {
        val maple = OpenAiCompatibleProviderSetting(id = BuiltinProviders.MAPLE_AI_ID, name = "x", baseUrl = "https://x")
        val plan = ProviderConfigTransfer.plan(emptyList(), ProviderTransferFile(providers = listOf(ProviderTransferEntry(maple))))
        assertEquals(ProviderImportAction.Add, plan.single().action)
    }

    @Test
    fun matchingNameAndAddressFillOnlyAMissingBuiltInApiKey() {
        val managed = local.copy(id = BuiltinProviders.MAPLE_AI_ID, isBuiltIn = true, apiKey = "")
        val imported = local.copy(id = "imported")
        val file = ProviderTransferFile(includesKeys = true, providers = listOf(ProviderTransferEntry(imported)))
        val plan = ProviderConfigTransfer.plan(listOf(managed), file)

        assertEquals(ProviderImportAction.Merge(managed.id, 0, true, 0), plan.single().action)
        val existing = managed.copy(apiKey = "already-configured")
        val duplicate = ProviderConfigTransfer.plan(listOf(existing), file)
        assertEquals(ProviderImportAction.SkipDuplicate(managed.id), duplicate.single().action)
    }

    @Test
    fun identityKeepsPathCaseWhileIgnoringSchemeAndHostCase() {
        assertTrue(ProviderConfigTransfer.sameIdentity(local, local.copy(baseUrl = "HTTPS://API.EXAMPLE.COM/v1")))
        assertFalse(ProviderConfigTransfer.sameIdentity(local, local.copy(baseUrl = "https://api.example.com/V1")))
    }
}
