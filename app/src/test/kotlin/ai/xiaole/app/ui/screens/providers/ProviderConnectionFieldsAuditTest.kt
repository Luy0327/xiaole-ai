package ai.xiaole.app.ui.screens.providers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.mutableStateOf
import ai.xiaole.app.R
import ai.xiaole.app.data.model.OpenAiEndpointMode
import ai.xiaole.app.ui.components.SettingsTextField
import ai.xiaole.app.ui.design.Lumen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.data.provider.BuiltinProviders
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.design.contentContrast
import ai.xiaole.app.ui.testing.ComposeAuditHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProviderConnectionFieldsAuditTest {
    @Test
    fun endpointModeFitsNarrowLargeTextAndCanSwitchApis() {
        val provider = BuiltinProviders.PROVIDERS.first { it.id == BuiltinProviders.DEEPSEEK_ID }
        val draft = mutableStateOf(ProviderConfigDraft.from(provider))
        ComposeAuditHost(width = 320, height = 800, fontScale = 1.3f).use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings(reduceTransparency = true), provideGlassHost = true) {
                    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                        ProviderSection(title = null) {
                            ProviderConnectionFields(provider, draft.value, { draft.value = it }, ProviderLoginState(),
                                enabled = true, browserError = null, onOpenBrowser = {}, onManageUsage = {},
                                onLogin = {}, onDisconnect = {}, onCancel = {})
                        }
                    }
                }
            }
            fun checkText(text: String, maxLines: Int) {
                val node = host.nodes(unmerged = true).single { n ->
                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
                }
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                val layout = layouts.single()
                assertTrue("$text occupies ${layout.lineCount} lines in ${layout.size}", layout.lineCount <= maxLines &&
                    !layout.isLineEllipsized(layout.lineCount - 1) && layout.getLineEnd(layout.lineCount - 1) == text.length)
            }
            fun click(text: String) {
                val action = host.nodes().single { n -> n.config.contains(SemanticsActions.OnClick) &&
                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
                assertTrue(action.config[SemanticsActions.OnClick].action!!.invoke())
                host.pump(40)
            }
            val title = host.activity.getString(R.string.ui_endpoint_mode_3c8546)
            checkText(title, 1)
            checkText("Chat Completions API", 1)
            checkText(host.activity.getString(R.string.page_use_standard_chat_completions_ee4b1a), 2)
            click(title)
            host.screenshot("provider-endpoint-menu-narrow130")
            click("Responses API")
            assertEquals(OpenAiEndpointMode.RESPONSES, draft.value.endpointMode)
            checkText("Responses API", 1)
            checkText(host.activity.getString(R.string.page_using_typed_items_with_semantic_streaming_events_f9c906), 4)
            host.screenshot("provider-endpoint-responses-narrow130")
        }
    }

    @Test
    fun settingsFieldsKeepTheirOutlineWhenFilledAndWhileEditing() {
        for (mode in listOf(AppearanceThemeMode.LIGHT, AppearanceThemeMode.DARK)) {
            ComposeAuditHost(width = 320, height = 360, fontScale = 1.3f).use { host ->
                var draft = "example"
                host.setContent {
                    AgentAppTheme(AppearanceSettings(themeMode = mode)) {
                        Column(Modifier.fillMaxSize().background(Lumen.colors.surfaceSolid).padding(16.dp)) {
                            SettingsTextField("Name", draft) { draft = it }
                        }
                    }
                }
                fun field() = host.nodes().single { it.config.contains(SemanticsProperties.EditableText) }
                fun checkOutline(state: String) {
                    val rect = field().boundsInWindow
                    val bitmap = host.screenshot("settings-$mode-$state")
                    val x = rect.center.x.toInt()
                    val y = rect.top.toInt()
                    val ratio = contentContrast(Color(bitmap.getPixel(x, y)), Color(bitmap.getPixel(x, y - 2)))
                    assertTrue("$mode/$state input boundary $ratio", ratio >= 3f)
                }
                checkOutline("filled")
                assertTrue(field().config[SemanticsActions.RequestFocus].action!!.invoke())
                host.pump()
                checkOutline("focused")
                for (entry in listOf("", "new value")) {
                    assertTrue(field().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(entry)))
                    host.pump()
                    assertEquals(entry, draft)
                }
            }
        }
    }

    @Test
    fun builtinConnectionInputsHaveConsistentVisibleBoundaries() {
        val provider = BuiltinProviders.PROVIDERS.first { it.id == BuiltinProviders.DEEPSEEK_ID }
        val draft = ProviderConfigDraft.from(provider).copy(apiKey = "fixture-secret")
        val themes = listOf("light" to AppearanceThemeMode.LIGHT, "dark" to AppearanceThemeMode.DARK)

        for ((themeName, themeMode) in themes) {
            ComposeAuditHost(width = 360, height = 800).use { host ->
                host.setContent {
                    AgentAppTheme(AppearanceSettings(themeMode = themeMode)) {
                        Column(Modifier.fillMaxSize()) {
                            ProviderSection(title = null) {
                                ProviderConnectionFields(
                                    provider = provider,
                                    draft = draft,
                                    onDraftChange = {},
                                    loginState = ProviderLoginState(),
                                    enabled = true,
                                    browserError = null,
                                    onOpenBrowser = {},
                                    onManageUsage = {},
                                    onLogin = {},
                                    onDisconnect = {},
                                    onCancel = {},
                                )
                            }
                        }
                    }
                }
                val fields = host.nodes()
                    .filter { it.config.getOrNull(SemanticsProperties.EditableText) != null }
                    .sortedBy { it.boundsInWindow.top }
                assertEquals("name, Base URL and API Key must all be editable fields", 3, fields.size)

                val bitmap = host.screenshot("provider-connection-fields-$themeName")
                for ((index, field) in fields.withIndex()) {
                    val bounds = field.boundsInWindow
                    val x = bounds.center.x.toInt().coerceIn(0, bitmap.width - 1)
                    val borderY = bounds.top.toInt().coerceIn(0, bitmap.height - 1)
                    val surfaceY = (borderY - 2).coerceIn(0, bitmap.height - 1)
                    val border = Color(bitmap.getPixel(x, borderY))
                    val surface = Color(bitmap.getPixel(x, surfaceY))
                    assertTrue(
                        "$themeName connection input $index needs a visible unfocused outline; " +
                            "border=$border surface=$surface contrast=${contentContrast(border, surface)}",
                        contentContrast(border, surface) >= 3f,
                    )
                }
            }
        }
    }
}
