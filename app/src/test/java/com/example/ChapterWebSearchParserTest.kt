package com.example

import com.example.data.remote.ChapterWebSearchDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterWebSearchParserTest {

  @Test
  fun `extractChaptersFromWikipediaHtml extracts list under Capitulos section`() {
    val html =
      """
      <div class="mw-parser-output">
        <div class="mw-heading mw-heading2"><h2>Argumento</h2></div>
        <p>Resumen de la novela.</p>
        <div class="mw-heading mw-heading2"><h2>Capítulos</h2></div>
        <ol>
          <li>El niño que vivió[1]</li>
          <li>El vidrio que se desvaneció</li>
          <li>Las cartas de nadie[nota 2]</li>
        </ol>
        <div class="mw-heading mw-heading2"><h2>Referencias</h2></div>
        <ul><li>Referencia 1</li></ul>
      </div>
      """.trimIndent()

    val chapters = ChapterWebSearchDataSource.extractChaptersFromWikipediaHtml(html)
    assertEquals(
      listOf("El niño que vivió", "El vidrio que se desvaneció", "Las cartas de nadie"),
      chapters,
    )
  }

  @Test
  fun `extractChaptersFromWikipediaHtml extracts wikitable chapter listings`() {
    val html =
      """
      <div class="mw-parser-output">
        <h2>Estructura</h2>
        <table class="wikitable">
          <tr><th>N.º</th><th>Título</th><th>Páginas</th></tr>
          <tr><td>1</td><td>Dune</td><td>1-200</td></tr>
          <tr><td>2</td><td>Muad'Dib</td><td>201-400</td></tr>
          <tr><td>3</td><td>El Profeta</td><td>401-550</td></tr>
        </table>
      </div>
      """.trimIndent()

    val chapters = ChapterWebSearchDataSource.extractChaptersFromWikipediaHtml(html)
    assertEquals(listOf("1. Dune", "2. Muad'Dib", "3. El Profeta"), chapters)
  }

  @Test
  fun `extractChaptersFromWikisourceHtml extracts subpage chapter links`() {
    val html =
      """
      <div class="mw-parser-output">
        <ul>
          <li><a href="/wiki/Don_Quijote/Primera_parte/Cap%C3%ADtulo_I" title="Don Quijote/Primera parte/Capítulo I">Capítulo I: Que trata de la condición</a></li>
          <li><a href="/wiki/Don_Quijote/Primera_parte/Cap%C3%ADtulo_II" title="Don Quijote/Primera parte/Capítulo II">Capítulo II: Que trata de la primera salida</a></li>
        </ul>
      </div>
      """.trimIndent()

    val chapters =
      ChapterWebSearchDataSource.extractChaptersFromWikisourceHtml(html, "Don Quijote")
    assertEquals(2, chapters.size)
    assertTrue(chapters[0].startsWith("Capítulo I"))
    assertTrue(chapters[1].startsWith("Capítulo II"))
  }

  @Test
  fun `extractChaptersFromTextBlock parses numbered chapter descriptions`() {
    val text =
      """
      Contenido del libro:
      1. Introducción a la astronomía
      2. El sistema solar
      3. Galaxias lejanas
      """.trimIndent()

    val chapters = ChapterWebSearchDataSource.extractChaptersFromTextBlock(text)
    assertEquals(
      listOf("1. Introducción a la astronomía", "2. El sistema solar", "3. Galaxias lejanas"),
      chapters,
    )
  }

  @Test
  fun `isRelevantPageTitle matches Spanish and English titles accurately`() {
    assertTrue(ChapterWebSearchDataSource.isRelevantPageTitle("Cien años de soledad", "Cien anos de soledad"))
    assertTrue(ChapterWebSearchDataSource.isRelevantPageTitle("El hobbit (novela)", "El hobbit"))
    assertFalse(ChapterWebSearchDataSource.isRelevantPageTitle("Historia de Francia", "El hobbit"))
  }
}
