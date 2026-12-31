package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.ui.reader.EpubHtmlRenderer
import com.example.ui.reader.resolveEpubWebResource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `resolveEpubWebResource serves virtual doc html relative css and entry images`() {
    val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
    val docHtmlBytes = "<html><body><p>Cap</p></body></html>".toByteArray(Charsets.UTF_8)
    val cssBytes = "body { line-height: 1.5; }".toByteArray(Charsets.UTF_8)

    val docUri = Uri.parse(EpubHtmlRenderer.buildDocumentUrl(3, "OEBPS/Text/cap1.xhtml"))
    val docResp =
      resolveEpubWebResource(
        scheme = docUri.scheme,
        host = docUri.host,
        encodedPath = docUri.encodedPath,
        readResource = { null },
        readDocument = { gen, path ->
          if (gen == 3 && path == "OEBPS/Text/cap1.xhtml") docHtmlBytes else null
        },
      )
    assertNotNull(docResp)
    assertEquals("text/html", docResp?.mimeType)
    assertEquals(200, docResp?.statusCode)
    assertTrue(docResp!!.data.readBytes().contentEquals(docHtmlBytes))

    val relCssUri = Uri.parse("https://${EpubHtmlRenderer.VIRTUAL_HOST}/${EpubHtmlRenderer.VIRTUAL_DOC_PREFIX}3/OEBPS/Styles/book.css")
    val cssResp =
      resolveEpubWebResource(
        scheme = relCssUri.scheme,
        host = relCssUri.host,
        encodedPath = relCssUri.encodedPath,
        readResource = { path -> if (path == "OEBPS/Styles/book.css") cssBytes else null },
        readDocument = { _, _ -> null },
      )
    assertEquals("text/css", cssResp?.mimeType)
    assertEquals(200, cssResp?.statusCode)

    val imgUri = Uri.parse(EpubHtmlRenderer.buildEntryAssetUrl("OEBPS/Images/cover 1.bin"))
    val imgResp =
      resolveEpubWebResource(
        scheme = imgUri.scheme,
        host = imgUri.host,
        encodedPath = imgUri.encodedPath,
        readResource = { path -> if (path == "OEBPS/Images/cover 1.bin") jpegBytes else null },
      )
    assertEquals("image/jpeg", imgResp?.mimeType)
    assertEquals(200, imgResp?.statusCode)
    assertTrue(imgResp!!.data.readBytes().contentEquals(jpegBytes))
  }
}
