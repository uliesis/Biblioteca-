package com.example.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatLineSpacing
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.ReaderFontFamily
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTextAlign
import com.example.domain.model.ReaderTheme
import com.example.ui.components.toComposeFontFamily
import com.example.ui.theme.LocalEInkMode
import kotlin.math.roundToInt

/**
 * Play Books–style floating "Aa" appearance popover anchored below the reader top bar,
 * organized into two tabs: "Texto" (typography, size %, line-height %, alignment, margins)
 * and "Iluminación" (screen brightness, page color theme, paged/scroll navigation, spread, screen-on).
 */
@Composable
fun ReaderAppearancePopover(
  current: ReaderSettings,
  onPreviewChange: (ReaderSettings) -> Unit,
  onSaveBook: (ReaderSettings) -> Unit,
  onSaveGlobal: (ReaderSettings) -> Unit,
  modifier: Modifier = Modifier,
) {
  val eInkMode = LocalEInkMode.current
  var selectedTab by remember { mutableIntStateOf(0) } // 0 = Texto, 1 = Iluminación
  var alignDropdownExpanded by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = if (eInkMode) 0.dp else 6.dp,
    shadowElevation = if (eInkMode) 0.dp else 10.dp,
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (eInkMode) MaterialTheme.colorScheme.outline
          else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
      ),
    modifier = modifier.widthIn(max = 336.dp).fillMaxWidth().testTag("reader_aa_popover"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      PrimaryTabRow(
        selectedTabIndex = selectedTab,
        containerColor = MaterialTheme.colorScheme.surface,
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text(stringResource(R.string.reader_tab_text), fontWeight = FontWeight.Medium) },
          modifier = Modifier.testTag("reader_aa_tab_text"),
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = {
            Text(stringResource(R.string.reader_tab_lighting), fontWeight = FontWeight.Medium)
          },
          modifier = Modifier.testTag("reader_aa_tab_lighting"),
        )
      }

      Column(
        modifier =
          Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        if (selectedTab == 0) {
          // 1. Circular Play Books–style font family buttons ("A" in each font)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            val fontOrder =
              listOf(
                ReaderFontFamily.LITERATA to R.string.reader_font_short_literata,
                ReaderFontFamily.PUBLISHER to R.string.reader_font_short_original,
                ReaderFontFamily.SANS_SERIF to R.string.reader_font_short_sans,
                ReaderFontFamily.SERIF to R.string.reader_font_short_lora,
                ReaderFontFamily.LITERARY to R.string.reader_font_short_merriweather,
                ReaderFontFamily.MONO to R.string.reader_font_short_mono,
              )
            fontOrder.forEach { (family, shortLabelRes) ->
              val isSelected = current.fontFamily == family
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                  Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.RadioButton) {
                      onPreviewChange(current.copy(fontFamily = family))
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .testTag("reader_font_${family.key}"),
              ) {
                Box(
                  modifier =
                    Modifier.size(48.dp)
                      .clip(CircleShape)
                      .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                      )
                      .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color =
                          if (isSelected) MaterialTheme.colorScheme.primary
                          else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = "A",
                    fontSize = 20.sp,
                    fontFamily = family.toComposeFontFamily(),
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color =
                      if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                      else MaterialTheme.colorScheme.onSurface,
                  )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                  text = stringResource(shortLabelRes),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                  color =
                    if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                )
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

          // 2. Font size stepper (-  100%  +)
          val fontSizePercent = ((current.fontSizeSp / 18f) * 100f).roundToInt()
          StepperRow(
            icon = {
              Icon(
                Icons.Outlined.FormatSize,
                contentDescription = stringResource(R.string.reader_font_size),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            },
            valueText = "$fontSizePercent%",
            canDecrease = current.fontSizeSp > 13f,
            canIncrease = current.fontSizeSp < 28f,
            onDecrease = {
              onPreviewChange(current.copy(fontSizeSp = (current.fontSizeSp - 1.5f).coerceAtLeast(13f)))
            },
            onIncrease = {
              onPreviewChange(current.copy(fontSizeSp = (current.fontSizeSp + 1.5f).coerceAtMost(28f)))
            },
            tagPrefix = "reader_fontsize",
          )

          // 3. Line height stepper (-  100%  +)
          val lineHeightPercent = ((current.lineHeight / 1.5f) * 100f).roundToInt()
          StepperRow(
            icon = {
              Icon(
                Icons.Filled.FormatLineSpacing,
                contentDescription = stringResource(R.string.reader_line_height),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            },
            valueText = "$lineHeightPercent%",
            canDecrease = current.lineHeight > 1.25f,
            canIncrease = current.lineHeight < 2.2f,
            onDecrease = {
              val next = ((current.lineHeight - 0.1f) * 100f).roundToInt() / 100f
              onPreviewChange(current.copy(lineHeight = next.coerceAtLeast(1.2f)))
            },
            onIncrease = {
              val next = ((current.lineHeight + 0.1f) * 100f).roundToInt() / 100f
              onPreviewChange(current.copy(lineHeight = next.coerceAtMost(2.2f)))
            },
            tagPrefix = "reader_lineheight",
          )

          // 4. Text alignment dropdown (Predeterminado / Justificado / Izquierda)
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector =
                  if (current.textAlign == ReaderTextAlign.LEFT) Icons.AutoMirrored.Filled.FormatAlignLeft
                  else Icons.Filled.FormatAlignJustify,
                contentDescription = stringResource(R.string.reader_alignment),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = stringResource(R.string.reader_alignment),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            Box {
              val alignLabel =
                when (current.textAlign) {
                  ReaderTextAlign.DEFAULT -> stringResource(R.string.reader_align_default)
                  ReaderTextAlign.JUSTIFY -> stringResource(R.string.reader_align_justify)
                  ReaderTextAlign.LEFT -> stringResource(R.string.reader_align_left)
                }
              TextButton(
                onClick = { alignDropdownExpanded = true },
                modifier = Modifier.testTag("reader_align_dropdown"),
              ) {
                Text(alignLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
              }
              DropdownMenu(
                expanded = alignDropdownExpanded,
                onDismissRequest = { alignDropdownExpanded = false },
              ) {
                listOf(
                  ReaderTextAlign.DEFAULT to R.string.reader_align_default,
                  ReaderTextAlign.JUSTIFY to R.string.reader_align_justify,
                  ReaderTextAlign.LEFT to R.string.reader_align_left,
                ).forEach { (align, resId) ->
                  DropdownMenuItem(
                    text = { Text(stringResource(resId)) },
                    onClick = {
                      alignDropdownExpanded = false
                      onPreviewChange(current.copy(textAlign = align))
                    },
                    modifier = Modifier.testTag("reader_align_${align.key}"),
                  )
                }
              }
            }
          }

          // 5. Horizontal margins slider
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(stringResource(R.string.reader_margins), style = MaterialTheme.typography.labelLarge)
              Text(
                "${current.horizontalMarginDp} dp",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Slider(
              value = current.horizontalMarginDp.toFloat(),
              onValueChange = { onPreviewChange(current.copy(horizontalMarginDp = it.roundToInt())) },
              valueRange = 10f..44f,
              modifier = Modifier.testTag("reader_margin_slider"),
            )
          }
        } else {
          // --- ILUMINACIÓN TAB ---
          // 1. Brightness slider + Auto reset button
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  Icons.Filled.Brightness6,
                  contentDescription = stringResource(R.string.reader_brightness),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = stringResource(R.string.reader_brightness),
                  style = MaterialTheme.typography.labelLarge,
                )
              }
              TextButton(
                onClick = { onPreviewChange(current.copy(brightness = -1f)) },
                modifier = Modifier.testTag("reader_brightness_auto"),
              ) {
                Text(
                  text =
                    if (current.brightness < 0f) {
                      "${stringResource(R.string.reader_brightness_auto)} ✓"
                    } else {
                      stringResource(R.string.reader_brightness_auto)
                    },
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
            Slider(
              value = if (current.brightness < 0f) 0.5f else current.brightness.coerceIn(0.05f, 1f),
              onValueChange = { v -> onPreviewChange(current.copy(brightness = v.coerceIn(0.05f, 1f))) },
              valueRange = 0.05f..1f,
              modifier = Modifier.testTag("reader_brightness_slider"),
            )
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

          // 2. Page color swatches (Claro / Sepia / Oscuro)
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.reader_theme), style = MaterialTheme.typography.labelLarge)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              listOf(
                Triple(ReaderTheme.LIGHT, R.string.reader_theme_light, Color(0xFFFAF7F2) to Color(0xFF1E1D1A)),
                Triple(ReaderTheme.SEPIA, R.string.reader_theme_sepia, Color(0xFFF3E8D2) to Color(0xFF3A2C1D)),
                Triple(ReaderTheme.DARK, R.string.reader_theme_dark, Color(0xFF151412) to Color(0xFFE6E0D6)),
              ).forEach { (theme, labelRes, colors) ->
                val isSelected = current.theme == theme
                Surface(
                  onClick = { onPreviewChange(current.copy(theme = theme)) },
                  shape = RoundedCornerShape(12.dp),
                  color = colors.first,
                  border =
                    BorderStroke(
                      width = if (isSelected) 2.dp else 1.dp,
                      color =
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,
                    ),
                  modifier = Modifier.weight(1f).height(48.dp).testTag("reader_theme_${theme.key}"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                  ) {
                    if (isSelected) {
                      Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = colors.second,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(Modifier.width(4.dp))
                    }
                    Text(
                      text = stringResource(labelRes),
                      style = MaterialTheme.typography.labelMedium,
                      color = colors.second,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      maxLines = 1,
                    )
                  }
                }
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

          // 3. Navigation mode (Por páginas / Desplazamiento)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.reader_mode), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = current.navigationMode == ReaderNavigationMode.PAGED,
                onClick = { onPreviewChange(current.copy(navigationMode = ReaderNavigationMode.PAGED)) },
                label = { Text(stringResource(R.string.reader_mode_paged)) },
                modifier = Modifier.testTag("reader_mode_paged"),
              )
              FilterChip(
                selected = current.navigationMode == ReaderNavigationMode.SCROLL,
                onClick = { onPreviewChange(current.copy(navigationMode = ReaderNavigationMode.SCROLL)) },
                label = { Text(stringResource(R.string.reader_mode_scroll)) },
                modifier = Modifier.testTag("reader_mode_scroll"),
              )
            }
          }

          // 4. Two-page landscape toggle
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = stringResource(R.string.reader_two_page_landscape),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Switch(
              checked = current.twoPageLandscape,
              onCheckedChange = { onPreviewChange(current.copy(twoPageLandscape = it)) },
              modifier = Modifier.testTag("reader_two_page_switch"),
            )
          }

          // 5. Keep screen on toggle
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = stringResource(R.string.reader_keep_screen_on),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Switch(
              checked = current.keepScreenOn,
              onCheckedChange = { onPreviewChange(current.copy(keepScreenOn = it)) },
              modifier = Modifier.testTag("reader_keep_screen_switch"),
            )
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // Save scope actions
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = { onSaveGlobal(current) },
            modifier = Modifier.weight(1f).testTag("reader_save_global"),
          ) {
            Text(
              text = stringResource(R.string.reader_scope_global),
              style = MaterialTheme.typography.labelSmall,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Button(
            onClick = { onSaveBook(current) },
            modifier = Modifier.weight(1f).testTag("reader_save_book"),
          ) {
            Text(
              text = stringResource(R.string.reader_scope_book),
              style = MaterialTheme.typography.labelSmall,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun StepperRow(
  icon: @Composable () -> Unit,
  valueText: String,
  canDecrease: Boolean,
  canIncrease: Boolean,
  onDecrease: () -> Unit,
  onIncrease: () -> Unit,
  tagPrefix: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    icon()
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      IconButton(
        onClick = onDecrease,
        enabled = canDecrease,
        modifier = Modifier.testTag("${tagPrefix}_dec"),
      ) {
        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.reader_decrease))
      }
      Text(
        text = valueText,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.widthIn(min = 52.dp),
      )
      IconButton(
        onClick = onIncrease,
        enabled = canIncrease,
        modifier = Modifier.testTag("${tagPrefix}_inc"),
      ) {
        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.reader_increase))
      }
    }
  }
}
