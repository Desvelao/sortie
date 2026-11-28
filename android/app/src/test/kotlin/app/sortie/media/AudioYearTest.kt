package app.sortie.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioYearTest {
    @Test
    fun theYearComesFromTheTags() {
        assertEquals(1965, Metadata.audioYear("1965", null))
        assertEquals(2020, Metadata.audioYear(null, "2020-05-01"))
        assertEquals(1904, Metadata.audioYear("1904", "19040101T000000.000Z"))
        assertEquals(2024, Metadata.audioYear(" 2024 ", "19040101T000000.000Z"))
    }

    @Test
    fun theContainerCreationTimeIsNotAReleaseYear() {
        assertNull(Metadata.audioYear(null, "19040101T000000.000Z"))
        assertNull(Metadata.audioYear(null, "20231105T101500.000Z"))
        assertNull(Metadata.audioYear(null, null))
        assertNull(Metadata.audioYear("0", "unknown"))
    }
}
