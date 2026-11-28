package app.sortie.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** One page of a document with [count] pages; [bitmap] is null when this page cannot be drawn. */
class PdfPage(val bitmap: Bitmap?, val count: Int)

/** Draws PDF pages. Blocking: call off the main thread. */
object Pdf {
    /**
     * Page [index] (from 0, clamped to the document) of the file, no larger than about [maxPx] on its
     * long side, on white. Null when the document cannot be opened or has no pages.
     */
    fun page(path: String, index: Int, maxPx: Int): PdfPage? = try {
        ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                val count = r.pageCount
                if (count <= 0) null else PdfPage(draw(r, index.coerceIn(0, count - 1), maxPx), count)
            }
        }
    } catch (_: Throwable) {
        null // broken, protected by a password, or out of memory
    }

    private fun draw(r: PdfRenderer, index: Int, maxPx: Int): Bitmap? = try {
        r.openPage(index).use { page ->
            val scale = maxPx.toFloat() / maxOf(page.width, page.height)
            val bmp = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    } catch (_: Throwable) {
        null
    }
}

/** Which page of the previewed PDF is wanted. [count] is 0 until the document has been opened. */
class PdfPager {
    var page by mutableIntStateOf(0)
        private set
    var count by mutableIntStateOf(0)
        private set

    val hasPrevious: Boolean get() = page > 0
    val hasNext: Boolean get() = page < count - 1

    fun opened(pages: Int) {
        count = pages.coerceAtLeast(0)
        page = page.coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    /** Moves [delta] pages, staying within the document; false when no document is open. */
    fun turn(delta: Int): Boolean {
        if (count == 0) return false
        page = (page + delta).coerceIn(0, count - 1)
        return true
    }
}

/**
 * Magnification and position of a zoomed page. Offsets are the distance of the page centre from the
 * view centre, in pixels; the page can never be moved further than its own edge.
 */
class PageZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offsetX by mutableFloatStateOf(0f)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set

    /** Size of the view and of the page fitted in it; set before moving the page. */
    private var viewW = 0f
    private var viewH = 0f
    private var fitW = 0f
    private var fitH = 0f

    fun layout(viewWidth: Float, viewHeight: Float, pageWidth: Float, pageHeight: Float) {
        if (viewWidth <= 0 || viewHeight <= 0 || pageWidth <= 0 || pageHeight <= 0) return
        val fit = minOf(viewWidth / pageWidth, viewHeight / pageHeight)
        viewW = viewWidth
        viewH = viewHeight
        fitW = pageWidth * fit
        fitH = pageHeight * fit
        move(offsetX, offsetY)
    }

    /**
     * A gesture: magnify by [factor] keeping the point ([focusX], [focusY]), relative to the view
     * centre, in place, then drag by ([panX], [panY]).
     */
    fun gesture(factor: Float, focusX: Float = 0f, focusY: Float = 0f, panX: Float = 0f, panY: Float = 0f) {
        val old = scale
        scale = (scale * factor).coerceIn(1f, MAX)
        val k = scale / old
        move(focusX + (offsetX - focusX) * k + panX, focusY + (offsetY - focusY) * k + panY)
    }

    fun reset() {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
    }

    /** Shows the top of the page, keeping the magnification (used on a new page). */
    fun toTop() = move(offsetX, Float.MAX_VALUE)

    private fun move(x: Float, y: Float) {
        val maxX = ((fitW * scale - viewW) / 2).coerceAtLeast(0f)
        val maxY = ((fitH * scale - viewH) / 2).coerceAtLeast(0f)
        offsetX = x.coerceIn(-maxX, maxX)
        offsetY = y.coerceIn(-maxY, maxY)
    }

    companion object {
        const val MAX = 6f
    }
}
