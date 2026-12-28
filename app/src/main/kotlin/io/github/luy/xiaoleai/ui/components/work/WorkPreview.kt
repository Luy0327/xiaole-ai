package io.github.luy.xiaoleai.ui.components.work

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.WorkAsset
import io.github.luy.xiaoleai.data.model.WorkKind
import io.github.luy.xiaoleai.data.model.WorkVersion
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun WorkPreview(
    version: WorkVersion,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp, max = 520.dp)
            .verticalScroll(rememberScrollState())
            .background(MiuixTheme.colorScheme.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (version.text.isNotBlank()) {
            Text(
                text = version.text,
                style = MiuixTheme.textStyles.body1,
            )
        }
        version.assets.forEach { asset ->
            WorkAssetPreview(asset)
        }
        if (version.text.isBlank() && version.assets.isEmpty()) {
            Text(
                text = stringResource(
                    if (version.kind == WorkKind.SOURCE_PROJECT) {
                        R.string.maple_work_source_project_info
                    } else {
                        R.string.maple_work_no_preview
                    },
                ),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun WorkAssetPreview(asset: WorkAsset) {
    val path = asset.path.trim()
    when {
        asset.mimeType.startsWith("image/", ignoreCase = true) ||
            path.endsWith(".png", true) || path.endsWith(".jpg", true) || path.endsWith(".jpeg", true) ||
            path.endsWith(".webp", true) -> {
            val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
                value = withContext(Dispatchers.IO) {
                    runCatching { BitmapFactory.decodeFile(path.removePrefix("file://"))?.asImageBitmap() }.getOrNull()
                }
            }
            if (bitmap != null) {
                Image(bitmap = bitmap!!, contentDescription = asset.caption.ifBlank { null }, modifier = Modifier.fillMaxWidth())
            } else {
                WorkAssetUnavailable(asset)
            }
        }
        asset.mimeType.startsWith("video/", ignoreCase = true) ||
            path.endsWith(".mp4", true) || path.endsWith(".webm", true) || path.endsWith(".m4v", true) -> {
            val context = LocalContext.current
            AndroidView(
                factory = {
                    VideoView(context).apply {
                        setVideoURI(resolveUri(path))
                        setMediaController(MediaController(context).also { it.setAnchorView(this) })
                        setOnPreparedListener { player -> player.isLooping = false }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 420.dp),
            )
        }
        else -> WorkAssetUnavailable(asset)
    }
}

@Composable
private fun WorkAssetUnavailable(asset: WorkAsset) {
    Text(
        text = buildString {
            append(stringResource(R.string.maple_work_asset_unavailable))
            asset.caption.takeIf(String::isNotBlank)?.let { append("：").append(it) }
        },
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

private fun resolveUri(path: String): Uri = if (path.startsWith("content://") || path.startsWith("file://")) {
    Uri.parse(path)
} else {
    Uri.fromFile(File(path))
}
