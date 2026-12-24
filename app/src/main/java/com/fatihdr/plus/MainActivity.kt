package com.fatihdr.plus

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.*
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.*
import kotlinx.coroutines.*
import java.io.File

class MainActivity : ComponentActivity() {
  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    setContent {
      MaterialTheme(darkColorScheme(primary = Color(0xFF00D9FF), secondary = Color(0xFFB267FF), tertiary = Color(0xFFFFD60A))) {
        Surface(Modifier.fillMaxSize()) { App() }
      }
    }
  }

  @OptIn(UnstableApi::class)
  @Composable
  fun App() {
    var src by remember { mutableStateOf<Uri?>(null) }
    var info by remember { mutableStateOf<Info?>(null) }
    var s by remember { mutableStateOf(Settings()) }
    var job by remember { mutableStateOf<Transformer?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Uri?>(null) }
    var showResult by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val busy = job != null || msg == "Menyimpan…"

    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { u ->
      if (u != null) runCatching { readInfo(this, u) }
        .onSuccess { src = u; info = it; result = null; showResult = false; msg = "" }
        .onFailure { msg = "Video tidak bisa dibaca" }
    }
    fun start() {
      val out = File(cacheDir, "out.mp4").also { it.delete() }
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      progress = 0; msg = ""
      runCatching {
        job = export(this, src!!, info!!, s, out) { error ->
          job = null
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
          if (error != null) msg = "Gagal: $error" else {
            msg = "Menyimpan…"
            scope.launch {
              runCatching { withContext(Dispatchers.IO) { saveToGallery(this@MainActivity, out) } }
                .onSuccess { result = it; showResult = true; msg = "Tersimpan di galeri" }
                .onFailure { msg = "Gagal menyimpan: ${it.message}" }
            }
          }
        }
      }.onFailure { msg = "Gagal: ${it.message}" }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { if (it) start() else msg = "Izin ditolak" }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    LaunchedEffect(job) {
      val p = ProgressHolder()
      while (job != null) {
        if (job?.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) progress = p.progress
        delay(500)
      }
    }

    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(8.dp)) {
      Text("FatiHdr+", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.tertiary)
      Text("Enhance • Optimize • Share")
      Button({ pick.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }, enabled = !busy) { Text("Pilih video") }
      val i = info
      if (i != null) {
        val shown = if (showResult) result!! else src!!
        key(shown) {
          AndroidView({ c -> VideoView(c).apply {
            setVideoURI(shown)
            setMediaController(MediaController(c).also { it.setAnchorView(this) })
            setOnPreparedListener { seekTo(1) }
          } }, Modifier.fillMaxWidth().height(360.dp))
        }
        if (result != null) FilterChip(showResult, { showResult = !showResult }, { Text(if (showResult) "Sesudah" else "Sebelum") })
        Text("${i.w}×${i.h} • ${i.fps ?: "?"} FPS • ${i.kbps} kbps\n${i.codec} • ${if (i.hdr) "HDR → akan di-tone-map ke SDR" else "SDR"} • ${i.ms / 1000} dtk")
        Adjust("Kecerahan", s.brightness, -0.3f..0.3f) { s = s.copy(brightness = it) }
        Adjust("Kontras", s.contrast, -0.5f..0.5f) { s = s.copy(contrast = it) }
        Adjust("Saturasi", s.saturation, -40f..40f) { s = s.copy(saturation = it) }
        Text("Resolusi")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          for (r in listOf(0, 720, 1080, 1440)) if (r == 0 || r < i.short)
            FilterChip(s.short == r, { s = s.copy(short = r) }, { Text(if (r == 0) "Asli" else "${r}p") })
        }
        FilterChip(s.hevc, { s = s.copy(hevc = !s.hevc) }, { Text(if (s.hevc) "H.265" else "H.264") })
        Adjust("Bitrate ${s.mbps} Mbps", s.mbps.toFloat(), 4f..40f) { s = s.copy(mbps = it.toInt()) }
        Text("Perkiraan ukuran: ${i.ms * s.mbps / 8000} MB")
        Button({
          if (Build.VERSION.SDK_INT < 29) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else start()
        }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Proses & simpan") }
      }
      if (job != null) {
        LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
        OutlinedButton({ job?.cancel(); job = null; msg = "Dibatalkan"
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }) { Text("Batal ($progress%)") }
      }
      Text(msg)
      result?.let { u -> Button({
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4")
          .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Bagikan"))
      }) { Text("Bagikan") } }
    }
  }

  @Composable
  fun Adjust(label: String, v: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) {
    Text(label); Slider(v, set, valueRange = range)
  }
}
