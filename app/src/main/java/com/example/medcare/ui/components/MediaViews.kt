package com.example.medcare.ui.components

import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.medcare.R
import com.example.medcare.data.MediaVault
import com.example.medcare.data.ReviewMedia
import java.io.File

private sealed interface PreviewState {
    data object Loading : PreviewState
    data object Missing : PreviewState
    data class Ready(val painter: Painter) : PreviewState
}

@Composable
private fun rememberPreview(media: ReviewMedia, vault: MediaVault?, maxSide: Int): PreviewState {
    if (media.ref == MediaVault.DEMO_XRAY) return PreviewState.Ready(painterResource(R.drawable.xray_chest))
    val state by produceState<PreviewState>(PreviewState.Loading, media.ref, vault) {
        value = vault?.preview(media, maxSide)
            ?.let { PreviewState.Ready(BitmapPainter(it.asImageBitmap())) } ?: PreviewState.Missing
    }
    return state
}

/** Chụm hai ngón để phóng to, chạm đúp để phóng to hoặc trở lại. */
@Composable
fun ZoomableBox(modifier: Modifier = Modifier, maxZoom: Float = 5f, content: @Composable BoxScope.() -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { tap ->
                    if (zoom > 1f) {
                        zoom = 1f
                        pan = Offset.Zero
                    } else {
                        zoom = 2.5f
                        pan = (Offset(size.width / 2f, size.height / 2f) - tap) * 1.5f
                    }
                })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, drag, change, _ ->
                    zoom = (zoom * change).coerceIn(1f, maxZoom)
                    val limitX = size.width * (zoom - 1f) / 2f
                    val limitY = size.height * (zoom - 1f) / 2f
                    pan = Offset((pan.x + drag.x).coerceIn(-limitX, limitX), (pan.y + drag.y).coerceIn(-limitY, limitY))
                }
            }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                },
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/** Ảnh thu nhỏ của một tệp đính kèm; bấm để xem lớn. */
@Composable
fun MediaThumbnail(media: ReviewMedia, vault: MediaVault?, modifier: Modifier = Modifier, title: String = "Tệp đính kèm") {
    var isOpen by remember(media.ref) { mutableStateOf(false) }
    val preview = rememberPreview(media, vault, 320)
    Box(
        modifier
            .size(84.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClickLabel = if (media.isVideo) "Phát video" else "Xem ảnh lớn") { isOpen = true },
        contentAlignment = Alignment.Center
    ) {
        when (preview) {
            PreviewState.Loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            PreviewState.Missing -> Icon(
                Icons.Default.BrokenImage, contentDescription = "Không tải được tệp",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            is PreviewState.Ready -> Image(
                preview.painter, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        if (media.isVideo) {
            Icon(Icons.Default.PlayCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
    if (isOpen) MediaViewerDialog(media, vault, title) { isOpen = false }
}

@Composable
fun MediaViewerDialog(media: ReviewMedia, vault: MediaVault?, title: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            if (media.isVideo) {
                VideoPlayer(media, vault, Modifier.fillMaxSize().padding(top = 56.dp))
            } else {
                when (val preview = rememberPreview(media, vault, 2048)) {
                    PreviewState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                    PreviewState.Missing -> ViewerMessage("Không tải được ảnh. Kiểm tra kết nối rồi mở lại.")
                    is PreviewState.Ready -> ZoomableBox(Modifier.fillMaxSize()) {
                        Image(preview.painter, contentDescription = title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            Text(
                title, color = Color.White, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.6f)).padding(start = 16.dp, top = 14.dp, end = 64.dp, bottom = 14.dp)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White)
            }
            if (!media.isVideo) {
                Text(
                    "Chụm hai ngón hoặc chạm đúp để phóng to", color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
                )
            }
        }
    }
}

@Composable
private fun BoxScope.ViewerMessage(text: String) {
    Text(text, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(32.dp))
}

@Composable
private fun VideoPlayer(media: ReviewMedia, vault: MediaVault?, modifier: Modifier) {
    var hasFailed by remember(media.ref) { mutableStateOf(false) }
    val file by produceState<File?>(null, media.ref) {
        value = vault?.open(media.ref)
        hasFailed = value == null
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val source = file
        when {
            hasFailed -> ViewerMessage("Không phát được video này.")
            source == null -> CircularProgressIndicator(color = Color.White)
            else -> AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        setMediaController(MediaController(context).also { it.setAnchorView(this) })
                        setOnErrorListener { _, _, _ -> hasFailed = true; true }
                        setOnPreparedListener { start() }
                        setVideoPath(source.path)
                    }
                },
                onRelease = { it.stopPlayback() }
            )
        }
    }
}

/** Phim X-quang của một kết quả, dùng chung cho bệnh nhân và bác sĩ. */
@Composable
fun ImagingPreview(imageRef: String, title: String, vault: MediaVault?, modifier: Modifier = Modifier) {
    var isOpen by remember(imageRef) { mutableStateOf(false) }
    val media = ReviewMedia(imageRef, "image/jpeg")
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(Color.Black)
                .clickable(onClickLabel = "Mở phim lớn") { isOpen = true },
            contentAlignment = Alignment.Center
        ) {
            when (val preview = rememberPreview(media, vault, 1024)) {
                PreviewState.Loading -> CircularProgressIndicator(Modifier.padding(48.dp), color = Color.White)
                PreviewState.Missing -> Text("Không tải được phim.", color = Color.White, modifier = Modifier.padding(48.dp))
                is PreviewState.Ready -> Image(
                    preview.painter, contentDescription = "Phim $title", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Text(
            if (imageRef == MediaVault.DEMO_XRAY) "Phim minh họa trong dữ liệu mẫu, không phải phim thật của bệnh nhân. Chạm để phóng to."
            else "Chạm để phóng to.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
    if (isOpen) MediaViewerDialog(media, vault, title) { isOpen = false }
}
