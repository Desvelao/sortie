package app.sortie.ui.previews

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.sortie.R
import app.sortie.core.FileEntry
import app.sortie.media.AudioPlayback
import app.sortie.media.MediaPlayerEngine
import app.sortie.media.Metadata
import app.sortie.media.Pdf
import app.sortie.media.PdfPager
import app.sortie.media.Pictures
import app.sortie.media.SystemAudioFocus
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val TEXT_EXT = setOf(".txt", ".md", ".csv", ".json", ".xml", ".yaml", ".yml", ".log", ".ini", ".html", ".htm", ".srt", ".tsv", ".kt", ".py", ".sh")
private const val TEXT_LIMIT = 64 * 1024

/**
 * What the file looks like: a picture, its text, its audio tags, or its details. Every file can
 * also be handed to another app.
 */
@Composable
fun Preview(
    file: FileEntry,
    metadata: suspend (FileEntry) -> Map<String, String>,
    onOpenWith: (FileEntry) -> Unit,
    pdf: PdfPager,
    modifier: Modifier = Modifier,
) {
    val ext = file.ext
    val kind = when {
        ext == ".pdf" -> Kind.PDF
        Metadata.isImage(ext) || file.mime.startsWith("image/") -> Kind.PICTURE
        Metadata.isVideo(ext) -> Kind.VIDEO
        Metadata.isAudio(ext) -> Kind.AUDIO
        ext in TEXT_EXT || file.mime.startsWith("text/") -> Kind.TEXT
        else -> Kind.OTHER
    }
    androidx.compose.material3.Surface(modifier.fillMaxSize(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // "Open with" sits beside the name: the height of the card is for the file itself.
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(48.dp)) // keeps the name centred
            Text(
                file.name, Modifier.weight(1f).padding(vertical = 4.dp), style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { onOpenWith(file) }) { Icon(painterResource(R.drawable.ic_open_with), stringResource(R.string.open_with)) }
        }
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            when (kind) {
                Kind.PICTURE -> PictureBox(file, Modifier.weight(1f)) { Details(file, metadata) }
                Kind.PDF -> PdfBox(file, pdf, metadata, Modifier.weight(1f))
                Kind.TEXT -> TextBox(file, Modifier.weight(1f))
                Kind.VIDEO -> {
                    PictureBox(file, Modifier.weight(1f))
                    Details(file, metadata)
                }
                Kind.AUDIO -> AudioBox(file, metadata, Modifier.weight(1f))
                Kind.OTHER -> {
                    NoPicture(Modifier)
                    Details(file, metadata)
                }
            }
        }
    }
    }
}

private enum class Kind { PICTURE, PDF, TEXT, VIDEO, AUDIO, OTHER }

/** A loaded picture; [bitmap] is null when the file has none or it cannot be decoded. */
private class Loaded(val bitmap: ImageBitmap?)

@Composable
private fun loadPicture(file: FileEntry, maxPx: Int): Loaded? {
    val state = produceState<Loaded?>(null, file.path, file.size, file.modTimeMs) {
        value = withContext(Dispatchers.IO) { Loaded(Pictures.load(file, maxPx)?.asImageBitmap()) }
    }
    return state.value
}

/** The picture of [file], or an icon followed by [fallback] when it turns out to have none. */
@Composable
private fun ColumnScope.PictureBox(file: FileEntry, modifier: Modifier, fallback: @Composable () -> Unit = {}) {
    val loaded = loadPicture(file, 1600)
    val bmp = loaded?.bitmap
    if (bmp != null) {
        Image(bmp, file.name, modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
    } else {
        NoPicture(modifier)
        if (loaded != null) fallback()
    }
}

@Composable
private fun NoPicture(modifier: Modifier) {
    Icon(painterResource(R.drawable.ic_file), stringResource(R.string.no_preview), modifier.size(96.dp).padding(16.dp))
}

/** One page of a PDF with controls to browse it; the file details when it cannot be opened. */
@Composable
private fun ColumnScope.PdfBox(file: FileEntry, pager: PdfPager, metadata: suspend (FileEntry) -> Map<String, String>, modifier: Modifier) {
    // The previous page stays on screen until the wanted one has been drawn.
    val shown by produceState<Loaded?>(null, file.path, file.size, file.modTimeMs, pager.page) {
        val result = withContext(Dispatchers.IO) { Pdf.page(file.path, pager.page, 1600) }
        if (result != null) pager.opened(result.count)
        value = Loaded(result?.bitmap?.asImageBitmap())
    }
    var zoomed by remember(file.path) { mutableStateOf(false) }
    val bmp = shown?.bitmap
    if (bmp != null) {
        val label = stringResource(R.string.zoom_page)
        Image(bmp, file.name, modifier.fillMaxWidth().clickable(onClickLabel = label) { zoomed = true }, contentScale = ContentScale.Fit)
    } else {
        NoPicture(modifier)
        if (shown != null && pager.count == 0) Details(file, metadata)
    }
    if (pager.count > 0) {
        PageControls(pager) {
            IconButton(onClick = { zoomed = true }) { Icon(painterResource(R.drawable.ic_zoom), stringResource(R.string.zoom_page)) }
        }
    }
    if (zoomed) PdfZoomDialog(file, pager) { zoomed = false }
}

/** The page number between the buttons that change it, followed by [extra] controls. */
@Composable
fun PageControls(pager: PdfPager, extra: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { pager.turn(-1) }, enabled = pager.hasPrevious) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_page))
        }
        Text(stringResource(R.string.page_of, pager.page + 1, pager.count), style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = { pager.turn(1) }, enabled = pager.hasNext) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_page))
        }
        extra()
    }
}

@Composable
private fun TextBox(file: FileEntry, modifier: Modifier) {
    val text by produceState("", file.path, file.modTimeMs) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                File(file.path).inputStream().use { s ->
                    val buf = ByteArray(TEXT_LIMIT)
                    var n = 0
                    while (n < buf.size) {
                        val r = s.read(buf, n, buf.size - n)
                        if (r <= 0) break
                        n += r
                    }
                    String(buf, 0, n, Charsets.UTF_8)
                }
            }.getOrDefault("")
        }
    }
    Text(
        text,
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Metadata shown first, in this order; the rest follows alphabetically. */
private val DETAIL_ORDER = listOf("title", "artist", "album")

@Composable
private fun Details(file: FileEntry, metadata: suspend (FileEntry) -> Map<String, String>, modifier: Modifier = Modifier) {
    val fields by produceState<Map<String, String>>(emptyMap(), file.path, file.modTimeMs) { value = metadata(file) }
    val ordered = fields.entries.sortedWith(
        compareBy({ DETAIL_ORDER.indexOf(it.key).let { i -> if (i < 0) DETAIL_ORDER.size else i } }, { it.key }),
    )
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((k, v) in ordered) Text("$k: $v", style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.file_size, android.text.format.Formatter.formatShortFileSize(LocalContext.current, file.size)), style = MaterialTheme.typography.bodySmall)
    }
}

/** The cover and the details, which scroll, above one row of player controls that is always visible. */
@Composable
private fun AudioBox(file: FileEntry, metadata: suspend (FileEntry) -> Map<String, String>, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val playback = remember(file.path, file.modTimeMs) {
        AudioPlayback(file.path, SystemAudioFocus(context)) { MediaPlayerEngine() }
    }
    DisposableEffect(playback) { onDispose { playback.release() } }
    // Paused whenever the app is not in front: another app, the chooser or the home screen.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { playback.pause() }
    val playing = playback.state == AudioPlayback.State.PLAYING
    LaunchedEffect(playback, playing) {
        while (playing) {
            playback.tick()
            delay(250)
        }
    }
    val cover = loadPicture(file, 600)?.bitmap
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (cover != null) {
                Image(cover, file.name, Modifier.padding(start = 16.dp).size(112.dp), contentScale = ContentScale.Fit)
            } else {
                NoPicture(Modifier.padding(start = 8.dp))
            }
            Details(file, metadata, Modifier.weight(1f).verticalScroll(rememberScrollState()))
        }
        if (playback.state == AudioPlayback.State.FAILED) {
            Text(stringResource(R.string.play_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            FilledIconButton(onClick = playback::toggle, enabled = playback.state != AudioPlayback.State.PREPARING, modifier = Modifier.size(48.dp)) {
                val label = stringResource(if (playing) R.string.pause else R.string.play)
                if (playing) Icon(painterResource(R.drawable.ic_pause), label) else Icon(Icons.Filled.PlayArrow, label)
            }
            if (playback.durationMs > 0) SeekBar(playback, Modifier.weight(1f).padding(start = 12.dp))
        }
    }
}

@Composable
private fun SeekBar(playback: AudioPlayback, modifier: Modifier) {
    var dragged by remember(playback) { mutableStateOf<Float?>(null) }
    val position = dragged ?: playback.positionMs.toFloat()
    val label = stringResource(R.string.playback_position)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Slider(
            value = position,
            onValueChange = { dragged = it },
            onValueChangeFinished = {
                dragged?.let { playback.seekTo(it.toInt()) }
                dragged = null
            },
            valueRange = 0f..playback.durationMs.toFloat(),
            // the default unplayed track hardly shows on the card
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
        Text(
            DateUtils.formatElapsedTime(position.toLong() / 1000) + " / " + DateUtils.formatElapsedTime(playback.durationMs / 1000L),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
