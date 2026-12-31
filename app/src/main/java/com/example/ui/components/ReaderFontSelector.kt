package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ReaderFontFamily

private val ReaderLiterataFontFamily = FontFamily(Font(R.font.literata, FontWeight.Normal))
private val ReaderLoraFontFamily = FontFamily(Font(R.font.lora, FontWeight.Normal))
private val ReaderMerriweatherFontFamily = FontFamily(Font(R.font.merriweather, FontWeight.Normal))
private val ReaderInterFontFamily = FontFamily(Font(R.font.inter, FontWeight.Normal))
private val ReaderJetBrainsMonoFontFamily =
  FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))

fun ReaderFontFamily.toComposeFontFamily(): FontFamily =
  when (this) {
    ReaderFontFamily.LITERATA -> ReaderLiterataFontFamily
    ReaderFontFamily.SERIF -> ReaderLoraFontFamily
    ReaderFontFamily.LITERARY -> ReaderMerriweatherFontFamily
    ReaderFontFamily.SANS_SERIF -> ReaderInterFontFamily
    ReaderFontFamily.MONO -> ReaderJetBrainsMonoFontFamily
    ReaderFontFamily.PUBLISHER -> FontFamily.Default
  }

fun readBundledReaderFontBytes(context: Context, fontFileName: String): ByteArray? {
  val resId =
    when (fontFileName.lowercase()) {
      "literata.ttf" -> R.font.literata
      "lora.ttf" -> R.font.lora
      "merriweather.ttf" -> R.font.merriweather
      "inter.ttf" -> R.font.inter
      "jetbrains_mono.ttf" -> R.font.jetbrains_mono
      else -> return null
    }
  return runCatching { context.resources.openRawResource(resId).use { it.readBytes() } }.getOrNull()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderFontFamilySelector(
  selected: ReaderFontFamily,
  onSelect: (ReaderFontFamily) -> Unit,
  tagPrefix: String,
  modifier: Modifier = Modifier,
) {
  FlowRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    ReaderFontFamily.entries.forEach { family ->
      val label =
        when (family) {
          ReaderFontFamily.LITERATA -> stringResource(R.string.reader_font_literata)
          ReaderFontFamily.SERIF -> stringResource(R.string.reader_font_serif)
          ReaderFontFamily.LITERARY -> stringResource(R.string.reader_font_literary)
          ReaderFontFamily.SANS_SERIF -> stringResource(R.string.reader_font_sans)
          ReaderFontFamily.MONO -> stringResource(R.string.reader_font_mono)
          ReaderFontFamily.PUBLISHER -> stringResource(R.string.reader_font_publisher)
        }
      FilterChip(
        selected = selected == family,
        onClick = { onSelect(family) },
        label = {
          Text(
            text = label,
            fontFamily = family.toComposeFontFamily(),
          )
        },
        shape = RoundedCornerShape(50),
        modifier = Modifier.testTag("${tagPrefix}_font_${family.key}"),
      )
    }
  }
}
