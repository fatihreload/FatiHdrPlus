package com.fatihdr.plus

import android.content.*
import android.media.*
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.*
import androidx.media3.transformer.*
import java.io.File

data class Info(val w: Int, val h: Int, val fps: Int?, val kbps: Int, val ms: Long, val codec: String, val hdr: Boolean) {
  val short get() = minOf(w, h)
}

fun readInfo(c: Context, uri: Uri): Info {
  val r = MediaMetadataRetriever(); val x = MediaExtractor()
  try {
    r.setDataSource(c, uri); x.setDataSource(c, uri, null)
    fun n(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
    val f = (0 until x.trackCount).map { x.getTrackFormat(it) }
      .first { it.getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
    var w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
    var h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
    if (n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L) w = h.also { h = w }
    val fps = runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrNull()
    val transfer = if (f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) f.getInteger(MediaFormat.KEY_COLOR_TRANSFER) else 0
    return Info(w, h, fps, (n(MediaMetadataRetriever.METADATA_KEY_BITRATE) / 1000).toInt(),
      n(MediaMetadataRetriever.METADATA_KEY_DURATION), f.getString(MediaFormat.KEY_MIME)!!,
      transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG)
  } finally { r.release(); x.release() }
}

data class Settings(val brightness: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f,
  val short: Int = 0, val hevc: Boolean = false, val mbps: Int = 12, val sharpen: Float = 0f, val vertical: Boolean = false,
  val denoise: Float = 0f, val temp: Float = 0f, val tint: Float = 0f, val gamma: Float = 0f,
  val shadow: Float = 0f, val highlight: Float = 0f, val vibrance: Float = 0f, val split: Float = 0f, val fps: Int = 0, val keepHdr: Boolean = false, val zoom: Float = 1f, val deband: Float = 0f, val mask: Boolean = false)

@OptIn(UnstableApi::class)
fun effects(info: Info, s: Settings, live: (() -> Settings)? = null): List<Effect> {
  val fx = mutableListOf<Effect>()
  var w = info.w; var h = info.h
  if (live == null && s.fps > 0 && s.fps < (info.fps ?: 0)) fx += FrameDropEffect.createDefaultFrameDropEffect(s.fps.toFloat())
  if (live == null && s.vertical) {
    fx += Presentation.createForAspectRatio(9f / 16f, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
    if (w * 16 > h * 9) w = h * 9 / 16 else h = w * 16 / 9
  }
  if (live == null && s.short > 0 && s.short != minOf(w, h)) fx += Presentation.createForHeight(s.short * h / minOf(w, h) / 2 * 2)
  val plain = Settings(short = s.short, vertical = s.vertical, hevc = s.hevc, mbps = s.mbps, fps = s.fps, keepHdr = s.keepHdr, zoom = s.zoom)
  if (info.hdr && s.keepHdr) return fx
  if (live != null) fx += Enhance(live) else if (s != plain) fx += Enhance { s }
  return fx
}

@OptIn(UnstableApi::class)
fun export(c: Context, uri: Uri, info: Info, s: Settings, out: File, done: (String?) -> Unit): Transformer {
  val fx = effects(info, s)
  val enc = DefaultEncoderFactory.Builder(c)
    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(s.mbps * 1_000_000).build()).build()
  val t = Transformer.Builder(c).setEncoderFactory(enc)
    .setVideoMimeType(if (s.hevc || (info.hdr && s.keepHdr)) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
    .setAudioMimeType(MimeTypes.AUDIO_AAC)
    .addListener(object : Transformer.Listener {
      override fun onCompleted(composition: Composition, exportResult: ExportResult) = done(null)
      override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) =
        done(exportException.errorCodeName)
    }).build()
  val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), fx)).build()
  val comp = Composition.Builder(listOf(EditedMediaItemSequence(listOf(item))))
  if (info.hdr && !s.keepHdr) comp.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
  t.start(comp.build(), out.absolutePath)
  return t
}

fun saveToGallery(c: Context, f: File): Uri {
  val v = ContentValues().apply {
    put(MediaStore.Video.Media.DISPLAY_NAME, "FatiHdr_${System.currentTimeMillis()}.mp4")
    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
    if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/FatiHdr")
  }
  val uri = c.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
  c.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
  return uri
}

fun supports(info: Info, s: Settings, short: Int): Boolean {
  var w = info.w; var h = info.h
  if (s.vertical) { if (w * 16 > h * 9) w = h * 9 / 16 else h = w * 16 / 9 }
  val outW = w * short / minOf(w, h) / 16 * 16
  val outH = h * short / minOf(w, h) / 16 * 16
  val mime = if (s.hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
  return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { c ->
    c.isEncoder && c.supportedTypes.any { it.equals(mime, true) } &&
      c.getCapabilitiesForType(mime).videoCapabilities.isSizeSupported(outW, outH)
  }
}
