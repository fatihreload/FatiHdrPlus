package com.fatihdr.plus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.*
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AiResult(val before: Bitmap, val after: Bitmap, val msPerTile: Double, val tiles: Int)

private fun buffer(size: Int) = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())

// ESRGAN x4: masukan 50x50, keluaran 200x200, nilai 0..255
fun aiTest(c: Context, uri: Uri, info: Info): AiResult {
  val r = MediaMetadataRetriever()
  val frame = try { r.setDataSource(c, uri); r.getFrameAtTime(info.ms * 500)!! } finally { r.release() }
  require(frame.width >= 200 && frame.height >= 200) { "Video terlalu kecil" }
  val crop = Bitmap.createBitmap(frame, (frame.width - 200) / 2, (frame.height - 200) / 2, 200, 200)
    .copy(Bitmap.Config.ARGB_8888, false)
  val bytes = c.assets.open("esrgan.tflite").use { it.readBytes() }
  val model = buffer(bytes.size).apply { put(bytes); rewind() }
  val after = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888)
  val input = buffer(50 * 50 * 3 * 4); val output = buffer(200 * 200 * 3 * 4)
  val small = IntArray(2500); val big = IntArray(40000)
  val ai = Interpreter(model, Interpreter.Options().setNumThreads(4))
  val start = SystemClock.elapsedRealtime()
  try {
    for (ty in 0 until 4) for (tx in 0 until 4) {
      crop.getPixels(small, 0, 50, tx * 50, ty * 50, 50, 50)
      input.rewind(); output.rewind()
      for (p in small) {
        input.putFloat(Color.red(p).toFloat()); input.putFloat(Color.green(p).toFloat()); input.putFloat(Color.blue(p).toFloat())
      }
      input.rewind()
      ai.run(input, output)
      output.rewind()
      fun next() = output.float.coerceIn(0f, 255f).toInt()
      for (n in big.indices) { val red = next(); val green = next(); big[n] = Color.rgb(red, green, next()) }
      after.setPixels(big, 0, 200, tx * 200, ty * 200, 200, 200)
    }
  } finally { ai.close() }
  val ms = (SystemClock.elapsedRealtime() - start) / 16.0
  val tiles = ((info.w + 49) / 50) * ((info.h + 49) / 50)
  return AiResult(Bitmap.createScaledBitmap(crop, 800, 800, true), after, ms, tiles)
}

@Composable
fun MainActivity.AiTest(uri: Uri, info: Info) {
  var result by remember(uri) { mutableStateOf<AiResult?>(null) }
  var running by remember(uri) { mutableStateOf(false) }
  var error by remember(uri) { mutableStateOf("") }
  val scope = rememberCoroutineScope()
  Glass {
    Text("Uji AI (ESRGAN 4×) pada potongan tengah satu frame")
    Button({
      running = true; error = ""
      scope.launch {
        try { result = withContext(Dispatchers.Default) { aiTest(this@AiTest, uri, info) } }
        catch (e: CancellationException) { throw e }
        catch (e: Throwable) { error = "Gagal: ${e.message}" }
        running = false
      }
    }, enabled = !running) { Text(if (running) "Memproses…" else "Jalankan uji") }
    if (error.isNotEmpty()) Text(error)
    result?.let { a ->
      Text("Tanpa AI")
      Image(a.before.asImageBitmap(), "Tanpa AI", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
      Text("Dengan AI")
      Image(a.after.asImageBitmap(), "Dengan AI", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
      val perFrame = a.msPerTile * a.tiles / 1000
      val frames = info.ms / 1000.0 * (info.fps ?: 30)
      Text("Perkiraan: %.0f dtk per frame, sekitar %.1f jam untuk seluruh video".format(perFrame, perFrame * frames / 3600))
    }
  }
}
