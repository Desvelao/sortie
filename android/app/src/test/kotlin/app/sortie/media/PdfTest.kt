package app.sortie.media

import java.io.File
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric has no real PDF engine, so only the failure paths can be checked here.
@RunWith(RobolectricTestRunner::class)
class PdfTest {
    @get:Rule
    val dir = TemporaryFolder()

    @Test
    fun unreadableDocumentsGiveNoPageInsteadOfThrowing() {
        assertNull(Pdf.page(File(dir.root, "gone.pdf").path, 0, 100))
        assertNull(Pdf.page(dir.newFile("empty.pdf").path, 0, 100))
        assertNull(Pdf.page(dir.newFile("garbage.pdf").apply { writeText("not a pdf") }.path, 0, 100))
    }
}
