package com.leonida.explorer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private const val BASE = "https://fbritoferreira.github.io/gta6"

class MainActivity : ComponentActivity() {
    private val pink = Color(0xFFFF55B8)
    private val cyan = Color(0xFF43DDE5)
    private val navy = Color(0xFF10152B)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var message by remember { mutableStateOf("Offline map not downloaded yet") }
            var downloading by remember { mutableStateOf(false) }
            var mapBitmap by remember { mutableStateOf(loadMap()) }
            var locations by remember { mutableStateOf(loadLocations()) }
            var found by remember { mutableStateOf(loadFound()) }

            MaterialTheme(colorScheme = darkColorScheme(primary = pink, secondary = cyan, background = navy, surface = Color(0xFF191F3B))) {
                Column(Modifier.fillMaxSize().background(navy).padding(16.dp)) {
                    Text("LEONIDA EXPLORER", color = pink, style = MaterialTheme.typography.headlineSmall)
                    Text("NATIVE OFFLINE MAP • LEONIDA", color = cyan, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(12.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF191F3B)), modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (mapBitmap != null) {
                                Image(bitmap = mapBitmap!!.asImageBitmap(), contentDescription = "Offline Leonida map", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                                    Text("YOUR LEONIDA MAP", color = pink, style = MaterialTheme.typography.titleLarge)
                                    Text("Download all base-map tiles to save the map on this phone.", color = Color.White)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        if (!downloading) {
                            downloading = true
                            message = "Preparing offline map…"
                            thread {
                                try {
                                    val assembled = downloadAndAssembleBaseMap { done ->
                                        runOnUiThread { message = "Downloading base map tiles: $done / 16" }
                                    }
                                    val data = download("$BASE/data/locations.json", File(filesDir, "locations.json"))
                                    val count = JSONArray(data.readText()).length()
                                    runOnUiThread {
                                        mapBitmap = assembled
                                        locations = loadLocations()
                                        message = "Offline base map saved • $count locations indexed"
                                        downloading = false
                                    }
                                } catch (e: Exception) {
                                    runOnUiThread {
                                        message = "Download failed: ${e.message ?: "connection error"}"
                                        downloading = false
                                    }
                                }
                            }
                        }
                    }, enabled = !downloading, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = pink)) {
                        Text(if (downloading) "DOWNLOADING…" else if (mapBitmap == null) "DOWNLOAD OFFLINE MAP" else "UPDATE OFFLINE MAP", color = navy)
                    }
                    Text(message, color = Color.LightGray, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("COLLECTION", color = cyan, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.weight(1f))
                        Text("${found.size} found", color = Color.White)
                    }
                    Text("Location catalogue: ${locations.size} entries", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    Column(Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState())) {
                        locations.take(40).forEach { item ->
                            val id = item.optString("id")
                            val name = item.optString("name", id)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = found.contains(id), onCheckedChange = { checked ->
                                    found = if (checked) found + id else found - id
                                    saveFound(found)
                                })
                                Text(name, color = Color.White, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text("Map data: Open GTA 6 Map contributors • CC BY 4.0", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    private fun downloadAndAssembleBaseMap(onProgress: (Int) -> Unit): Bitmap {
        val tileDir = File(filesDir, "tiles_z0").apply { mkdirs() }
        val assembled = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(assembled)
        val destination = Rect()
        var downloaded = 0
        var decoded = 0
        for (y in 0..3) {
            for (x in 0..3) {
                val file = File(tileDir, "${x}_${y}.webp")
                downloaded++
                try {
                    download("$BASE/tiles/night/0/0,$y,$x.webp", file)
                    val tile = BitmapFactory.decodeFile(file.absolutePath)
                    if (tile != null) {
                        destination.set(x * 256, y * 256, (x + 1) * 256, (y + 1) * 256)
                        canvas.drawBitmap(tile, null, destination, null)
                        decoded++
                        tile.recycle()
                    }
                } catch (e: Exception) {
                    if (e.message?.contains("HTTP 404") != true) throw e
                }
                onProgress(downloaded)
            }
        }
        if (decoded == 0) {
            assembled.recycle()
            throw IllegalStateException("No valid map tiles were returned")
        }
        val output = File(filesDir, "leonida_base.png")
        output.outputStream().use { assembled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return assembled
    }

    private fun download(url: String, target: File): File {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = true
        connection.connect()
        if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP ${connection.responseCode}")
        connection.inputStream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        connection.disconnect()
        return target
    }

    private fun loadMap() = runCatching {
        val file = File(filesDir, "leonida_base.png")
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }.getOrNull()

    private fun loadLocations(): List<org.json.JSONObject> = runCatching {
        val file = File(filesDir, "locations.json")
        if (!file.exists()) emptyList() else {
            val array = JSONArray(file.readText())
            (0 until array.length()).map { array.getJSONObject(it) }
        }
    }.getOrDefault(emptyList())

    private fun loadFound(): Set<String> = getSharedPreferences("progress", MODE_PRIVATE).getStringSet("found", emptySet())?.toSet() ?: emptySet()

    private fun saveFound(found: Set<String>) {
        getSharedPreferences("progress", MODE_PRIVATE).edit().putStringSet("found", found).apply()
    }
}
