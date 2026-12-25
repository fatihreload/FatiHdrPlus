package com.fatihdr.plus

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.*
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Alignment
import android.view.LayoutInflater
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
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
import kotlinx.coroutines.flow.conflate
import java.io.File

class MainActivity : ComponentActivity() {
  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, e ->
      getSharedPreferences("fatihdr", 0).edit().putString("crash", e.stackTraceToString().take(1500)).commit()
      previous?.uncaughtException(thread, e)
    }
    setContent {
      MaterialTheme(darkColorScheme(primary = Color(0xFF0A84FF), onPrimary = Color.White, secondaryContainer = Color(0x55FFFFFF), tertiary = Color(0xFFFFD60A))) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0B1B4A), Color(0xFF45217A), Color(0xFF075A6B))))) {
          Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = Color.White) { App() }
        }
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
    var tab by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var split by remember { mutableFloatStateOf(0f) }
    var effectOn by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val busy = job != null || msg == "Menyimpan…"

    var queue by remember { mutableStateOf(listOf<Uri>()) }
    fun load(u: Uri): Info? = runCatching { readInfo(this, u) }
      .onSuccess { src = u; info = it; result = null; showResult = false; msg = "" }
      .onFailure { msg = "Video tidak bisa dibaca" }.getOrNull()
    val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia()) { list ->
      if (list.isNotEmpty()) { queue = list; load(list[0]) }
    }
    fun start(n: Int, settings: Settings) {
      val u = queue[n]
      val current = load(u) ?: run { msg = "Video ${n + 1} tidak bisa dibaca, antrean berhenti"; return }
      val out = File(cacheDir, "out.mp4").also { it.delete() }
      val needMb = current.ms * settings.mbps / 8000 * 2 + 300
      val freeMb = cacheDir.usableSpace / 1_000_000
      if (freeMb < needMb) { msg = "Ruang kurang: butuh sekitar $needMb MB, tersedia $freeMb MB"; return }
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      progress = 0; msg = "Video ${n + 1} dari ${queue.size}"
      runCatching {
        job = export(this, u, current, settings, out) { error ->
          job = null
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
          if (error != null) msg = "Gagal di video ${n + 1}: $error" else {
            msg = "Menyimpan…"
            scope.launch {
              runCatching { withContext(Dispatchers.IO) { saveToGallery(this@MainActivity, out) } }
                .onSuccess {
                  if (n + 1 < queue.size) start(n + 1, settings)
                  else { result = it; showResult = true; msg = "${queue.size} video tersimpan di galeri" +
                    (runCatching { readInfo(this@MainActivity, it) }.getOrNull()?.let { r -> " • hasil terakhir ${r.w}×${r.h} ${if (r.hdr) "HDR" else "SDR"}" } ?: "") }
                }
                .onFailure { msg = "Gagal menyimpan: ${it.message}" }
            }
          }
        }
      }.onFailure { msg = "Gagal: ${it.message}" }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { if (it) start(0, s) else msg = "Izin ditolak" }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    LaunchedEffect(job) {
      val p = ProgressHolder()
      while (job != null) {
        if (job?.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) progress = p.progress
        delay(500)
      }
    }

    Column(Modifier.safeDrawingPadding().padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text("FatiHdr+", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.tertiary)
        if (info != null) {
          FilterChip(!showResult && !effectOn, { showResult = false; effectOn = false }, { Text("Asli") })
          FilterChip(!showResult && effectOn, { showResult = false; effectOn = true }, { Text("Pratinjau") })
          if (result != null) FilterChip(showResult, { showResult = true }, { Text("Hasil") })
        }
      }
      val i = info
      if (i != null) Glass {
        val shown = if (showResult) result!! else src!!
        if (busy) Text("Pratinjau dimatikan selama ekspor agar memori lega")
        else Preview(shown, i, if (showResult) Settings(vertical = s.vertical) else if (!effectOn) Settings(vertical = s.vertical, short = s.short) else s.copy(split = split, zoom = zoom), busy)
      }
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
      if (tab == 0) Button({ pick.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }, enabled = !busy) { Text("Pilih video") }
      if (queue.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        queue.forEachIndexed { n, u -> FilterChip(src == u, { load(u) }, { Text("Video ${n + 1}") }, enabled = !busy) }
      }
      if (i != null) {
        if (i.hdr) Text("Pratinjau efek belum tersedia untuk video HDR")
        if (tab == 0) Text("${i.w}×${i.h} • ${i.fps ?: "?"} FPS • ${i.kbps} kbps\n${i.codec} • ${if (i.hdr) "HDR → akan di-tone-map ke SDR" else "SDR"} • ${i.ms / 1000} dtk")
        fun change(n: Settings) { s = n; showResult = false; effectOn = true }
        if (tab == 1) Glass {
        if (!showResult && effectOn && !i.hdr) {
          Text("Bandingkan (kiri asli): ${(split * 100).roundToInt()}%")
          GlassSlider(split, 0f..1f) { split = it }
          Text("Zoom pratinjau: ${(zoom * 100).roundToInt()}%")
          GlassSlider(zoom, 1f..4f) { zoom = it }
        }
        if (i.hdr) {
          FilterChip(s.keepHdr, { change(s.copy(keepHdr = !s.keepHdr)) }, { Text("Pertahankan HDR") })
          if (s.keepHdr) Text("Output H.265 HDR. Pengaturan warna, noise, dan ketajaman tidak diterapkan.")
        }
        FilterChip(s.vertical, { change(s.copy(vertical = !s.vertical)) }, { Text("9:16 (potong tepi)") })
        }
        if (tab == 1) Glass {
        Adjust("Kecerahan", s.brightness, 0.3f, true) { change(s.copy(brightness = it)) }
        Adjust("Kontras", s.contrast, 0.5f, true) { change(s.copy(contrast = it)) }
        Adjust("Saturasi", s.saturation, 40f, true) { change(s.copy(saturation = it)) }
        Adjust("Kurangi banding", s.deband, 1f, false) { change(s.copy(deband = it)) }
        Adjust("Ketajaman", s.sharpen, 0.6f, false) { change(s.copy(sharpen = it)) }
        }
        if (tab == 1) AiTest(src!!, i)
        if (tab == 2) Glass {
        Text("Color Studio")
        Adjust("Kurangi noise", s.denoise, 1f, false) { change(s.copy(denoise = it)) }
        Adjust("Shadow", s.shadow, 1f, true) { change(s.copy(shadow = it)) }
        Adjust("Highlight", s.highlight, 1f, true) { change(s.copy(highlight = it)) }
        Adjust("Gamma", s.gamma, 1f, true) { change(s.copy(gamma = it)) }
        Adjust("Vibrance", s.vibrance, 1f, true) { change(s.copy(vibrance = it)) }
        Adjust("Suhu warna", s.temp, 1f, true) { change(s.copy(temp = it)) }
        Adjust("Tint", s.tint, 1f, true) { change(s.copy(tint = it)) }
        TextButton({ change(Settings()) }) { Text("Reset semua") }
        }
        if (tab == 3) Glass {
        Text("Resolusi")
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
          for (r in listOf(0, 720, 1080, 1440, 2160)) if (r == 0 || (r != i.short && supports(i, s, r)))
            FilterChip(s.short == r, { change(s.copy(short = r, mbps = maxOf(s.mbps, if (r >= 2160) 40 else if (r >= 1440) 24 else 0))) },
              { Text(if (r == 0) "Asli" else if (r > i.short) "${r}p ↑" else "${r}p") })
        }
        Text("FPS (hanya bisa diturunkan, tidak terlihat di pratinjau)")
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
          for (f in listOf(0, 24, 30, 60, 90, 120)) if (f == 0 || f < (i.fps ?: 0))
            FilterChip(s.fps == f, { change(s.copy(fps = f)) }, { Text(if (f == 0) "Asli" else "$f") })
        }
        FilterChip(s.hevc, { change(s.copy(hevc = !s.hevc)) }, { Text(if (s.hevc) "H.265" else "H.264") })
        Text("Bitrate ${s.mbps} Mbps")
        GlassSlider(s.mbps.toFloat(), 4f..40f) { change(s.copy(mbps = it.toInt())) }
        Text("Perkiraan ukuran: ${i.ms * s.mbps / 8000} MB")
        }
        if (tab == 3) Button({
          if (Build.VERSION.SDK_INT < 29) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else start(0, s)
        }, Modifier.fillMaxWidth(), enabled = !busy) { Text(if (queue.size > 1) "Proses ${queue.size} video" else "Proses & simpan") }
      }
      if (job != null) {
        LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
        OutlinedButton({ job?.cancel(); job = null; msg = "Dibatalkan"
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }) { Text("Batal ($progress%)") }
      }
      Text(msg)
      var report by remember { mutableStateOf<String?>(null) }
      if (tab == 0) Home(s, info, { msg = it }) { s = it; showResult = false; effectOn = true }
      if (i == null && tab in 1..3) Text("Pilih video dulu di Beranda")
      if (tab == 4) TextButton({ report = if (report == null) deviceReport(this@MainActivity) else null }) { Text("Info HP") }
      if (tab == 4) report?.let { r -> Glass {
        Text(r)
        Button({ startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
          .putExtra(Intent.EXTRA_TEXT, r), "Bagikan info")) }) { Text("Bagikan info") }
      } }
      result?.let { u -> Button({
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4")
          .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Bagikan"))
      }) { Text("Bagikan") } }
    }
      NavigationBar(containerColor = Color(0x22FFFFFF)) {
        listOf("🏠" to "Beranda", "✨" to "Enhance", "🎨" to "Warna", "📤" to "Ekspor", "⚙️" to "Setelan")
          .forEachIndexed { n, (icon, name) -> NavigationBarItem(tab == n, { tab = n }, { Text(icon) }, label = { Text(name) }) }
      }
    }
  }

  @Composable
  fun Home(s: Settings, info: Info?, message: (String) -> Unit, change: (Settings) -> Unit) {
    val hd = if ((info?.short ?: 0) > 1080) 1080 else 0
    Glass {
      Text("Preset platform", style = MaterialTheme.typography.titleMedium)
      Choices(s, change, "TikTok" to s.copy(vertical = true, short = hd, hevc = false, mbps = 12),
        "Instagram" to s.copy(vertical = true, short = hd, hevc = false, mbps = 10),
        "YouTube" to s.copy(vertical = false, short = 0, hevc = false, mbps = 16))
      Text("${if (s.vertical) "9:16" else "Rasio asli"} • ${if (s.short == 0) "resolusi asli" else "${s.short}p"} • ${if (s.hevc) "H.265" else "H.264"} • ${s.mbps} Mbps")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip({ savePreset(this@MainActivity, s); message("Preset tersimpan") }, { Text("Simpan preset saya") })
        AssistChip({ loadPreset(this@MainActivity)?.let(change) ?: message("Belum ada preset") }, { Text("Pakai preset saya") })
      }
    }
    val plain = s.copy(brightness = 0f, contrast = 0f, saturation = 0f, sharpen = 0f, denoise = 0f, temp = 0f,
      tint = 0f, gamma = 0f, shadow = 0f, highlight = 0f, vibrance = 0f, deband = 0f)
    Glass {
      Text("Gaya warna", style = MaterialTheme.typography.titleMedium)
      Choices(s, change, "Asli" to plain,
        "Natural" to plain.copy(contrast = 0.03f, vibrance = 0.15f, sharpen = 0.07f),
        "Cerah" to plain.copy(brightness = 0.006f, vibrance = 0.3f, shadow = 0.2f, highlight = -0.15f),
        "Tajam" to plain.copy(contrast = 0.04f, sharpen = 0.18f, deband = 0.2f))
    }
    if (info == null) Glass {
      Text("Cara pakai", style = MaterialTheme.typography.titleMedium)
      Text("1. Pilih video\n2. Pilih preset dan gaya warna\n3. Buka Ekspor, lalu Proses & simpan")
    }
  }

  @Composable
  fun Choices(s: Settings, change: (Settings) -> Unit, vararg options: Pair<String, Settings>) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
      for ((name, p) in options) FilterChip(s == p, { change(p) }, { Text(if (s == p) "✓ $name" else name) })
    }
  }

  @Composable
  fun Glass(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
      .background(Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x12FFFFFF))))
      .border(1.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x11FFFFFF), Color(0x55FFFFFF))), shape)
      .padding(14.dp), Arrangement.spacedBy(6.dp), content = content)
  }

  @kotlin.OptIn(ExperimentalMaterial3Api::class)
  @Composable
  fun GlassSlider(v: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) {
    val colors = SliderDefaults.colors(activeTrackColor = Color(0xFF0A84FF), inactiveTrackColor = Color(0x44FFFFFF))
    Slider(v, set, valueRange = range,
      thumb = { Box(Modifier.size(38.dp, 24.dp).background(Color(0xEEFFFFFF), CircleShape)) },
      track = { SliderDefaults.Track(it, Modifier.height(6.dp), colors = colors, drawStopIndicator = null, thumbTrackGapSize = 0.dp) })
  }

  @Composable
  fun Adjust(label: String, v: Float, max: Float, negative: Boolean, set: (Float) -> Unit) {
    val percent = (v / max * 100).roundToInt()
    Text("$label: ${if (negative && percent > 0) "+" else ""}$percent%")
    GlassSlider(v / max * 100, (if (negative) -100f else 0f)..100f) { set(it.roundToInt() / 100f * max) }
  }

  class Live { @Volatile var s = Settings(); var player: ExoPlayer? = null }

  @OptIn(UnstableApi::class)
  @Composable
  fun Preview(uri: Uri, info: Info, s: Settings, busy: Boolean) {
    val live = remember(uri) { Live() }
    val latest = rememberUpdatedState(s)
    val player = remember(uri) {
      live.s = s.copy(mask = s.vertical)
      val old = live.player
      ExoPlayer.Builder(this).build().apply {
        if (!info.hdr) setVideoEffects(effects(info, s) { live.s })
        setMediaItem(MediaItem.fromUri(uri), old?.currentPosition ?: 0L)
        repeatMode = Player.REPEAT_MODE_ONE
        playWhenReady = old?.playWhenReady ?: true
        prepare()
        live.player = this
      }
    }
    DisposableEffect(player) {
      val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
      lifecycle.addObserver(observer)
      onDispose { lifecycle.removeObserver(observer); player.release() }
    }
    LaunchedEffect(player) {
      var step = 1L
      snapshotFlow { latest.value }.conflate().collect {
        live.s = it.copy(mask = it.vertical)
        if (!player.playWhenReady) {
          // Lompat 1 ms bolak-balik: posisi sama persis diabaikan pemutar
          player.seekTo((player.currentPosition + step).coerceAtLeast(0L))
          step = -step
          delay(120)
        }
      }
    }
    LaunchedEffect(player, busy) { if (busy) player.pause() }
    val height = (LocalConfiguration.current.screenHeightDp * if (s.vertical || info.h > info.w) 0.34f else 0.26f).dp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      // 9:16: tampilan dibuat seukuran video lalu kelebihannya dipotong oleh kotak
      val boxWidth = height * 9f / 16f
      val ratio = info.w.toFloat() / info.h
      val wide = ratio > 9f / 16f
      Box((if (s.vertical) Modifier.width(boxWidth) else Modifier.fillMaxWidth()).height(height).clipToBounds(),
        contentAlignment = Alignment.Center) {
        key(player) {
          AndroidView(
            { (LayoutInflater.from(it).inflate(R.layout.player, null) as PlayerView).apply { this.player = player } },
            if (s.vertical) Modifier.requiredSize(if (wide) height * ratio else boxWidth, if (wide) height else boxWidth / ratio)
            else Modifier.fillMaxSize())
        }
      }
    }
    var position by remember(player) { mutableFloatStateOf(0f) }
    var duration by remember(player) { mutableFloatStateOf(1f) }
    var playing by remember(player) { mutableStateOf(true) }
    var seeking by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player) {
      while (true) {
        if (!seeking) position = player.currentPosition.toFloat()
        duration = player.duration.coerceAtLeast(1L).toFloat()
        playing = player.playWhenReady
        delay(200)
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      TextButton({ player.playWhenReady = !player.playWhenReady; playing = player.playWhenReady }, enabled = !busy) {
        Text(if (playing) "⏸" else "▶", style = MaterialTheme.typography.headlineSmall)
      }
      Slider(position.coerceIn(0f, duration), { seeking = true; position = it }, Modifier.weight(1f), enabled = !busy,
        valueRange = 0f..duration,
        onValueChangeFinished = {
          player.seekTo(position.toLong())
          seeking = false
        })
      Text(" ${(position / 1000).toInt()}/${(duration / 1000).toInt()} dtk")
    }
  }
}
