package com.fatihdr.plus

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.os.Build

fun deviceReport(c: Context): String {
  val mem = ActivityManager.MemoryInfo()
  (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mem)
  val encoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }
  fun caps(mime: String) = encoders.filter { e -> e.supportedTypes.any { it.equals(mime, true) } }
    .map { it.getCapabilitiesForType(mime) }
  fun yes(b: Boolean) = if (b) "ya" else "tidak"
  fun uhd(mime: String) = yes(caps(mime).any { it.videoCapabilities.isSizeSupported(3840, 2160) })
  val hdr = caps("video/hevc").any { cap -> cap.profileLevels.any { it.profile == CodecProfileLevel.HEVCProfileMain10HDR10 } }
  val chip = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
  return "HP: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE}\nChipset: $chip\n" +
    "RAM: ${mem.totalMem / 1_000_000_000} GB\nEncoder 4K H.264: ${uhd("video/avc")}\n" +
    "Encoder 4K H.265: ${uhd("video/hevc")}\nEncoder HDR10: ${yes(hdr)}" + crashReport(c)
}

fun savePreset(c: Context, s: Settings) {
  val values = listOf(s.brightness, s.contrast, s.saturation, s.short, s.hevc, s.mbps, s.sharpen, s.vertical,
    s.denoise, s.temp, s.tint, s.gamma, s.shadow, s.highlight, s.vibrance, s.fps, s.deband)
  c.getSharedPreferences("fatihdr", 0).edit().putString("preset", values.joinToString(",")).apply()
}

fun loadPreset(c: Context): Settings? = runCatching {
  val v = c.getSharedPreferences("fatihdr", 0).getString("preset", null)!!.split(",")
  fun f(i: Int) = v[i].toFloat()
  Settings(f(0), f(1), f(2), v[3].toInt(), v[4].toBoolean(), v[5].toInt(), f(6), v[7].toBoolean(),
    f(8), f(9), f(10), f(11), f(12), f(13), f(14), fps = v[15].toInt(), deband = v.getOrNull(16)?.toFloat() ?: 0f)
}.getOrNull()

private fun crashReport(c: Context): String {
  var text = ""
  if (Build.VERSION.SDK_INT >= 30) {
    val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    for (e in am.getHistoricalProcessExitReasons(null, 0, 3)) {
      val why = when (e.reason) { 2 -> "dihentikan sinyal"; 3 -> "memori habis"; 4 -> "crash aplikasi"
        5 -> "crash native"; 6 -> "tidak merespons"; else -> "kode ${e.reason}" }
      text += "\nTertutup: $why ${e.description ?: ""}"
    }
  }
  val crash = c.getSharedPreferences("fatihdr", 0).getString("crash", null)
  return text + if (crash != null) "\n\n$crash" else ""
}
