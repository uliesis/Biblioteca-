package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.local.BookFormat
import com.example.data.local.BookOwnership
import com.example.data.local.ReadingStatus

@Composable
fun ReadingStatus.localizedLabel(): String =
  when (this) {
    ReadingStatus.PENDIENTE -> stringResource(R.string.status_pending)
    ReadingStatus.LEYENDO -> stringResource(R.string.status_reading)
    ReadingStatus.LEIDO -> stringResource(R.string.status_read)
    ReadingStatus.PAUSADO -> stringResource(R.string.status_paused)
  }

@Composable
fun BookOwnership.localizedLabel(): String =
  when (this) {
    BookOwnership.TENGO -> stringResource(R.string.ownership_own)
    BookOwnership.QUIERO -> stringResource(R.string.ownership_want)
    BookOwnership.PRESTADO -> stringResource(R.string.ownership_borrowed)
  }

@Composable
fun BookFormat.localizedLabel(): String =
  when (this) {
    BookFormat.DIGITAL -> stringResource(R.string.format_digital)
    BookFormat.TAPA_BLANDA -> stringResource(R.string.format_paperback)
    BookFormat.TAPA_DURA -> stringResource(R.string.format_hardcover)
    BookFormat.FISICO -> stringResource(R.string.format_physical)
    BookFormat.AUDIOLIBRO -> stringResource(R.string.format_audiobook)
    BookFormat.OTRO -> stringResource(R.string.format_other)
  }
