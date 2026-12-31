package com.example.ui.theme

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import java.io.File
import java.util.Locale

/**
 * Detects E-Ink / e-paper Android devices (e.g., Bigme B7, Onyx Boox, PocketBook,
 * Meebook, Supernote, Hisense E-Ink, Tolino, Kobo, Moaan InkPalm) without requiring
 * any runtime permissions or shell execution.
 */
object EInkDeviceDetector {

  @Volatile private var cachedResult: Boolean? = null

  private val EINK_VENDOR_TOKENS =
    listOf(
      "bigme",
      "onyx",
      "boox",
      "pocketbook",
      "kobo",
      "tolino",
      "boyue",
      "likebook",
      "meebook",
      "supernote",
      "ratta",
      "remarkable",
      "mooink",
      "hyread",
      "ireader",
      "hanvon",
      "dasung",
      "moaan",
      "inkpalm",
      "inknote",
      "hibreak",
    )

  private val HISENSE_EINK_TOKENS =
    listOf("a5", "a6", "a7", "a9", "hi reader", "hireader", "touch")

  private val EPD_SYSTEM_PROPS =
    listOf(
      "ro.vendor.display.type",
      "ro.hardware.epd",
      "ro.epd.enable",
      "ro.eink.enable",
      "persist.sys.epd.mode",
      "ro.sys.epd",
    )

  fun isEInkDevice(context: Context): Boolean {
    cachedResult?.let { return it }
    val detected =
      runCatching {
        val refreshRate =
          context
            .getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)
            ?.refreshRate
        isEInkDeviceSignature(
          manufacturer = Build.MANUFACTURER.orEmpty(),
          brand = Build.BRAND.orEmpty(),
          model = Build.MODEL.orEmpty(),
          device = Build.DEVICE.orEmpty(),
          hardware = Build.HARDWARE.orEmpty(),
          product = Build.PRODUCT.orEmpty(),
          displayBuildId = Build.DISPLAY.orEmpty(),
          hasEpdIndicator = hasEpdSystemIndicator(),
          refreshRateHz = refreshRate,
        )
      }
        .getOrDefault(false)
    cachedResult = detected
    return detected
  }

  /**
   * Pure matcher exposed for unit testing.
   */
  fun isEInkDeviceSignature(
    manufacturer: String,
    brand: String,
    model: String,
    device: String,
    hardware: String,
    product: String,
    displayBuildId: String = "",
    hasEpdIndicator: Boolean = false,
    refreshRateHz: Float? = null,
  ): Boolean {
    if (hasEpdIndicator) return true

    val combined =
      listOf(manufacturer, brand, model, device, hardware, product, displayBuildId)
        .joinToString(" ")
        .lowercase(Locale.ROOT)

    if (EINK_VENDOR_TOKENS.any { token -> combined.contains(token) }) {
      return true
    }

    val mfgBrand = "${manufacturer.lowercase(Locale.ROOT)} ${brand.lowercase(Locale.ROOT)}"
    val modelProduct =
      "${model.lowercase(Locale.ROOT)} ${product.lowercase(Locale.ROOT)} ${device.lowercase(Locale.ROOT)}"

    // Hisense makes both LCD and E-Ink phones; match only E-Ink model families.
    if (mfgBrand.contains("hisense") && HISENSE_EINK_TOKENS.any { modelProduct.contains(it) }) {
      return true
    }

    // Minimal Phone E-Ink device.
    if (
      mfgBrand.contains("minimal") &&
        (modelProduct.contains("phone") || modelProduct.contains("mp01"))
    ) {
      return true
    }

    // Strong generic EPD/e-paper token in hardware or build identifier.
    val hwAndBuild = "${hardware.lowercase(Locale.ROOT)} ${displayBuildId.lowercase(Locale.ROOT)}"
    if (hwAndBuild.contains("eink") || hwAndBuild.contains("epdc") || hwAndBuild.contains("epd_")) {
      return true
    }

    // Very low native refresh rate (< 20 Hz) only occurs on specialized e-paper panels.
    if (refreshRateHz != null && refreshRateHz in 1f..20f) {
      return true
    }

    return false
  }

  private fun hasEpdSystemIndicator(): Boolean {
    val devMatch =
      runCatching {
        File("/dev/epd").exists() ||
          File("/dev/mxc_epdc_fb").exists() ||
          File("/sys/class/graphics/fb0/epdc").exists()
      }
        .getOrDefault(false)
    if (devMatch) return true

    val sysfsMatch =
      runCatching {
        File("/sys/devices/platform")
          .list()
          ?.any { name ->
            val lower = name.lowercase(Locale.ROOT)
            lower.contains("epdc") || lower.contains("eink") || lower.contains("epd")
          } == true
      }
        .getOrDefault(false)
    if (sysfsMatch) return true

    return runCatching {
      val sysProps = Class.forName("android.os.SystemProperties")
      val getMethod = sysProps.getMethod("get", String::class.java, String::class.java)
      EPD_SYSTEM_PROPS.any { key ->
        val value = (getMethod.invoke(null, key, "") as? String).orEmpty().lowercase(Locale.ROOT)
        value == "1" ||
          value == "true" ||
          value.contains("epd") ||
          value.contains("eink") ||
          value.contains("e-ink")
      }
    }
      .getOrDefault(false)
  }
}
