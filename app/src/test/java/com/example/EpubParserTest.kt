package com.example

import com.example.data.epub.EpubDrmProtectedException
import com.example.data.epub.EpubParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EpubParserTest {

  @Test
  fun `parseMetadata extracts TOC order href anchor and spineIndex from EPUB 2`() {
    val epubBytes = buildMinimalEpub()
    val parser = EpubParser()

    val metadata = parser.parseMetadata(ByteArrayInputStream(epubBytes))

    assertTrue(metadata.hasToc)
    assertEquals("Libro de Prueba", metadata.title)
    assertEquals(2, metadata.spineItems.size)
    assertEquals(3, metadata.tocEntries.size)

    val ch1 = metadata.tocEntries[0]
    assertEquals(1, ch1.order)
    assertEquals("Capítulo 1", ch1.title)
    assertEquals("Text/ch1.xhtml", ch1.href)
    assertNull(ch1.anchor)
    assertEquals(0, ch1.spineIndex)

    val sec1b = metadata.tocEntries[1]
    assertEquals(2, sec1b.order)
    assertEquals("Sección 1.2", sec1b.title)
    assertEquals("Text/ch1.xhtml", sec1b.href)
    assertEquals("sec2", sec1b.anchor)
    assertEquals(0, sec1b.spineIndex)

    val ch2 = metadata.tocEntries[2]
    assertEquals(3, ch2.order)
    assertEquals("Capítulo 2", ch2.title)
    assertEquals("Text/ch2.xhtml", ch2.href)
    assertEquals("top", ch2.anchor)
    assertEquals(1, ch2.spineIndex)
  }

  @Test
  fun `parseMetadata parses pure EPUB 3 nav without NCX and reads spine HTML lazily`() {
    val epubBytes = buildEpub3NavOnlyWithBomAndSpaces()
    val tempFile = File.createTempFile("epub3_test_", ".epub")
    try {
      tempFile.writeBytes(epubBytes)
      val parser = EpubParser()
      val parsed = parser.loadFullBook(tempFile)
      val metadata = parsed.metadata

      assertTrue(metadata.hasToc)
      assertEquals("Crónica EPUB 3", metadata.title)
      assertEquals("Autora Tres", metadata.author)
      assertEquals(2, metadata.spineItems.size)
      assertEquals(2, metadata.tocEntries.size)
      assertEquals("Prólogo", metadata.tocEntries[0].title)
      assertEquals(0, metadata.tocEntries[0].spineIndex)
      assertEquals("Capítulo Uno", metadata.tocEntries[1].title)
      assertEquals("inicio", metadata.tocEntries[1].anchor)
      assertEquals(1, metadata.tocEntries[1].spineIndex)

      val html = parsed.readSpineHtml(1)
      assertTrue(html.contains("Texto del capítulo uno"))
    } finally {
      tempFile.delete()
    }
  }

  @Test
  fun `parseMetadata throws EpubDrmProtectedException when Adobe DRM encryption xml is present`() {
    val epubBytes = buildDrmProtectedEpub()
    val parser = EpubParser()
    try {
      parser.parseMetadata(ByteArrayInputStream(epubBytes))
      fail("Expected EpubDrmProtectedException")
    } catch (_: EpubDrmProtectedException) {
      // Expected
    }
  }

  private fun buildMinimalEpub(): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      fun addEntry(name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
      }

      addEntry("mimetype", "application/epub+zip")
      addEntry(
        "META-INF/container.xml",
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
        """.trimIndent(),
      )
      addEntry(
        "OEBPS/content.opf",
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="uid">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>Libro de Prueba</dc:title>
            <dc:creator>Autor Ejemplo</dc:creator>
            <dc:language>es</dc:language>
            <dc:identifier id="uid">urn:uuid:12345</dc:identifier>
          </metadata>
          <manifest>
            <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
            <item id="ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
            <item id="ch2" href="Text/ch2.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine toc="ncx">
            <itemref idref="ch1"/>
            <itemref idref="ch2"/>
          </spine>
        </package>
        """.trimIndent(),
      )
      addEntry(
        "OEBPS/toc.ncx",
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
          <head><meta name="dtb:uid" content="urn:uuid:12345"/></head>
          <docTitle><text>Libro de Prueba</text></docTitle>
          <navMap>
            <navPoint id="np1" playOrder="1">
              <navLabel><text>Capítulo 1</text></navLabel>
              <content src="Text/ch1.xhtml"/>
              <navPoint id="np1b" playOrder="2">
                <navLabel><text>Sección 1.2</text></navLabel>
                <content src="Text/ch1.xhtml#sec2"/>
              </navPoint>
            </navPoint>
            <navPoint id="np2" playOrder="3">
              <navLabel><text>Capítulo 2</text></navLabel>
              <content src="Text/ch2.xhtml#top"/>
            </navPoint>
          </navMap>
        </ncx>
        """.trimIndent(),
      )
      addEntry(
        "OEBPS/Text/ch1.xhtml",
        "<html><body><h1>Capítulo 1</h1><p id=\"sec2\">Contenido 1.2</p></body></html>",
      )
      addEntry(
        "OEBPS/Text/ch2.xhtml",
        "<html><body><h1 id=\"top\">Capítulo 2</h1><p>Fin</p></body></html>",
      )
    }
    return baos.toByteArray()
  }

  private fun buildEpub3NavOnlyWithBomAndSpaces(): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      fun addEntry(name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
      }

      addEntry("mimetype", "application/epub+zip")
      addEntry(
        "META-INF/container.xml",
        "\uFEFF" +
          """
          <?xml version="1.0" encoding="UTF-8"?>
          <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
            <rootfiles>
              <rootfile full-path="EPUB/package.opf" media-type="application/oebps-package+xml"/>
            </rootfiles>
          </container>
          """.trimIndent(),
      )
      addEntry(
        "EPUB/package.opf",
        "\uFEFF" +
          """
          <?xml version="1.0" encoding="UTF-8"?>
          <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
            <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
              <dc:title>Crónica EPUB 3</dc:title>
              <dc:creator>Autora Tres</dc:creator>
            </metadata>
            <manifest>
              <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
              <item id="p1" href="text/prologo%20uno.xhtml" media-type="application/xhtml+xml"/>
              <item id="c1" href="text/cap+1.xhtml" media-type="application/xhtml+xml"/>
            </manifest>
            <spine>
              <itemref idref="p1"/>
              <itemref idref="c1"/>
            </spine>
          </package>
          """.trimIndent(),
      )
      addEntry(
        "EPUB/nav.xhtml",
        """
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
          <body>
            <nav epub:type="toc">
              <ol>
                <li><a href="text/prologo%20uno.xhtml">Prólogo</a></li>
                <li><a href="text/cap+1.xhtml#inicio">Capítulo Uno</a></li>
              </ol>
            </nav>
          </body>
        </html>
        """.trimIndent(),
      )
      addEntry(
        "EPUB/text/prologo uno.xhtml",
        "<html><body><h1>Prólogo</h1><p>Inicio</p></body></html>",
      )
      addEntry(
        "EPUB/text/cap+1.xhtml",
        "<html><body><h1 id=\"inicio\">Capítulo Uno</h1><p>Texto del capítulo uno</p></body></html>",
      )
    }
    return baos.toByteArray()
  }

  private fun buildDrmProtectedEpub(): ByteArray {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      fun addEntry(name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
      }
      addEntry("mimetype", "application/epub+zip")
      addEntry(
        "META-INF/encryption.xml",
        """
        <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
                    xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
          <enc:EncryptedData>
            <enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
          </enc:EncryptedData>
        </encryption>
        """.trimIndent(),
      )
    }
    return baos.toByteArray()
  }
}
