package app.sortie.ui.previews

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.sortie.R
import app.sortie.core.FileEntry
import app.sortie.media.PageZoom
import app.sortie.media.Pdf
import app.sortie.media.PdfPager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Larger than the inline preview, so text stays sharp when zoomed. */
private const val ZOOM_PIXELS = 3000
private const val ZOOM_STEP = 1.5f

/**
 * A full-screen page: pinch or double-tap to zoom, drag to move, arrows to change page. With a
 * keyboard, Page Up/Down change page and Ctrl+Up/Down zoom.
 */
@Composable
fun PdfZoomDialog(file: FileEntry, pager: PdfPager, onDismiss: () -> Unit) {
    val zoom = remember { PageZoom() }
    var view by remember { mutableStateOf(IntSize.Zero) }
    val bitmap by produceState<ImageBitmap?>(null, file.path, file.modTimeMs, pager.page) {
        value = null // never show one page under the number of another
        value = withContext(Dispatchers.IO) { Pdf.page(file.path, pager.page, ZOOM_PIXELS)?.bitmap?.asImageBitmap() }
    }
    LaunchedEffect(bitmap, view) {
        bitmap?.let { zoom.layout(view.width.toFloat(), view.height.toFloat(), it.width.toFloat(), it.height.toFloat()) }
    }
    LaunchedEffect(pager.page) { zoom.toTop() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(
                Modifier.focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        e.key == Key.PageUp -> pager.turn(-1)
                        e.key == Key.PageDown -> pager.turn(1)
                        e.isCtrlPressed && e.key == Key.DirectionUp -> true.also { zoom.gesture(ZOOM_STEP) }
                        e.isCtrlPressed && e.key == Key.DirectionDown -> true.also { zoom.gesture(1 / ZOOM_STEP) }
                        else -> false
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { view = it }
                        .pointerInput(zoom) {
                            detectTransformGestures { centroid, pan, factor, _ ->
                                zoom.gesture(factor, centroid.x - size.width / 2f, centroid.y - size.height / 2f, pan.x, pan.y)
                            }
                        }
                        .pointerInput(zoom) {
                            detectTapGestures(onDoubleTap = { at ->
                                if (zoom.scale > 1f) zoom.reset() else zoom.gesture(3f, at.x - size.width / 2f, at.y - size.height / 2f)
                            })
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val page = bitmap
                    if (page == null) {
                        CircularProgressIndicator()
                    } else {
                        Image(
                            page, file.name,
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoom.scale
                                scaleY = zoom.scale
                                translationX = zoom.offsetX
                                translationY = zoom.offsetY
                            },
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
                PageControls(pager)
            }
        }
    }
}
