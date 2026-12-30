package com.example.data.local

import androidx.room.TypeConverter

enum class BookFormat(val label: String) {
  DIGITAL("Digital"),
  TAPA_BLANDA("Tapa blanda"),
  TAPA_DURA("Tapa dura"),
  FISICO("Físico"),
  AUDIOLIBRO("Audiolibro"),
  OTRO("Otro");

  companion object {
    fun fromLabel(value: String?): BookFormat =
      entries.firstOrNull { it.label.equals(value, ignoreCase = true) || it.name == value }
        ?: DIGITAL
  }
}

enum class BookOwnership(val label: String) {
  TENGO("tengo"),
  QUIERO("quiero"),
  PRESTADO("prestado");

  companion object {
    fun fromLabel(value: String?): BookOwnership =
      entries.firstOrNull { it.label.equals(value, ignoreCase = true) || it.name == value }
        ?: TENGO
  }
}

enum class ReadingStatus(val label: String) {
  PENDIENTE("pendiente"),
  LEYENDO("leyendo"),
  LEIDO("leido"),
  PAUSADO("pausado");

  companion object {
    fun fromLabel(value: String?): ReadingStatus =
      entries.firstOrNull { it.label.equals(value, ignoreCase = true) || it.name == value }
        ?: PENDIENTE
  }
}

class BiblitecaTypeConverters {
  @TypeConverter fun fromBookFormat(value: BookFormat): String = value.label
  @TypeConverter fun toBookFormat(value: String): BookFormat = BookFormat.fromLabel(value)

  @TypeConverter fun fromBookOwnership(value: BookOwnership): String = value.label
  @TypeConverter fun toBookOwnership(value: String): BookOwnership = BookOwnership.fromLabel(value)

  @TypeConverter fun fromReadingStatus(value: ReadingStatus): String = value.label
  @TypeConverter fun toReadingStatus(value: String): ReadingStatus = ReadingStatus.fromLabel(value)
}
