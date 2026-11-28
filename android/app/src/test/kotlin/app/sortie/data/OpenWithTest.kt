package app.sortie.data

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpenWithTest {
    @Test
    @Suppress("DEPRECATION")
    fun openWithAlwaysAsksAndGrantsReadOnlyAccess() {
        val uri = Uri.parse("content://app.files/shared/a.bin")
        val chooser = Storage.openWithIntent(uri, "")
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val view = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_VIEW, view.action)
        assertEquals(uri, view.data)
        assertEquals("*/*", view.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, view.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
    }
}
