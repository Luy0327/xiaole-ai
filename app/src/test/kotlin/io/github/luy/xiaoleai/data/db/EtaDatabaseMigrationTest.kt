package io.github.luy.xiaoleai.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import io.github.luy.xiaoleai.config.Prefs
import io.github.luy.xiaoleai.core.MapleBrand
import io.github.luy.xiaoleai.data.model.CustomProviderSetting
import io.github.luy.xiaoleai.data.model.Model
import io.github.luy.xiaoleai.data.model.ModelSource
import io.github.luy.xiaoleai.data.model.OpenAiCompatibleProviderSetting
import io.github.luy.xiaoleai.data.model.ProviderAuthModes
import io.github.luy.xiaoleai.data.model.ProviderSetting
import io.github.luy.xiaoleai.data.repository.RuntimeConfigRepository
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EtaDatabaseMigrationTest {
    private fun upgradeFrom(context: Context, databaseName: String, version: Int): EtaDatabase {
        require(version in 32..38)
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(databaseName).absolutePath, null, SQLiteDatabase.OPEN_READWRITE,
        ).use { database ->
            database.execSQL("ALTER TABLE conversations DROP COLUMN armor_json")
            if (version < 38) database.execSQL("ALTER TABLE conversations DROP COLUMN privacy_mode")
            if (version < 37) {
                database.execSQL("DROP TABLE work_data")
                database.execSQL("DROP TABLE work_versions")
                database.execSQL("DROP TABLE works")
            }
            if (version < 36) database.execSQL("ALTER TABLE conversation_messages DROP COLUMN sent_at_millis")
            if (version < 34) {
                database.execSQL("ALTER TABLE runtime_results DROP COLUMN error_code")
                database.execSQL("ALTER TABLE runtime_archive_runs DROP COLUMN error_code")
            }
            if (version < 33) {
                database.execSQL("DROP TABLE skill_group_memberships")
                database.execSQL("DROP TABLE skill_groups")
            }
            database.version = version
        }
        return EtaDatabase.builder(context, databaseName).build()
    }

    @Test
    fun migration38To39LeavesOldChatsOffAndPreservesPrivacyAndHistory() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val name = "armor-migration-${UUID.randomUUID()}.db"
        val chat = ConversationEntity("old", "Existing", true, createdAt = 1L, updatedAt = 2L, privacyMode = true)
        val message = ConversationMessageEntity("user", chat.id, 0, "user", "Stored message")
        try {
            val original = EtaDatabase.builder(context, name).build()
            try {
                original.conversationDao().insertConversations(listOf(chat))
                original.conversationDao().insertMessages(listOf(message))
            } finally { original.close() }
            val upgraded = upgradeFrom(context, name, 38)
            try {
                val dao = upgraded.conversationDao()
                assertEquals(chat, dao.conversationEntities().single())
                assertEquals("", dao.conversationIndex().single().armorJson)
                assertEquals(message, dao.messagesPage(chat.id, 1, 0).single())
            } finally { upgraded.close() }
        } finally { context.deleteDatabase(name) }
    }

    @Test
    fun migration35To36PreservesMessagesAndLeavesTheirUnrecordedSendTimeUnknown() {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "message-time-migration-${UUID.randomUUID()}.db"
        val conversation = ConversationEntity("existing-chat", "Existing conversation", false, createdAt = 1L, updatedAt = 2L)
        val message = ConversationMessageEntity("existing-user", conversation.id, 0, "user", "Stored text",
            imagesJson = "[\"data:image/png;base64,fixture\"]", isEdited = true)
        try {
            val original = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName).build()
            try {
                runBlocking(Dispatchers.IO) {
                    original.conversationDao().insertConversations(listOf(conversation))
                    original.conversationDao().insertMessages(listOf(message))
                }
            } finally { original.close() }
            val upgraded = upgradeFrom(context, databaseName, 35)
            try {
                runBlocking(Dispatchers.IO) {
                    assertEquals(EtaDatabase.VERSION, upgraded.openHelper.readableDatabase.version)
                    assertEquals(conversation, upgraded.conversationDao().conversationEntities().single())
                    assertEquals(message, upgraded.conversationDao().messagesPage(conversation.id, 10, 0).single())
                }
            } finally { upgraded.close() }
        } finally { context.deleteDatabase(databaseName) }
    }

    @Test
    fun migration36To37AddsWorkTablesWithoutTouchingExistingData() {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "work-tables-migration-${UUID.randomUUID()}.db"
        val conversation = ConversationEntity("existing-chat", "Existing conversation", false, createdAt = 1L, updatedAt = 2L)
        try {
            val original = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName).build()
            try {
                runBlocking(Dispatchers.IO) {
                    original.conversationDao().insertConversations(listOf(conversation))
                }
            } finally {
                original.close()
            }
            val upgraded = upgradeFrom(context, databaseName, 36)
            try {
                runBlocking(Dispatchers.IO) {
                    assertEquals(EtaDatabase.VERSION, upgraded.openHelper.readableDatabase.version)
                    assertEquals(conversation, upgraded.conversationDao().conversationEntities().single())
                    assertTrue(upgraded.workDao().observeWorks().first().isEmpty())
                }
            } finally {
                upgraded.close()
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migration37To38DefaultsExistingConversationsToNonPrivateAndKeepsWorks() {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "privacy-migration-${UUID.randomUUID()}.db"
        val chat = ConversationEntity("chat", "Existing chat", false, createdAt = 1L, updatedAt = 2L)
        val work = WorkEntity("work", "Existing work", chat.id, null, 1L, 2L)
        try {
            runBlocking(Dispatchers.IO) {
                val original = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName).build()
                try {
                    original.conversationDao().insertConversations(listOf(chat))
                    original.workDao().insertWork(work)
                } finally {
                    original.close()
                }
                val upgraded = upgradeFrom(context, databaseName, 37)
                try {
                    assertEquals(EtaDatabase.VERSION, upgraded.openHelper.readableDatabase.version)
                    assertEquals(chat, upgraded.conversationDao().conversationEntities().single())
                    assertEquals(work, upgraded.workDao().work(work.id))
                    upgraded.conversationDao().updateConversationTitle(chat.id, chat.title, chat.updatedAt, privacyMode = true)
                } finally {
                    upgraded.close()
                }
                val reopened = EtaDatabase.builder(context, databaseName).build()
                try {
                    assertEquals(chat.copy(privacyMode = true), reopened.conversationDao().conversationEntities().single())
                } finally {
                    reopened.close()
                }
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migration34To35RestoresOnlyLegacyMapleImageOutputsAndPreservesOtherData() {
        val context = RuntimeEnvironment.getApplication()
        Prefs.initLocal(context)
        val legacyIds = listOf(
            "gpt-image-1k-th", "gpt-image-2", "gpt-image-2.5", "gpt-image-2.5-flare",
            "gpt-image-2.5-sunburst", "gpt-image-2.6", "gpt-image-2.6-flare", "gpt-image-2.6-sunburst",
        )
        val legacy = legacyIds.mapIndexed { index, id ->
            legacyImage().copy(id = "legacy-$index", modelId = id)
        }
        val disabled = legacyImage().copy(id = "disabled-image", isEnabled = false)
        val controls = listOf(
            legacyImage().copy(id = "vision", modelId = "vision-chat",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY)),
            legacyImage().copy(id = "explicit-image", outputModalities = listOf(Model.IMAGE_MODALITY)),
            legacyImage().copy(id = "explicit-video", outputModalities = listOf("video")),
            legacyImage().copy(id = "manual-image", source = ModelSource.MANUAL),
            legacyImage().copy(id = "catalog-image", source = ModelSource.CATALOG),
            legacyImage().copy(id = "unknown-image", outputModalities = emptyList()),
        )
        val provider = legacyMapleProvider((legacy + disabled + controls).mapIndexed { index, model ->
            model.copy(sortOrder = index)
        }).copy(baseUrl = " ${MapleBrand.OPENAI_BASE_URL}/ ")

        val (before, after) = migrateVersion34Provider(provider)

        val repairedIds = (legacy + disabled).mapTo(mutableSetOf()) { it.id }
        assertEquals(before.provider, after.provider)
        assertEquals(before.models.map { model ->
            if (model.id in repairedIds) model.copy(outputModalitiesJson = "[]") else model
        }, after.models)
        val domain = after.toDomain()
        domain.models.filter { it.id in repairedIds }.forEach { model ->
            assertTrue(model.outputModalities.isEmpty())
            assertTrue(RuntimeConfigRepository.buildRuntimeConfig(domain, model).isImageGeneration)
        }
        assertFalse(domain.models.single { it.id == disabled.id }.isEnabled)
        val vision = domain.models.single { it.id == "vision" }
        assertEquals(listOf(Model.TEXT_MODALITY), vision.outputModalities)
        assertFalse(RuntimeConfigRepository.buildRuntimeConfig(domain, vision).isImageGeneration)
    }

    @Test
    fun migration34To35DoesNotRepairOtherProvidersOrModifiedMapleConnections() {
        val model = legacyImage()
        val maple = legacyMapleProvider(listOf(model))
        val providers: List<ProviderSetting> = listOf(
            maple.copy(id = "other-service"),
            maple.copy(isBuiltIn = false),
            maple.copy(baseUrl = "https://third-party.example/v1"),
            maple.copy(authMode = ProviderAuthModes.OPENAI_CHATGPT),
            CustomProviderSetting(id = maple.id, name = maple.name, baseUrl = maple.baseUrl,
                apiKey = maple.apiKey, isBuiltIn = true, models = listOf(model)),
        )
        providers.forEach { provider ->
            val (before, after) = migrateVersion34Provider(provider)
            assertEquals(before, after)
        }
    }

    @Test
    fun migration32To33PreservesSkillsAndGroups() {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "skill-groups-migration-${UUID.randomUUID()}.db"
        val registry = SkillRegistryEntity("existing-skill", false, "user", "installed")
        val original = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName).build()
        try {
            runBlocking(Dispatchers.IO) { original.skillDao().upsertRegistryEntry(registry) }
        } finally {
            original.close()
        }
        val upgraded = upgradeFrom(context, databaseName, 32)
        try {
            runBlocking(Dispatchers.IO) {
                val dao = upgraded.skillDao()
                assertEquals(listOf(registry), dao.registryEntries())
                assertEquals(emptyList<SkillGroupEntity>(), dao.groups())
                dao.insertGroup(SkillGroupEntity("first", "First", 0))
                dao.insertGroup(SkillGroupEntity("second", "Second", 1))
                dao.setGroupMembership(SkillGroupMembershipEntity("existing-skill", "first"))
                dao.moveGroup("first", 1)
                dao.replaceRegistry(emptyList())
                assertEquals(listOf("second", "first"), dao.groups().map { it.id })
            }
        } finally {
            upgraded.close()
        }

        val reopened = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName).build()
        try {
            runBlocking(Dispatchers.IO) {
                assertEquals(emptyList<SkillRegistryEntity>(), reopened.skillDao().registryEntries())
                assertEquals(listOf("second", "first"), reopened.skillDao().groups().map { it.id })
                assertEquals(
                    listOf(SkillGroupMembershipEntity("existing-skill", "first")),
                    reopened.skillDao().groupMemberships(),
                )
            }
        } finally {
            reopened.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migration6ToCurrentPreservesDataAndMovesCompleteConversationContext() {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "migration-${UUID.randomUUID()}.db"
        createVersion6Database(context, databaseName)

        val migration16To17WithMcpData = Migration(16, 17) { database ->
            EtaDatabase.MIGRATION_16_17.migrate(database)
            database.execSQL(
                "INSERT INTO mcp_servers (id, name, url, enabled, protocol_mode, " +
                    "authorization_type, tools_json, enabled_tool_names_json, created_at, " +
                    "sort_order, last_refreshed_at, last_protocol_version) VALUES " +
                    "('mcp-1', 'MCP', 'http://127.0.0.1:8787/mcp', 1, 'auto', 'none', " +
                    "'[]', '[]', 1, 0, 2, '2026-07-28')"
            )
        }

        val database = EtaDatabase.builder(context, databaseName)
            .addMigrations(migration16To17WithMcpData)
            .build()
        try {
            val result = runBlocking(Dispatchers.IO) {
                database.runtimeRunDao().runtimeResults().single()
            }
            assertEquals("", result.contextSnapshotJson)
            assertEquals("chat", result.operation)
            val archive = runBlocking(Dispatchers.IO) {
                database.runtimeRunDao().archivedRuns().single().run
            }
            val conversations = runBlocking(Dispatchers.IO) {
                database.conversationDao().conversations()
            }
            val retainedCheckpoint = runBlocking(Dispatchers.IO) {
                database.conversationDao().contextCheckpoint("conv-1")
            }
            val oversizedCheckpoint = runBlocking(Dispatchers.IO) {
                database.conversationDao().contextCheckpoint("conv-oversized")
            }
            val clearedLegacyHistory = database.openHelper.readableDatabase
                .query("SELECT history_json FROM conversations WHERE id = 'conv-oversized'")
                .use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getString(0)
                }
            val provider = runBlocking(Dispatchers.IO) {
                database.providerDao().providerById("provider-1")!!.toDomain()
            }
            val migratedMessage = runBlocking(Dispatchers.IO) {
                database.conversationDao().messages().single()
            }
            val inFlightRuns = runBlocking(Dispatchers.IO) {
                database.runtimeRunDao().inFlightRuns()
            }
            val mcpServers = runBlocking(Dispatchers.IO) {
                database.mcpServerDao().servers()
            }

            assertEquals("保留的结果", result.content)
            // 33 → 34：已有结果与归档没有失败类别。
            assertEquals(null, result.errorCode)
            assertEquals(null, archive.errorCode)
            assertEquals("[]", result.transcriptJson)
            assertEquals("保留的归档", archive.content)
            assertEquals("[]", archive.transcriptJson)
            assertEquals("[]", archive.userImagePreviewsJson)
            assertEquals(
                setOf("conv-1", "conv-enabled", "conv-custom-empty", "conv-oversized"),
                conversations.mapTo(mutableSetOf()) { it.id },
            )
            assertEquals(
                "[{\"role\":\"user\",\"content\":\"保留上下文\"}]",
                retainedCheckpoint?.historyJson,
            )
            assertEquals("[\"${"x".repeat(140_000)}\"]", oversizedCheckpoint?.historyJson)
            assertEquals(oversizedCheckpoint?.historyJson, oversizedCheckpoint?.journalJson)
            assertEquals("[]", clearedLegacyHistory)
            assertEquals("[]", conversations.first { it.id == "conv-1" }.appliedRuntimeRunIdsJson)
            assertEquals("", conversations.first { it.id == "conv-1" }.roleplayJson)
            assertEquals("", conversations.first { it.id == "conv-1" }.revisionsJson)
            assertEquals(emptyList<CharacterEntity>(), runBlocking(Dispatchers.IO) { database.characterDao().characters() })
            assertEquals("off", conversations.first { it.id == "conv-1" }.reasoningEffort)
            assertEquals(null, conversations.first { it.id == "conv-1" }.modelId)
            assertEquals(false, conversations.first { it.id == "conv-1" }.isPinned)
            assertTrue(conversations.none { it.privacyMode })
            assertEquals("default", conversations.first { it.id == "conv-enabled" }.reasoningEffort)
            assertEquals(null, runBlocking(Dispatchers.IO) { database.conversationDao().state() })
            assertEquals(listOf("built-in", "manual"), provider.models.map { it.modelId })
            assertEquals(false, provider.hostedWebSearchEnabled)
            assertEquals(ProviderAuthModes.API_KEY, provider.authMode)
            assertEquals("fixture-existing-api-key", provider.apiKey)
            assertEquals(false, migratedMessage.isEdited)
            assertEquals(emptyList<RuntimeInFlightRunWithEvents>(), inFlightRuns)
            assertEquals(listOf("mcp-1"), mcpServers.map { it.id })
            assertEquals(null, mcpServers.single().toolsExpireAt)
            assertEquals(null, mcpServers.single().toolsTruncationReason)
            // 31 → 32：已有服务器保持 HTTP 传输，stdio 配置为空。
            assertEquals("http", mcpServers.single().transport)
            assertEquals(null, mcpServers.single().stdioConfigJson)
            assertEquals(
                listOf(SkillRegistryEntity("legacy-skill", false, "user", "installed")),
                runBlocking(Dispatchers.IO) { database.skillDao().registryEntries() },
            )
            assertEquals(emptyList<SkillGroupEntity>(), runBlocking(Dispatchers.IO) { database.skillDao().groups() })
            assertEquals(
                emptyList<SkillGroupMembershipEntity>(),
                runBlocking(Dispatchers.IO) { database.skillDao().groupMemberships() },
            )

            // 验证超大 MCP 工具目录通过分块表存储与恢复，且删除服务器后触发器自动清理分块。
            val hugeToolsJson = "[\"${"x".repeat(40_000)}\"]"
            runBlocking(Dispatchers.IO) {
                database.mcpServerDao().insert(
                    mcpServers.single().copy(
                        id = "mcp-oversized",
                        toolsJson = hugeToolsJson,
                        toolsTruncationReason = "tool_limit",
                    ),
                )
                val restored = database.mcpServerDao().serverById("mcp-oversized")!!
                assertEquals(hugeToolsJson, restored.toolsJson)
                assertEquals("tool_limit", restored.toolsTruncationReason)
                assertEquals(1, database.mcpServerDao().delete("mcp-oversized"))
                assertEquals(
                    0,
                    database.mcpServerDao().textChunks("mcp_servers", "mcp-oversized", "tools", 10, 0).size,
                )
            }
            assertEquals(null, provider.models.first().contextWindowOverride)
            assertEquals(null, provider.models.first().reasoningOverride)
            assertEquals(null, provider.models.first().reasoningCapabilitiesOverride)
            assertEquals(
                listOf(ModelSource.CATALOG, ModelSource.MANUAL),
                provider.models.map { it.source },
            )
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun legacyImage(): Model = Model(
        id = "legacy-image",
        modelId = "gpt-image-2.6-flare",
        displayName = "Image fixture",
        outputModalities = listOf(Model.TEXT_MODALITY),
        source = ModelSource.REMOTE,
        createdAt = 1L,
    )

    private fun legacyMapleProvider(models: List<Model>) = OpenAiCompatibleProviderSetting(
        id = MapleBrand.PROVIDER_ID,
        name = MapleBrand.SERVICE_NAME,
        baseUrl = MapleBrand.OPENAI_BASE_URL,
        apiKey = "legacy-image-fixture-key",
        isBuiltIn = true,
        models = models,
    )

    private fun migrateVersion34Provider(provider: ProviderSetting): Pair<ProviderWithModels, ProviderWithModels> {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "image-output-migration-${UUID.randomUUID()}.db"
        val conversation = ConversationEntity(id = "image-bound-chat", title = "Existing conversation",
            thinkingEnabled = false, modelId = provider.models.first().id, createdAt = 1L, updatedAt = 1L)
        try {
            val original = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName).build()
            val before = try {
                runBlocking(Dispatchers.IO) {
                    original.providerDao().replaceProvider(provider.toEntity(), provider.toModelEntities())
                    original.conversationDao().insertConversations(listOf(conversation))
                    original.providerDao().providerById(provider.id)!!
                }
            } finally {
                original.close()
            }
            val upgraded = upgradeFrom(context, databaseName, 34)
            val after = try {
                runBlocking(Dispatchers.IO) {
                    val result = upgraded.providerDao().providerById(provider.id)!!
                    assertEquals(conversation, upgraded.conversationDao().conversationEntities().single())
                    assertEquals(EtaDatabase.VERSION, upgraded.openHelper.readableDatabase.version)
                    result
                }
            } finally {
                upgraded.close()
            }
            val reopened = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName).build()
            try {
                runBlocking(Dispatchers.IO) {
                    assertEquals(after, reopened.providerDao().providerById(provider.id))
                    assertEquals(conversation, reopened.conversationDao().conversationEntities().single())
                }
            } finally {
                reopened.close()
            }
            return before to after
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    private fun createVersion6Database(
        context: Context,
        databaseName: String,
    ) {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(databaseName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        VERSION_6_SCHEMA.forEach(db::execSQL)
                        db.execSQL("INSERT INTO skill_registry VALUES ('legacy-skill', 0, 'user', 'installed')")
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-enabled', '启用推理', 1, '[]', 4, 4)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-1', '保留的对话', 0, " +
                                "'[{\"role\":\"user\",\"content\":\"保留上下文\"}]', 1, 1)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-bug-empty', '新对话', 0, '[]', 2, 2)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-custom-empty', '用户命名', 0, '[]', 3, 3)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES (?, ?, ?, ?, ?, ?)",
                            arrayOf<Any>(
                                "conv-oversized",
                                "超长上下文",
                                0,
                                "[\"${"x".repeat(140_000)}\"]",
                                5,
                                5,
                            ),
                        )
                        db.execSQL(
                            "INSERT INTO conversation_state (id, selected_conversation_id) " +
                                "VALUES ('main', 'conv-bug-empty')"
                        )
                        db.execSQL(
                            "INSERT INTO conversation_messages " +
                                "(id, conversation_id, sort_index, type, content, images_json, " +
                                "image_count, tools_json) VALUES " +
                                "('message-1', 'conv-1', 0, 'user', '旧消息', '[]', 0, '[]')"
                        )
                        db.execSQL(
                            "INSERT INTO model_providers " +
                                "(id, type, name, base_url, api_key, is_enabled, is_built_in, sort_order, " +
                                "system_prompt, custom_headers_json, custom_body_json, created_at, endpoint_mode, anthropic_version) " +
                                "VALUES ('provider-1', 'openai_compatible', 'Provider', 'https://example.com/v1', 'fixture-existing-api-key', 1, 0, 0, " +
                                "NULL, '[]', '[]', 1, 'chat_completions', '2023-06-01')"
                        )
                        db.execSQL(providerModelInsert("built-in-id", "built-in", 1, 0))
                        db.execSQL(providerModelInsert("manual-id", "manual", 0, 1))
                        db.execSQL(providerModelInsert("blank-id", "", 0, 2))
                        db.execSQL(
                            "INSERT INTO runtime_results " +
                                "(run_id, handoff_id, handoff_source, handoff_payload, " +
                                "dismiss_entry_surface, ok, content, error, reasoning_content, created_at) " +
                                "VALUES ('run-1', 'handoff-1', 'test', '{}', 0, 1, '保留的结果', NULL, '', 1)"
                        )
                        db.execSQL(
                            "INSERT INTO runtime_archive_runs " +
                                "(archive_run_id, run_id, handoff_id, handoff_source, handoff_payload, " +
                                "dismiss_entry_surface, ok, content, error, reasoning_content, created_at) " +
                                "VALUES ('archive-1', 'run-1', 'handoff-1', 'test', '{}', 0, 1, " +
                                "'保留的归档', NULL, '', 1)"
                        )
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                }
            )
            .build()
        FrameworkSQLiteOpenHelperFactory()
            .create(configuration)
            .also { helper ->
                helper.writableDatabase
                helper.close()
            }
    }

    private companion object {
        fun providerModelInsert(id: String, modelId: String, builtIn: Int, sortOrder: Int): String =
            "INSERT INTO provider_models " +
                "(id, provider_id, model_id, display_name, is_enabled, is_built_in, sort_order, owned_by, " +
                "context_window, input_modalities_json, output_modalities_json, attachment, tool_call, reasoning, " +
                "structured_output, supports_temperature, custom_headers_json, custom_body_json, created_at) " +
                "VALUES ('$id', 'provider-1', '$modelId', 'Model', 1, $builtIn, $sortOrder, NULL, NULL, " +
                "'[\"text\"]', '[\"text\"]', NULL, NULL, NULL, NULL, NULL, '[]', '[]', 1)"

        val VERSION_6_SCHEMA = listOf(
            "CREATE TABLE conversations (id TEXT NOT NULL, title TEXT NOT NULL, thinking_enabled INTEGER NOT NULL, history_json TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(id))",
            "CREATE TABLE conversation_messages (id TEXT NOT NULL, conversation_id TEXT NOT NULL, sort_index INTEGER NOT NULL, type TEXT NOT NULL, content TEXT NOT NULL, images_json TEXT NOT NULL, render_markdown INTEGER, context_tokens INTEGER, input_tokens INTEGER, output_tokens INTEGER, reasoning_tokens INTEGER, cached_tokens INTEGER, elapsed_seconds INTEGER, tool_name TEXT, tool_status TEXT, arguments_summary TEXT, result_summary TEXT, image_count INTEGER NOT NULL, tools_json TEXT NOT NULL, PRIMARY KEY(id), FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX index_conversation_messages_conversation_id ON conversation_messages(conversation_id)",
            "CREATE UNIQUE INDEX index_conversation_messages_conversation_id_sort_index ON conversation_messages(conversation_id, sort_index)",
            "CREATE TABLE conversation_state (id TEXT NOT NULL, selected_conversation_id TEXT NOT NULL, PRIMARY KEY(id))",
            "CREATE TABLE model_providers (id TEXT NOT NULL, type TEXT NOT NULL, name TEXT NOT NULL, base_url TEXT NOT NULL, api_key TEXT NOT NULL, is_enabled INTEGER NOT NULL, is_built_in INTEGER NOT NULL, sort_order INTEGER NOT NULL, system_prompt TEXT, custom_headers_json TEXT NOT NULL, custom_body_json TEXT NOT NULL, created_at INTEGER NOT NULL, endpoint_mode TEXT NOT NULL, anthropic_version TEXT NOT NULL, PRIMARY KEY(id))",
            "CREATE TABLE provider_models (id TEXT NOT NULL, provider_id TEXT NOT NULL, model_id TEXT NOT NULL, display_name TEXT NOT NULL, is_enabled INTEGER NOT NULL, is_built_in INTEGER NOT NULL, sort_order INTEGER NOT NULL, owned_by TEXT, context_window INTEGER, input_modalities_json TEXT NOT NULL, output_modalities_json TEXT NOT NULL, attachment INTEGER, tool_call INTEGER, reasoning INTEGER, structured_output INTEGER, supports_temperature INTEGER, custom_headers_json TEXT NOT NULL, custom_body_json TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(provider_id) REFERENCES model_providers(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX index_provider_models_provider_id ON provider_models(provider_id)",
            "CREATE INDEX index_provider_models_provider_id_sort_order ON provider_models(provider_id, sort_order)",
            "CREATE TABLE runtime_results (run_id TEXT NOT NULL, handoff_id TEXT NOT NULL, handoff_source TEXT NOT NULL, handoff_payload TEXT NOT NULL, dismiss_entry_surface INTEGER NOT NULL, ok INTEGER NOT NULL, content TEXT NOT NULL, error TEXT, reasoning_content TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(run_id))",
            "CREATE TABLE runtime_archive_runs (archive_run_id TEXT NOT NULL, run_id TEXT NOT NULL, handoff_id TEXT NOT NULL, handoff_source TEXT NOT NULL, handoff_payload TEXT NOT NULL, dismiss_entry_surface INTEGER NOT NULL, ok INTEGER NOT NULL, content TEXT NOT NULL, error TEXT, reasoning_content TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(archive_run_id))",
            "CREATE TABLE runtime_archive_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, archive_run_id TEXT NOT NULL, sort_index INTEGER NOT NULL, event_json TEXT NOT NULL, FOREIGN KEY(archive_run_id) REFERENCES runtime_archive_runs(archive_run_id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX index_runtime_archive_events_archive_run_id ON runtime_archive_events(archive_run_id)",
            "CREATE UNIQUE INDEX index_runtime_archive_events_archive_run_id_sort_index ON runtime_archive_events(archive_run_id, sort_index)",
            "CREATE TABLE skill_registry (skill_id TEXT NOT NULL, enabled INTEGER NOT NULL, source TEXT NOT NULL, install_state TEXT NOT NULL, PRIMARY KEY(skill_id))",
            "CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, 'bd87dd0053b011246cba304c35316f07')",
        )
    }
}
