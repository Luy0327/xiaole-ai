package ai.xiaole.app.ui.screens.terminal

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.agent.terminal.BuildArtifactReport
import ai.xiaole.app.ui.state.WorkspaceEntry
import ai.xiaole.app.ui.state.WorkspaceFileStore
import ai.xiaole.app.ui.design.LumenEmptyCard
import ai.xiaole.app.ui.components.PreferenceGroupItem
import ai.xiaole.app.ui.components.ScaffoldPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun WorkspaceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var chroot by rememberSaveable { mutableStateOf(false) }
    val store = remember(context.applicationContext, chroot) { WorkspaceFileStore(context, chroot) }
    val scope = rememberCoroutineScope()
    var path by rememberSaveable { mutableStateOf("") }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDigest by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSize by rememberSaveable { mutableStateOf<Long?>(null) }
    var report by remember(store, path) { mutableStateOf<BuildArtifactReport?>(null) }
    var entries by remember { mutableStateOf<List<WorkspaceEntry>?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<WorkspaceMessage?>(null) }
    var publicAccess by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    val accessLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        publicAccess = Environment.isExternalStorageManager()
    }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !chroot) scope.launch {
            busy = true
            try {
                path = ai.xiaole.app.ui.state.ProjectArchiveImporter.importZip(context.applicationContext, uri)
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_imported), isError = false)
                revision++
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true) }
            finally { busy = false }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            try {
                var succeeded = 0
                uris.forEach { if (store.importFile(it)) succeeded++ }
                message = if (succeeded == uris.size) {
                    WorkspaceMessage(resources.getString(R.string.capability_workspace_imported), isError = false)
                } else {
                    WorkspaceMessage(
                        resources.getQuantityString(R.plurals.capability_workspace_partial_import, succeeded, succeeded),
                        isError = true,
                    )
                }
                if (succeeded > 0) path = "imports"
                revision++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
            } finally {
                busy = false
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = pendingExport
        val digest = pendingDigest
        val size = pendingSize
        pendingExport = null
        pendingDigest = null
        pendingSize = null
        if (uri != null && source != null) scope.launch {
            busy = true
            try {
                store.exportFile(source, uri, digest, size)
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_exported), isError = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val reason = if (error.message == "WORKSPACE_FILE_CHANGED") R.string.env_artifact_changed else R.string.capability_workspace_failed
                message = WorkspaceMessage(resources.getString(reason), isError = true)
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(path) { entries = null }
    LaunchedEffect(path, revision, store) {
        try {
            val listed = store.list(path)
            entries = listed
            report = if (path.isEmpty() && listed.any { it.name == BuildArtifactReport.FILE_NAME && !it.directory }) {
                store.buildReport()
            } else null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (entries == null) entries = emptyList()
            report = null
            message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
        }
    }
    val onOpenPublicAccess: () -> Unit = {
        try {
            accessLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        } catch (_: android.content.ActivityNotFoundException) {
            message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.capability_workspace),
        onBack = onBack,
    ) {
        item(key = "workspace-info") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                BasicComponent(
                    title = if (chroot) "chroot · /workspace" else stringResource(R.string.capability_workspace_private),
                    summary = if (chroot) ai.xiaole.app.agent.terminal.TerminalRuntime.ROOT_WORKSPACE_PATH else stringResource(R.string.capability_workspace_private_summary),
                )
                if (chroot || ai.xiaole.app.agent.device.RootAccess.isGranted) ArrowPreference(
                    title = stringResource(R.string.env_workspace, if (chroot) "PRoot" else "chroot"),
                    enabled = !busy && pendingExport == null,
                    onClick = { entries = null; path = ""; message = null; chroot = !chroot },
                )
            }
        }
        item(key = "actions") {
            val publicSummary = if (publicAccess) {
                stringResource(R.string.capability_workspace_public_granted)
            } else {
                stringResource(R.string.capability_workspace_public_summary)
            }
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                if (!chroot) ArrowPreference(
                    title = stringResource(R.string.env_zip), enabled = !busy,
                    onClick = { zipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
                )
                if (!chroot) ArrowPreference(
                    title = stringResource(R.string.capability_workspace_import),
                    enabled = !busy,
                    endActions = {
                        if (busy) {
                            InfiniteProgressIndicator(size = 20.dp)
                        }
                    },
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                )
                ArrowPreference(
                    title = stringResource(R.string.capability_workspace_public),
                    summary = publicSummary,
                    onClick = onOpenPublicAccess,
                )
            }
        }
        message?.let { current ->
            item(key = "message") {
                Card(
                    modifier = Modifier
                        .animateItem()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = current.text,
                        titleColor = BasicComponentDefaults.titleColor(
                            color = if (current.isError) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onBackground,
                        ),
                        endActions = {
                            IconButton(onClick = { message = null }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    modifier = Modifier.size(18.dp),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                )
                            }
                        },
                    )
                }
            }
        }
        report?.let { result ->
            item(key = "build-report") {
                Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    ArrowPreference(
                        title = stringResource(R.string.env_report, result.jobId.take(8)),
                        summary = "${result.outcome} · ${result.artifacts.size} APK",
                        enabled = !busy && pendingExport == null,
                        onClick = { revision++ },
                    )
                    result.artifacts.forEach { artifact ->
                        val status = if (artifact.signatureVerified && artifact.alignmentVerified) R.string.env_apk_checked else R.string.env_apk_unchecked
                        ArrowPreference(
                            title = artifact.path,
                            summary = listOf(stringResource(status), artifact.targetAbis.joinToString(),
                                Formatter.formatShortFileSize(context, artifact.size), "SHA-256 ${artifact.sha256}")
                                .filter(String::isNotBlank).joinToString(" · "),
                            enabled = !busy && pendingExport == null,
                            onClick = {
                                pendingExport = artifact.path
                                pendingDigest = artifact.sha256
                                pendingSize = artifact.size
                                exportLauncher.launch(artifact.path.substringAfterLast('/'))
                            },
                        )
                    }
                }
            }
        }
        item(key = "path") {
            val sectionText = if (path.isBlank()) stringResource(R.string.capability_workspace_files) else path
            SmallTitle(sectionText)
        }
        val currentEntries = entries
        val hasParent = path.isNotBlank()
        if (hasParent) {
            item(key = "parent") {
                PreferenceGroupItem(
                    isFirst = true,
                    isLast = currentEntries.isNullOrEmpty(),
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.capability_workspace_parent),
                        startAction = {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp).size(24.dp),
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { path = path.substringBeforeLast('/', "") },
                    )
                }
            }
        }
        when {
            currentEntries == null -> item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(size = 24.dp)
                }
            }
            currentEntries.isEmpty() -> item(key = "empty") {
                LumenEmptyCard(
                    title = stringResource(R.string.capability_workspace_empty),
                    summary = stringResource(R.string.capability_workspace_empty_summary),
                    icon = Icons.Rounded.FolderOpen,
                )
            }
            else -> itemsIndexed(currentEntries, key = { _, entry -> entry.path }) { index, entry ->
                val summary = if (entry.directory) stringResource(R.string.capability_workspace_directory)
                else stringResource(
                    R.string.capability_workspace_file_export,
                    Formatter.formatShortFileSize(context, entry.size),
                )
                val icon = if (entry.directory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile
                val onEntryClick: () -> Unit = {
                    if (entry.directory) {
                        path = entry.path
                    } else {
                        pendingExport = entry.path
                        exportLauncher.launch(entry.name)
                    }
                }
                PreferenceGroupItem(
                    isFirst = index == 0 && !hasParent,
                    isLast = index == currentEntries.lastIndex,
                ) {
                    ArrowPreference(
                        title = entry.name,
                        summary = summary,
                        startAction = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp).size(24.dp),
                                tint = if (entry.directory) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        },
                        enabled = !busy && pendingExport == null,
                        onClick = onEntryClick,
                    )
                }
            }
        }
    }
}

private data class WorkspaceMessage(val text: String, val isError: Boolean)
