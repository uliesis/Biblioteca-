package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.StarHalf
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ReadingStatus
import com.example.ui.theme.LocalEInkMode
import kotlinx.coroutines.delay

@Composable
fun BookCoverImage(
  coverUrl: String,
  title: String,
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 14.dp,
) {
  val shape = RoundedCornerShape(cornerRadius)
  val fallbackGradient =
    Brush.linearGradient(
      colors =
        listOf(
          MaterialTheme.colorScheme.primaryContainer,
          MaterialTheme.colorScheme.secondaryContainer,
        )
    )

  val eInkMode = LocalEInkMode.current
  Surface(
    modifier = modifier.aspectRatio(0.68f),
    shape = shape,
    border = if (eInkMode) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
    tonalElevation = if (eInkMode) 0.dp else 2.dp,
    shadowElevation = if (eInkMode) 0.dp else 2.dp,
  ) {
    Box(
      modifier = Modifier.fillMaxSize().background(fallbackGradient),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.MenuBook,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f),
          modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
          text = title.take(18),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (coverUrl.isNotBlank()) {
        AsyncImage(
          model = coverUrl,
          contentDescription = stringResource(R.string.cd_book_cover, title),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(shape),
        )
      }
    }
  }
}

@Composable
fun StatusBadge(status: ReadingStatus, modifier: Modifier = Modifier) {
  val (containerColor, contentColor, icon) =
    when (status) {
      ReadingStatus.PENDIENTE ->
        Triple(
          MaterialTheme.colorScheme.surfaceContainerHighest,
          MaterialTheme.colorScheme.onSurfaceVariant,
          Icons.Filled.Schedule,
        )
      ReadingStatus.LEYENDO ->
        Triple(
          MaterialTheme.colorScheme.primaryContainer,
          MaterialTheme.colorScheme.onPrimaryContainer,
          Icons.Filled.Bookmark,
        )
      ReadingStatus.LEIDO ->
        Triple(
          MaterialTheme.colorScheme.tertiaryContainer,
          MaterialTheme.colorScheme.onTertiaryContainer,
          Icons.Filled.CheckCircle,
        )
      ReadingStatus.PAUSADO ->
        Triple(
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.onSecondaryContainer,
          Icons.Filled.PauseCircle,
        )
    }

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(50),
    color = containerColor,
    contentColor = contentColor,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp))
      Text(
        text = status.localizedLabel(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
      )
    }
  }
}

@Composable
fun ExpressiveProgressBar(
  percent: Int,
  modifier: Modifier = Modifier,
) {
  val eInkMode = LocalEInkMode.current
  val target = (percent / 100f).coerceIn(0f, 1f)
  val progressValue =
    if (eInkMode) {
      target
    } else {
      val animated by
        animateFloatAsState(
          targetValue = target,
          animationSpec = spring(stiffness = 380f, dampingRatio = 0.85f),
          label = "reading_progress",
        )
      animated
    }
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    LinearProgressIndicator(
      progress = { progressValue },
      modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)),
      color = MaterialTheme.colorScheme.primary,
      trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
      strokeCap = StrokeCap.Round,
    )
    Text(
      text = "$percent%",
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.primary,
    )
  }
}

/**
 * Full-screen brief black -> white refresh flash simulating an E-Ink full-screen cleanse
 * to eliminate display ghosting on E-Ink panels.
 */
@Composable
fun EInkCleanseFlashOverlay(
  triggerCount: Int,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  // 0 = idle, 1 = black flash, 2 = white flash
  var phase by remember { mutableIntStateOf(0) }

  LaunchedEffect(triggerCount, enabled) {
    if (!enabled || triggerCount <= 0) {
      phase = 0
      return@LaunchedEffect
    }
    phase = 1
    delay(75L)
    phase = 2
    delay(65L)
    phase = 0
  }

  if (phase != 0) {
    Box(
      modifier =
        modifier
          .fillMaxSize()
          .background(if (phase == 1) Color.Black else Color.White)
          .testTag("eink_cleanse_flash"),
    )
  }
}

@Composable
fun BlockingLoadingOverlay(
  visible: Boolean,
  message: String? = null,
  modifier: Modifier = Modifier,
) {
  val eInkMode = LocalEInkMode.current
  val content: @Composable () -> Unit = {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = if (eInkMode) 0.35f else 0.52f))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .testTag("loading_overlay"),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (eInkMode) BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline) else null,
        tonalElevation = if (eInkMode) 0.dp else 8.dp,
        shadowElevation = if (eInkMode) 0.dp else 12.dp,
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          CircularProgressIndicator(
            modifier = Modifier.size(44.dp),
            strokeWidth = 4.dp,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = message ?: stringResource(R.string.loading_message),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
          )
        }
      }
    }
  }

  if (eInkMode) {
    if (visible) {
      Box(modifier = modifier) { content() }
    }
  } else {
    AnimatedVisibility(
      visible = visible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = modifier,
    ) {
      content()
    }
  }
}

@Composable
fun EmptyStateView(
  title: String,
  body: String,
  modifier: Modifier = Modifier,
  @DrawableRes illustrationRes: Int = R.drawable.ill_empty_bookshelf,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
) {
  Column(
    modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Image(
      painter = painterResource(illustrationRes),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier =
        Modifier.widthIn(max = 220.dp)
          .fillMaxWidth(0.68f)
          .aspectRatio(4f / 3f)
          .clip(RoundedCornerShape(24.dp)),
    )
    Spacer(Modifier.height(16.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(6.dp))
    Text(
      text = body,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.widthIn(max = 320.dp),
    )
    if (actionLabel != null && onAction != null) {
      Spacer(Modifier.height(18.dp))
      Button(
        onClick = onAction,
        shape = RoundedCornerShape(50),
        modifier = Modifier.testTag("empty_state_action"),
      ) {
        Text(actionLabel)
      }
    }
  }
}

@Composable
fun StarRatingInput(
  rating: Float?,
  onRatingChange: (Float?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val current = rating ?: 0f
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = stringResource(R.string.field_rating),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text =
          if (rating == null || rating == 0f) stringResource(R.string.rating_none)
          else stringResource(R.string.rating_value, rating),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.tertiary,
        fontWeight = FontWeight.SemiBold,
      )
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      for (star in 1..5) {
        val icon =
          when {
            current >= star -> Icons.Filled.Star
            current >= star - 0.5f -> Icons.AutoMirrored.Filled.StarHalf
            else -> Icons.Outlined.StarOutline
          }
        val tint =
          if (current >= star - 0.5f) MaterialTheme.colorScheme.tertiary
          else MaterialTheme.colorScheme.outline

        Box(
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .size(48.dp)
              .clip(RoundedCornerShape(50))
              .clickable {
                // Cycle: full -> half -> clear (for star 1) or previous
                val next =
                  when {
                    current == star.toFloat() -> star - 0.5f
                    current == star - 0.5f -> (star - 1).toFloat().takeIf { it > 0f }
                    else -> star.toFloat()
                  }
                onRatingChange(next)
              }
              .testTag("rating_star_$star"),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = stringResource(R.string.cd_star_rating, star),
            tint = tint,
            modifier = Modifier.size(30.dp),
          )
        }
      }
      if (rating != null && rating > 0f) {
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = { onRatingChange(null) }) {
          Text(stringResource(R.string.action_clear))
        }
      }
    }
  }
}

@Composable
fun ConfirmActionDialog(
  title: String,
  message: String,
  confirmLabel: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  isDestructive: Boolean = true,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
    text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = RoundedCornerShape(50),
        colors =
          if (isDestructive) {
            androidx.compose.material3.ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.error,
              contentColor = MaterialTheme.colorScheme.onError,
            )
          } else {
            androidx.compose.material3.ButtonDefaults.buttonColors()
          },
        modifier = Modifier.testTag("confirm_dialog_ok"),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("confirm_dialog_cancel")) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
