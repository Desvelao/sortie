package app.sortie.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPagerTest {
    @Test
    fun nothingTurnsBeforeTheDocumentIsOpen() {
        val p = PdfPager()
        assertFalse(p.turn(1))
        assertEquals(0, p.page)
        assertFalse(p.hasNext || p.hasPrevious)
    }

    @Test
    fun turningStaysInsideTheDocument() {
        val p = PdfPager()
        p.opened(3)
        assertTrue(p.hasNext && !p.hasPrevious)
        p.turn(-1)
        assertEquals(0, p.page)
        p.turn(1)
        p.turn(1)
        p.turn(1)
        assertEquals(2, p.page)
        assertTrue(p.hasPrevious && !p.hasNext)
    }

    @Test
    fun aShorterDocumentClampsThePage() {
        val p = PdfPager()
        p.opened(5)
        p.turn(4)
        p.opened(2)
        assertEquals(1, p.page)
    }
}
