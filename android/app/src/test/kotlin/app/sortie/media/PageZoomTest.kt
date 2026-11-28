package app.sortie.media

import org.junit.Assert.assertEquals
import org.junit.Test

class PageZoomTest {
    // a 100×200 page in a 400×400 view fits as 200×400
    private val zoom = PageZoom().apply { layout(400f, 400f, 100f, 200f) }

    @Test
    fun aFittedPageDoesNotMove() {
        zoom.gesture(1f, panX = 50f, panY = 50f)
        assertEquals(0f, zoom.offsetX, 0.001f)
        assertEquals(0f, zoom.offsetY, 0.001f)
    }

    @Test
    fun scaleAndPositionAreLimited() {
        zoom.gesture(100f)
        assertEquals(PageZoom.MAX, zoom.scale, 0.001f)
        zoom.gesture(1f, panX = 10_000f, panY = -10_000f)
        assertEquals((200f * 6 - 400) / 2, zoom.offsetX, 0.001f)
        assertEquals(-(400f * 6 - 400) / 2, zoom.offsetY, 0.001f)
        zoom.gesture(0.001f)
        assertEquals(1f, zoom.scale, 0.001f)
        assertEquals(0f, zoom.offsetX, 0.001f)
        assertEquals(0f, zoom.offsetY, 0.001f)
    }

    @Test
    fun thePointUnderTheFingersStaysPut() {
        zoom.gesture(4f, focusX = 50f, focusY = 50f)
        assertEquals(-150f, zoom.offsetX, 0.001f)
        assertEquals(-150f, zoom.offsetY, 0.001f)
    }

    @Test
    fun aNewPageStartsAtTheTopAndResetFits() {
        zoom.gesture(2f)
        zoom.toTop()
        assertEquals(2f, zoom.scale, 0.001f)
        assertEquals(200f, zoom.offsetY, 0.001f)
        zoom.reset()
        assertEquals(1f, zoom.scale, 0.001f)
        assertEquals(0f, zoom.offsetY, 0.001f)
    }
}
