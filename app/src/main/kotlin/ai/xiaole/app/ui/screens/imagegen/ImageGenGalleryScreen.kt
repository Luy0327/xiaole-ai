package ai.xiaole.app.ui.screens.imagegen

import ai.xiaole.app.ui.design.ToastKind
import ai.xiaole.app.ui.design.LumenToast
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenRadius
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenType
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.agent.imagegen.GeneratedImageRecord
import ai.xiaole.app.agent.imagegen.GeneratedImageStore
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.design.LumenEmptyCard
import ai.xiaole.app.ui.components.LocalChatImagePreviewer
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.TopBarActionButton
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.components.chat.rememberChatImageBitmap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Delete
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Composable
internal fun ImageGenGalleryScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val previewer = LocalChatImagePreviewer.current
    var records by remember { mutableStateOf<List<GeneratedImageRecord>>(emptyList()) }
    var totalBytes by remember { mutableStateOf(0L) }
    var loading by remember { mutableStateOf(true) }
    var loadFailure by remember { mutableStateOf<String?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<GeneratedImageRecord?>(null) }
    var retainedDelete by remember { mutableStateOf<GeneratedImageRecord?>(null) }
    if (pendingDelete != null) retainedDelete = pendingDelete
    val itemBounds = remember { mutableStateMapOf<Int, Rect>() }

    fun reload() {
        scope.launch {
            loading = true
            loadFailure = null
            runCatching {
                withContext(Dispatchers.IO) {
                    GeneratedImageStore.listRecords(context) to GeneratedImageStore.totalStorageBytes(context)
                }
            }.fold(
                onSuccess = { (list, bytes) ->
                    records = list
                    totalBytes = bytes
                    loading = false
                },
                onFailure = {
                    loading = false
                    loadFailure = resources.getString(R.string.imagegen_gallery_load_failed)
                },
            )
        }
    }

    LaunchedEffect(Unit) { reload() }

    val imagePaths = remember(records) { records.map { it.filePath } }
    val openAt: (Int) -> Unit = { idx ->
        previewer?.open(
            images = imagePaths,
            initialIndex = idx,
            groupKey = "image_gen_gallery",
            sourceBoundsProvider = { page -> itemBounds[page] },
            sourceCornerRadius = LumenRadius.M,
        )
    }

    val deleteSingle: (GeneratedImageRecord) -> Unit = { rec ->
        scope.launch {
            val ok = withContext(Dispatchers.IO) { GeneratedImageStore.deleteRecord(context, rec.filePath) }
            pendingDelete = null
            reload()
            val msg = resources.getString(
                if (ok) R.string.imagegen_gallery_deleted else R.string.imagegen_gallery_delete_failed,
            )
            LumenToast.show(msg, ToastKind.Info)
        }
    }

    val clearAll: () -> Unit = {
        scope.launch {
            val count = withContext(Dispatchers.IO) { GeneratedImageStore.clearAll(context) }
            confirmClearAll = false
            reload()
            val msg = if (count > 0) {
                resources.getQuantityString(R.plurals.imagegen_gallery_cleared, count, count)
            } else {
                resources.getString(R.string.imagegen_gallery_nothing_to_clear)
            }
            LumenToast.show(msg, ToastKind.Info)
        }
    }

    val rows = remember(records) { records.chunked(2) }

    ScaffoldPage(
        title = stringResource(R.string.image_gen_gallery_title),
        onBack = onBack,
        actions = {
            if (records.isNotEmpty()) {
                TopBarActionButton(
                    icon = MiuixIcons.Glass.Delete,
                    contentDescription = stringResource(R.string.imagegen_gallery_clear_all_desc),
                    onClick = { confirmClearAll = true },
                )
            }
        },
        overlay = {
            val backdrop = currentGlassOverlayBackdrop()
            GlassDialog(
                show = confirmClearAll,
                title = stringResource(R.string.imagegen_gallery_clear_title),
                summary = pluralStringResource(
                    R.plurals.imagegen_gallery_clear_message,
                    records.size,
                    records.size,
                    formatImageStorageSize(totalBytes),
                ),
                backdrop = backdrop,
                onDismissRequest = { confirmClearAll = false },
            ) {
                LumenDialogActions(
                    cancelText = stringResource(R.string.action_cancel),
                    confirmText = stringResource(R.string.imagegen_action_clear),
                    destructive = true,
                    onCancel = { confirmClearAll = false },
                    onConfirm = clearAll,
                )
            }
            val activeDelete = pendingDelete ?: retainedDelete
            GlassDialog(
                show = pendingDelete != null,
                title = stringResource(R.string.imagegen_gallery_delete_title),
                summary = stringResource(R.string.imagegen_gallery_delete_message),
                backdrop = backdrop,
                onDismissRequest = { pendingDelete = null },
                onDismissFinished = { if (pendingDelete == null) retainedDelete = null },
            ) {
                LumenDialogActions(
                    cancelText = stringResource(R.string.action_cancel),
                    confirmText = stringResource(R.string.action_delete),
                    destructive = true,
                    confirmEnabled = activeDelete != null,
                    onCancel = { pendingDelete = null },
                    onConfirm = { activeDelete?.let(deleteSingle) },
                )
            }
        },
    ) {
        when (imageGalleryPresentation(loading, loadFailure, records.size)) {
            ImageGalleryPresentation.LOADING -> item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(size = 24.dp)
                }
            }
            ImageGalleryPresentation.ERROR -> item(key = "error") {
                LumenEmptyCard(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = loadFailure.orEmpty(),
                    action = {
                        TextButton(
                            text = stringResource(R.string.action_retry),
                            onClick = ::reload,
                        )
                    },
                )
            }
            ImageGalleryPresentation.EMPTY -> item(key = "empty") {
                LumenEmptyCard(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = stringResource(R.string.imagegen_gallery_empty_title),
                    summary = stringResource(R.string.imagegen_gallery_empty_summary),
                )
            }
            ImageGalleryPresentation.CONTENT -> {
                item(key = "summary") {
                    Text(
                        text = pluralStringResource(
                            R.plurals.imagegen_gallery_header_summary,
                            records.size,
                            records.size,
                            formatImageStorageSize(totalBytes),
                        ),
                        style = LumenType.Footnote.copy(color = Lumen.colors.label2),
                        modifier = Modifier.padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X8),
                    )
                }
                items(rows.size, key = { idx -> rows[idx].first().id }) { rowIdx ->
                    val rowItems = rows[rowIdx]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
                        horizontalArrangement = Arrangement.spacedBy(LumenSpace.X12),
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            val globalIdx = rowIdx * 2 + colIdx
                            GalleryImageTile(
                                record = item,
                                index = globalIdx,
                                modifier = Modifier.weight(1f),
                                onBoundsChanged = { itemBounds[globalIdx] = it },
                                onClick = { openAt(globalIdx) },
                                onDelete = { pendingDelete = item },
                            )
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryImageTile(
    record: GeneratedImageRecord,
    index: Int,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Rect) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val previewer = LocalChatImagePreviewer.current
    val bitmap = rememberChatImageBitmap(record.filePath, maxDimensionPx = 560)
    val dateLabel = remember(record.createdAt) {
        SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(record.createdAt))
    }
    val colors = Lumen.colors

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(LumenRadius.M))
            .background(colors.surfaceSolid),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) onBoundsChanged(coords.boundsInWindow())
                }
                .graphicsLayer {
                    alpha = if (previewer?.isPresenting("image_gen_gallery", index) == true) 0f else 1f
                }
                .clickable(onClick = onClick),
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = record.prompt.ifBlank { stringResource(R.string.imagegen_generated_image_desc) },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(LumenSpace.X8)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                val deleteImageDesc = stringResource(R.string.imagegen_gallery_delete_image_desc)
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = deleteImageDesc,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            verticalArrangement = Arrangement.spacedBy(LumenSpace.X2),
        ) {
            Text(
                text = record.prompt.ifBlank { stringResource(R.string.imagegen_gallery_no_prompt) },
                style = LumenType.Subhead.copy(color = colors.label1),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    record.model.takeIf { it.isNotBlank() },
                    dateLabel,
                ).joinToString(" · "),
                style = LumenType.Caption.copy(color = colors.label2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
