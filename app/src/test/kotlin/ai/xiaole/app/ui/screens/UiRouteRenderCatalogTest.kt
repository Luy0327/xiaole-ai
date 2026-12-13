package ai.xiaole.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.R
import ai.xiaole.app.agent.browser.BrowserSessionRegistry
import ai.xiaole.app.agent.device.RootAccessState
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.autonomy.AutonomyPolicy
import ai.xiaole.app.data.model.*
import ai.xiaole.app.data.provider.BuiltinProviders
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.toEntity
import ai.xiaole.app.data.repository.CharacterRepository
import ai.xiaole.app.data.repository.catalog.CommunityCatalogRepository
import kotlinx.coroutines.runBlocking
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.app.AgentAppShell
import ai.xiaole.app.ui.components.monogramGradient
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.contentContrast
import ai.xiaole.app.ui.model.*
import ai.xiaole.app.ui.navigation.AppRoute
import ai.xiaole.app.ui.navigation.NewProviderType
import ai.xiaole.app.ui.screens.backup.DataBackupScreen
import ai.xiaole.app.ui.screens.browser.AgentBrowserScreen
import ai.xiaole.app.ui.screens.characters.*
import ai.xiaole.app.ui.screens.companion.*
import ai.xiaole.app.ui.screens.dashboard.*
import ai.xiaole.app.ui.screens.diagnostics.SystemHealthScreen
import ai.xiaole.app.ui.screens.dsh.*
import ai.xiaole.app.ui.screens.home.AgentHomeScreen
import ai.xiaole.app.ui.screens.imagegen.*
import ai.xiaole.app.ui.screens.inbox.TaskInboxScreen
import ai.xiaole.app.ui.screens.mcp.*
import ai.xiaole.app.ui.screens.memory.AgentMemoryScreen
import ai.xiaole.app.ui.screens.providers.*
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskEditorScreen
import ai.xiaole.app.ui.screens.settings.*
import ai.xiaole.app.ui.screens.skills.AgentSkillsScreen
import ai.xiaole.app.ui.screens.subagent.SubagentSettingsScreen
import ai.xiaole.app.ui.screens.taskdetail.TaskDetailScreen
import ai.xiaole.app.ui.screens.terminal.*
import ai.xiaole.app.ui.screens.tools.WebToolsSettingsScreen
import ai.xiaole.app.ui.screens.voice.SpeechScreen
import ai.xiaole.app.ui.state.*
import ai.xiaole.app.ui.testing.ComposeAuditHost
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.util.ReflectionHelpers
import android.os.Environment

/** Initial/fixture screenshots, not device screenshots or an assertion that every state is normal. */
@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiRouteRenderCatalogTest {
    @Test
    fun smallAvatarInitialsStayReadableAcrossEveryGradient() {
        for (name in listOf("A", "B", "C", "D", "E", "F")) {
            for (stop in monogramGradient(name)) {
                val ratio = contentContrast(Color.White, stop)
                assertTrue("$name: white initial on $stop has contrast $ratio", ratio >= 4.5f)
            }
        }
    }

    @Test
    fun conversationAndInputFitAtPaneBreakpoints() {
        for (width in listOf(599, 600, 679, 680, 839, 840, 900, 1024, 1039, 1040)) {
            ComposeAuditHost(width, 420).use { host ->
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                try {
                    val fixture = Fixture(host, scope)
                    val window = object : WindowInfo {
                        override val isWindowFocused = true
                        override val containerSize = IntSize(width, host.height)
                    }
                    host.setContent {
                        CompositionLocalProvider(LocalWindowInfo provides window) {
                            AgentAppTheme(AppearanceSettings(motionLevel = AppearanceMotionLevel.OFF,
                                reduceTransparency = true), provideGlassHost = true) {
                                Render(AppRoute.Chat, fixture, withPane = true)
                            }
                        }
                    }
                    host.screenshot("windows/chat-$width")
                    val input = host.nodes().single {
                        it.config.getOrNull(SemanticsProperties.EditableText)?.text == "Draft text"
                    }
                    val left = when { width < 600 -> 0; width < 680 -> 76; else -> 320 }
                    val right = if (width >= 1040) width - 360 else width
                    val rect = input.boundsInWindow
                    assertTrue("$width: chat input $rect outside $left..$right", rect.left >= left &&
                        rect.right <= right && rect.width >= 120 && rect.top > 200 && rect.height > 0 && rect.bottom <= host.height)
                } finally { scope.cancel() }
            }
        }
    }

    private val routes = listOf(
        AppRoute.Chat, AppRoute.Autonomy, AppRoute.Tasks(), AppRoute.Capabilities, AppRoute.Terminal,
        AppRoute.WebToolsSettings, AppRoute.ImageGenSettings, AppRoute.ImageGenGallery, AppRoute.Skills,
        AppRoute.CapabilityDetail("web"), AppRoute.TaskDetail("chat", "audit"), AppRoute.ScheduledTaskEditor(),
        AppRoute.Subagents, AppRoute.ModelAssignment, AppRoute.Characters, AppRoute.CharacterDetail("audit"),
        AppRoute.CharacterEditor(), AppRoute.CharacterPersona, AppRoute.CharacterMemory("audit"),
        AppRoute.SystemHealth, AppRoute.Settings, AppRoute.AppearanceSettings, AppRoute.SpeechSettings,
        AppRoute.DataBackup, AppRoute.Memory, AppRoute.CompanionOverview, AppRoute.CompanionLife,
        AppRoute.CompanionRelationships, AppRoute.CompanionPersonMemory, AppRoute.CompanionProactive,
        AppRoute.LinuxEnvironment, AppRoute.SharedFolders, AppRoute.Workspace, AppRoute.LinuxFiles("alpine"),
        AppRoute.ModelProviders, AppRoute.CommunityCatalog, AppRoute.CommunityCatalogProvider("audit"),
        AppRoute.McpServers, AppRoute.McpServerDetail("audit"), AppRoute.DshPlugins, AppRoute.DshPluginMarket,
        AppRoute.ModelProviderDetail(BuiltinProviders.DEEPSEEK_ID), AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible),
    )

    @Test
    fun recordEveryRouteInLightDarkAndNarrowLargeText() {
        assertEquals(43, routes.map { it.javaClass.simpleName }.distinct().size)
        val app = RuntimeEnvironment.getApplication()
        CharacterRepository.initialize(app)
        val character = runBlocking { CharacterRepository.createDefaultCharacter() }
        val provider = runBlocking { CommunityCatalogRepository.loadLocal(app) }.providers.first { it.models.isNotEmpty() }
        val server = McpServerSetting("audit", "Local catalog fixture", "https://example.invalid/mcp",
            tools = listOf(McpToolDefinition("long_tool_name_for_narrow_widths", inputSchemaJson = "{}",
                description = "A long tool description with enough detail for the expanded preview. ".repeat(8))))
        runBlocking { XiaoleDatabase.get(app).mcpServerDao().insert(server.toEntity()) }
        // ShadowUserEnvironment owns its own external-directory list, independent of
        // ShadowStorageManager's volumes. Configure the API used by Environment here.
        val sharedStorage = ShadowEnvironment.addExternalDir(File(RuntimeEnvironment.getApplication().filesDir, "audit-shared").path)
        ShadowEnvironment.setExternalStorageState(sharedStorage, Environment.MEDIA_MOUNTED)
        val report = File("build/reports/ui-audit")
        report.mkdirs()
        val index = StringBuilder("route\tconfiguration\tevidence\tstate\n")
        val colors = StringBuilder("route\tconfiguration\ttext\tresolved_role\tforeground_argb\trendered_foreground\tbackground_sample\tcontrast_estimate\tinteraction_state\tbounds\tnote\n")
        val failures = mutableListOf<String>()
        val geometry = StringBuilder("route\tconfiguration\ttext\tlines\toverflow\twidth\tbounds\teditable\n")
        val scrolling = StringBuilder("route\tviewport\tbefore\tafter\tmax\tevidence\n")
        for ((name, width, scale) in listOf(Triple("light", 360, 1f), Triple("dark", 360, 1f), Triple("narrow130", 320, 1.3f))) {
            for (entry in routes) {
                val route = when (entry) {
                    is AppRoute.CharacterDetail -> AppRoute.CharacterDetail(character.id)
                    is AppRoute.CharacterMemory -> AppRoute.CharacterMemory(character.id)
                    is AppRoute.CommunityCatalogProvider -> AppRoute.CommunityCatalogProvider(provider.id)
                    else -> entry
                }
                val routeName = route.javaClass.simpleName
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                val info = app.applicationInfo
                val previousLocale = ReflectionHelpers.getField<Int>(info, "localeConfigRes")
                try {
                    if (route == AppRoute.Settings) ReflectionHelpers.setField(info, "localeConfigRes", R.xml.locales_config)
                    ComposeAuditHost(width = width, height = 800, fontScale = scale).use { host ->
                        val fixture = Fixture(host, scope)
                        if (route is AppRoute.CharacterEditor) fixture.characters.prepareEditor(null)
                        if (route is AppRoute.CharacterDetail) fixture.characters.loadDetail(character.id)
                        if (route is AppRoute.Characters) fixture.characters.loadLibrary()
                        if (route is AppRoute.CommunityCatalogProvider || route == AppRoute.CommunityCatalog) {
                            fixture.catalog.ensureLoaded()
                        }
                        var roles = emptyMap<String, Color>()
                        host.setContent {
                            AgentAppTheme(AppearanceSettings(themeMode = if (name == "dark") AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT,
                                motionLevel = AppearanceMotionLevel.OFF, reduceTransparency = true, tiltLightEnabled = false), provideGlassHost = true) {
                                val c = Lumen.colors
                                val accent = Lumen.identity
                                val miuix = MiuixTheme.colorScheme
                                SideEffect { roles = mapOf(
                                    "surface" to miuix.surface,
                                    "label1" to c.label1, "label2" to c.label2, "label3" to c.label3,
                                    "disabledContent" to c.disabledContent,
                                    "miuix.disabledOnPrimaryButton" to miuix.disabledOnPrimaryButton,
                                    "miuix.disabledOnSurface" to miuix.disabledOnSurface,
                                    "miuix.disabledOnSecondaryVariant" to miuix.disabledOnSecondaryVariant,
                                    "status.done.content" to c.statusContent.done, "status.error.content" to c.statusContent.error,
                                    "status.waiting.content" to c.statusContent.waiting, "identity.solid" to accent.solid,
                                ) }
                                Render(route, fixture)
                            }
                        }
                        val required = when (route) {
                            AppRoute.ImageGenSettings -> host.activity.getString(R.string.imagegen_enable_title)
                            is AppRoute.CharacterDetail, AppRoute.Characters -> character.card.name
                            is AppRoute.McpServerDetail, AppRoute.McpServers -> server.name
                            is AppRoute.CommunityCatalogProvider -> provider.name
                            else -> null
                        }
                        if (required != null) {
                            fun loaded() = host.nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text)
                                .orEmpty().any { it.text.contains(required) } }
                            val deadline = System.nanoTime() + 5_000_000_000L
                            while (!loaded() && System.nanoTime() < deadline) host.pump(2)
                            assertTrue("$routeName failed to render '$required'", loaded())
                            host.pump()
                        }
                        if (route == AppRoute.CommunityCatalog) {
                            val deadline = System.nanoTime() + 5_000_000_000L
                            while (fixture.catalog.loading && System.nanoTime() < deadline) host.pump(2)
                            assertTrue("local catalog not populated", !fixture.catalog.catalog?.providers.isNullOrEmpty())
                            host.pump()
                        }
                        val nodes = host.nodes()
                        val mustFit = when (route) {
                            AppRoute.Chat -> host.activity.getString(R.string.chat_input_hint)
                            AppRoute.ImageGenSettings -> host.activity.getString(R.string.imagegen_enable_summary)
                            is AppRoute.McpServerDetail -> server.tools.first().name
                            else -> null
                        }
                        var completeText = false
                        if (route is AppRoute.ModelProviderDetail && route.providerId == BuiltinProviders.DEEPSEEK_ID) {
                            val editableFields = nodes.filter { it.config.getOrNull(SemanticsProperties.EditableText) != null }
                            assertTrue("configured DeepSeek detail must render its connection inputs", editableFields.size >= 3)
                            assertTrue("configured DeepSeek detail must show its actual name", nodes.any { node ->
                                node.config.getOrNull(SemanticsProperties.EditableText)?.text == "DeepSeek"
                            })
                            assertTrue("configured DeepSeek detail must label its URL input", nodes.any { node ->
                                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Base URL" }
                            })
                        }
                        assertTrue("$routeName/$name must display content", nodes.any { it.config.getOrNull(SemanticsProperties.Text).orEmpty().isNotEmpty() })
                        val fileName = "routes/$name/$routeName"
                        val bitmap = host.screenshot(fileName)
                        index.append("$routeName\t$name\t$fileName.png\tinitial/fixture; reduced transparency; squircle shader off; native raster AGSL enabled\n")
                        for (node in nodes) {
                            val editable = node.config.contains(SemanticsProperties.EditableText)
                            if (!editable && node.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty()) continue
                            val layouts = mutableListOf<TextLayoutResult>()
                            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                            val layout = layouts.firstOrNull() ?: continue
                            val rect = node.boundsInWindow
                            val left = rect.left.toInt().coerceIn(0, bitmap.width)
                            val right = rect.right.toInt().coerceIn(0, bitmap.width)
                            val top = rect.top.toInt().coerceIn(0, bitmap.height)
                            val bottom = rect.bottom.toInt().coerceIn(0, bitmap.height)
                            if (right <= left || bottom <= top) continue
                            val text = if (node.config.contains(SemanticsProperties.Password)) "[password]" else
                                layout.layoutInput.text.text.replace('\t', ' ').replace('\n', ' ')
                            val clipped = (0 until layout.lineCount).any { line ->
                                layout.isLineEllipsized(line) || layout.getLineLeft(line) < -1f ||
                                    layout.getLineRight(line) > layout.size.width + 1f || layout.getLineBottom(line) > layout.size.height + 1f
                            } || layout.getLineEnd(layout.lineCount - 1) < layout.layoutInput.text.length
                            geometry.append("$routeName\t$name\t$text\t${layout.lineCount}\t$clipped\t${layout.size.width}\t$rect\t$editable\n")
                            if (text == mustFit && !clipped) completeText = true
                            if (route == AppRoute.ImageGenSettings && editable && bottom - top >= 40 && top > 2) {
                                val x = (left + right) / 2
                                val edge = contentContrast(Color(bitmap.getPixel(x, top)), Color(bitmap.getPixel(x, top - 2)))
                                if (edge < 3f) failures += "$routeName/$name: input at $rect has boundary $edge"
                            }
                            if (route == AppRoute.ScheduledTaskEditor && text.startsWith("Next run:") && clipped) {
                                failures += "$routeName/$name: incomplete next run time '$text'"
                            }
                            if (text.isBlank()) continue
                            if (!editable && layout.lineCount >= 3 && layout.layoutInput.text.text.none { it == '\n' } &&
                                (0 until layout.lineCount).all { layout.getLineEnd(it, visibleEnd = true) - layout.getLineStart(it) <= 2 }) {
                                failures += "$routeName/$name: '$text' squeezed into ${layout.lineCount} lines at $rect"
                            }
                            val foreground = layout.layoutInput.style.color
                            if (foreground == Color.Unspecified) continue
                            val histogram = HashMap<Int, Int>()
                            for (y in top until bottom step 2) for (x in left until right step 2) {
                                val pixel = bitmap.getPixel(x, y)
                                histogram[pixel] = (histogram[pixel] ?: 0) + 1
                            }
                            // A solid glyph can outnumber each individual shade in a gradient.
                            // Group similar shades, then use a real pixel from the dominant group.
                            val groups = histogram.entries.groupBy { it.key and 0x00F0F0F0 }
                            val dominant = groups.values.maxBy { group -> group.sumOf { it.value } }
                            val background = Color(dominant.maxBy { it.value }.key)
                            val role = roles.filterValues { it == foreground }.keys.joinToString("/").ifEmpty { "component/local" }
                            val semanticsChain = generateSequence(node) { it.parent }.toList()
                            val hasDisabledAncestor = semanticsChain.any { it.config.contains(SemanticsProperties.Disabled) }
                            val hasClickAction = semanticsChain.any { it.config.getOrNull(SemanticsActions.OnClick) != null }
                            val interactionState = when {
                                hasDisabledAncestor -> "disabled"
                                hasClickAction -> "enabled"
                                else -> "static"
                            }
                            val renderedForeground = foreground.compositeOver(background)
                            val contrast = contentContrast(foreground, background)
                            // Product readability also applies to unavailable actions. Alpha alone never grants an exemption.
                            if (contrast < 4.5f) {
                                failures += "$routeName/$name: text '$text' has $contrast:1 contrast ($foreground on $background)"
                            }
                            val note = if (layout.layoutInput.text.spanStyles.isEmpty()) "background mode estimate" else "base style only; inline spans require inspection"
                            fun hex(c: Color) = "%08X".format(c.toArgb())
                            colors.append("$routeName\t$name\t$text\t$role\t${hex(foreground)}\t${hex(renderedForeground)}\t${hex(background)}\t$contrast\t$interactionState\t$rect\t$note\n")
                        }
                        if (mustFit != null && !completeText) failures += "$routeName/$name: missing or clipped '$mustFit'"
                        if (name == "narrow130" || route is AppRoute.ModelProviderDetail) {
                            val scroller = nodes.filter { it.config.contains(SemanticsActions.ScrollBy) &&
                                it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                                .maxByOrNull { it.boundsInWindow.height }
                            val range = scroller?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
                            if (scroller == null || range == null || range.maxValue() <= 0f) {
                                if (route is AppRoute.ModelProviderDetail) error("Provider actions must be reached by scrolling")
                                scrolling.append("$routeName\tinitial\t0\t0\t0\t$fileName.png\n")
                            } else {
                                // Lazy lists estimate the total range. Advance by overlapping viewports,
                                // and record the position actually reached, not an inferred percentage.
                                val scrollBy = requireNotNull(scroller.config[SemanticsActions.ScrollBy].action)
                                val step = scroller.boundsInWindow.height * 0.65f
                                var before = range.value()
                                if (name == "narrow130" && step > 0f) {
                                    for (page in 1..12) {
                                        if (before >= range.maxValue()) break
                                        scrollBy(0f, step)
                                        host.pump(24)
                                        val position = range.value()
                                        if (position >= range.maxValue()) break
                                        check(position > before) { "Stalled at $before of ${range.maxValue()}" }
                                        val path = "scroll/$routeName-step$page"
                                        host.screenshot(path)
                                        scrolling.append("$routeName\t$name-step$page\t$before\t$position\t${range.maxValue()}\t$path.png\n")
                                        before = position
                                    }
                                }
                                if (range.value() < range.maxValue()) {
                                    scrollBy(0f, 100000f)
                                    host.pump(42)
                                }
                                val end = if (name == "narrow130") "scroll/$routeName" else "scroll/$name-$routeName"
                                val after = host.screenshot(end)
                                val latest = host.nodes().filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                                    .maxByOrNull { it.boundsInWindow.height }?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: range
                                val movement = when {
                                    latest.value() == before -> "no-movement"
                                    latest.value() >= latest.maxValue() -> "end"
                                    else -> "partial"
                                }
                                scrolling.append("$routeName\t$name-$movement\t$before\t${latest.value()}\t${latest.maxValue()}\t$end.png\n")
                                check(movement == "end") { "Unexpected final scroll position ${latest.value()} of ${latest.maxValue()}" }
                                if (route == AppRoute.Settings || route == AppRoute.ImageGenSettings) {
                                    check(before > 0f) { "Expected intermediate viewport for $routeName" }
                                }
                                if (route == AppRoute.Autonomy) {
                                    val buttons = listOf(R.string.ui2_autonomy_set_all_auto, R.string.ui2_autonomy_set_all_confirm,
                                        R.string.ui2_autonomy_restore_defaults).map { id ->
                                        val label = host.activity.getString(id)
                                        host.nodes().single { it.config.contains(SemanticsActions.OnClick) &&
                                            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == label } }.boundsInWindow
                                    }
                                    assertTrue("Autonomy actions must be visible and separated: $buttons",
                                        buttons.all { it.height >= 44f } && buttons.zipWithNext().all { (a, b) -> b.top > a.bottom })
                                }
                                if (route == AppRoute.Settings) {
                                    val version = host.activity.getString(R.string.ui_about_version_title)
                                    assertTrue("Settings never reached the About section", movement == "end" && host.nodes().any { n ->
                                        n.boundsInWindow.height > 0 && n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == version }
                                    })
                                }
                                if (route is AppRoute.ModelProviderDetail) {
                                    val reset = host.activity.getString(R.string.page_reset_built_in_configuration_35b6ec)
                                    val button = host.nodes().single { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == reset } }
                                    val layouts = mutableListOf<TextLayoutResult>()
                                    button.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                                    val bounds = button.boundsInWindow
                                    val bg = Color(after.getPixel(bounds.center.x.toInt(), bounds.top.toInt() + 4))
                                    val ratio = contentContrast(layouts.first().layoutInput.style.color, bg)
                                    if (ratio < 4.5f) failures += "$routeName/$name: reset action contrast $ratio on $bg"
                                }
                                if (route == AppRoute.DshPlugins) {
                                    val band = (5..40).map { y -> Color(after.getPixel(55, y)) }
                                    // The back button casts a neutral shadow. A colored button behind the bar must be hidden.
                                    if (band.any { contentContrast(it, roles.getValue("surface")) > 1.25f }) {
                                        failures += "DSH content bleeds through reduced-transparency header"
                                    }
                                }
                            }
                        }
                        if (name == "narrow130" && (route is AppRoute.CharacterDetail || route is AppRoute.McpServerDetail)) {
                            fun clickText(label: String) {
                                val node = host.nodes().first { n -> n.config.contains(SemanticsActions.OnClick) &&
                                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }
                                assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
                                host.pump(40)
                            }
                            if (route is AppRoute.McpServerDetail) {
                                clickText(host.activity.getString(R.string.ui_misc_expand_description))
                                host.screenshot("mcp-expanded-narrow")
                                clickText(host.activity.getString(R.string.ui_misc_collapse_description))
                            } else {
                                val list = host.nodes().first { it.config.contains(SemanticsActions.ScrollToIndex) }
                                list.config[SemanticsActions.ScrollToIndex].action!!.invoke(0)
                                host.pump(40)
                                val description = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                                    .maxBy { it.text.length }.text
                                clickText(description)
                                val preview = host.nodes(unmerged = true).first { n ->
                                    n.config.contains(SemanticsProperties.VerticalScrollAxisRange) &&
                                        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == description } }
                                preview.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 10000f)
                                host.pump(42)
                                val axis = preview.config[SemanticsProperties.VerticalScrollAxisRange]
                                assertTrue(axis.value() == axis.maxValue())
                                host.screenshot("character-description-end")
                                clickText(host.activity.getString(R.string.action_close))
                            }
                        }
                    }
                } catch (failure: Throwable) {
                    failures += "$routeName/$name: ${failure.javaClass.simpleName}: ${failure.message}"
                    File(report, "failure-$routeName-$name.txt").writeText(failure.stackTraceToString())
                    index.append("$routeName\t$name\tFAILED\t${failure.message?.replace('\n', ' ')}\n")
                } finally {
                    if (route == AppRoute.Settings) ReflectionHelpers.setField(info, "localeConfigRes", previousLocale)
                    scope.cancel()
                }
            }
        }
        File(report, "render-index.tsv").writeText(index.toString())
        File(report, "render-geometry.tsv").writeText(geometry.toString())
        File(report, "render-scroll.tsv").writeText(scrolling.toString())
        File(report, "render-colors.tsv").writeText(colors.toString())
        File(report, "render-failures.txt").writeText(failures.joinToString("\n"))
        assertTrue("Route render failures:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    private class Fixture(val host: ComposeAuditHost, scope: CoroutineScope) {
        val context get() = host.activity
        val characters = CharacterLibraryStore(context, scope)
        val catalog = CommunityCatalogStore(context, scope)
        val tools = buildToolsState(context)
        val grants = capabilityGrantStore(context)
        val terminal = UserTerminalStore(context, scope)
        val console = ConsoleStore(context, scope)
    }

    @Composable
    private fun Render(route: AppRoute, f: Fixture, withPane: Boolean = false) {
        when (route) {
            AppRoute.Chat -> AgentAppShell(currentRoute = AppRoute.Chat, isCurrentRoute = true,
                conversationPaneState = if (withPane) ConversationPaneUiState(listOf(ConversationSummaryUi(
                    "audit", "A long conversation title for narrow navigation", "Preview", "Today", mode = ConversationModeUi.Chat)), "audit", "") else null,
                isConversationPaneOpen = false, onBack = {}, onOpenConversationPane = {},
                onDismissConversationPane = {}, onSearchConversations = {}, onNewConversation = {}, onOpenTerminal = {},
                onOpenBrowser = {}, onSelectConversation = {}, onConversationTogglePin = {}, onConversationRename = {},
                onConversationExport = {}, onConversationDelete = {}, onOpenCapabilities = {}, onOpenSkills = {},
                onOpenTaskInbox = {}, taskAttentionCount = 0, onOpenCharacters = {}, onOpenPermissions = {},
                onOpenSettings = {}, onOpenModelProviders = {}, homeModelPickerState = AgentModelPickerUiState()) { padding ->
                AgentHomeScreen(AgentChatUiState(messages = listOf(UserMessageUi("u", "请检查这段文字的显示"),
                    AgentMessageUi("a", "## 显示检查\n正文、**重点**与[链接](https://example.com)。\n\n> 引用说明\n\n`code`")),
                     input = if (withPane) "Draft text" else "", isStreaming = false, thinkingEnabled = true), AgentModelPickerUiState(), "audit", {},
                    topInset = padding.calculateTopPadding())
            }
            AppRoute.Autonomy -> AutonomyPolicyScreen(AutonomyPolicy(), { _, _ -> }, {}, {}, { _, _ -> }, { _, _ -> }, {}, {})
            is AppRoute.Tasks -> TaskInboxScreen(emptyList(), {}, {}, {}, route.segment, {}, {})
            AppRoute.Capabilities -> CapabilityCatalogScreen(f.tools.groups, f.grants, {}, {})
            AppRoute.Terminal -> TerminalEntryScreen(f.terminal, f.console, {})
            AppRoute.WebToolsSettings -> WebToolsSettingsScreen({})
            AppRoute.ImageGenSettings -> ImageGenSettingsScreen({}, {})
            AppRoute.ImageGenGallery -> ImageGenGalleryScreen({})
            AppRoute.Skills -> AgentSkillsScreen(AgentSkillsUiState(isLoading = false), {})
            is AppRoute.CapabilityDetail -> CapabilityDetailScreen(buildCapabilityCards(f.tools.groups, f.grants::isEnabled).first(),
                f.grants, {}, AgentToolCapabilities(rootAvailable = false))
            is AppRoute.TaskDetail -> TaskDetailScreen(taskId = "audit", sourceType = "chat", onNavigate = {},
                detailState = TaskDetailUiState.Ready(TaskDetailUi("chat", "audit", "run", "任务显示检查", ScheduledTaskRunStatus.DELIVERED, 1L, "结果已完成")),
                onOpenRun = { _, _, _ -> }, onBack = {})
            is AppRoute.ScheduledTaskEditor -> ScheduledTaskEditorScreen(onSaved = {}, onBack = {})
            AppRoute.Subagents -> SubagentSettingsScreen({})
            AppRoute.ModelAssignment -> ModelAssignmentScreen({})
            AppRoute.Characters -> CharacterLibraryScreen(f.characters, {}, {})
            is AppRoute.CharacterDetail -> CharacterDetailScreen(route.characterId, f.characters, {}, {}, { _, _ -> })
            is AppRoute.CharacterEditor -> CharacterEditorScreen(route.characterId, f.characters, {}, {})
            AppRoute.CharacterPersona -> CharacterPersonaScreen(f.characters, {})
            is AppRoute.CharacterMemory -> CharacterMemoryScreen(route.characterId, f.characters, {})
            AppRoute.SystemHealth -> SystemHealthScreen(emptyList(), RootAccessState(), null, "audit", {}, {}, {}, {})
            AppRoute.Settings -> SettingsScreen(f.context, {}, {})
            AppRoute.AppearanceSettings -> AppearanceSettingsScreen({})
            AppRoute.SpeechSettings -> SpeechScreen({})
            AppRoute.DataBackup -> DataBackupScreen(f.context, {}, { error("not invoked") }, { error("not invoked") })
            AppRoute.Memory -> AgentMemoryScreen(AgentMemoryUiState(isLoading = false, savedContent = "# 记忆\n已保存的内容", draft = "# 记忆\n已保存的内容"), {})
            AppRoute.CompanionOverview -> CompanionOverviewScreen(CompanionLifeUiState(isLoading = false), CompanionRelationshipUiState(isLoading = false),
                CompanionPersonMemoryUiState(isLoading = false), onNavigate = {}, onBack = {})
            AppRoute.CompanionLife -> CompanionLifeScreen(CompanionLifeUiState(isLoading = false, diary = "今天完成了一项计划。"), {}, {})
            AppRoute.CompanionRelationships -> CompanionRelationshipScreen(CompanionRelationshipUiState(isLoading = false), {}, {})
            AppRoute.CompanionPersonMemory -> CompanionPersonMemoryScreen(CompanionPersonMemoryUiState(isLoading = false), {}, {})
            AppRoute.CompanionProactive -> CompanionProactiveScreen(CompanionRelationshipUiState(isLoading = false), {}, {})
            AppRoute.LinuxEnvironment -> LinuxEnvironmentScreen(f.context, {}, {})
            AppRoute.SharedFolders -> SharedFoldersScreen(f.context, {})
            AppRoute.Workspace -> WorkspaceScreen({})
            is AppRoute.LinuxFiles -> LinuxFilesScreen(f.context, route.distribution, {})
            AppRoute.ModelProviders -> ModelProviderListScreen({}, {})
            AppRoute.CommunityCatalog -> CommunityCatalogScreen(f.catalog, {}, {})
            is AppRoute.CommunityCatalogProvider -> CommunityCatalogProviderScreen(route.catalogId, f.catalog, {}, {})
            AppRoute.McpServers -> McpServersScreen({}, {})
            is AppRoute.McpServerDetail -> McpServerDetailScreen(route.serverId, {})
            AppRoute.DshPlugins -> DshPluginsScreen(f.context, {}, {})
            AppRoute.DshPluginMarket -> DshPluginMarketScreen(f.context, {})
            is AppRoute.ModelProviderDetail -> ModelProviderDetailScreen(providerId = route.providerId, onBack = {})
            is AppRoute.ModelProviderNew -> ModelProviderDetailScreen(newType = route.providerType, onBack = {})
        }
    }
}
