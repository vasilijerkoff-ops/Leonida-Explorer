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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private const val BASE = "https://fbritoferreira.github.io/gta6"

class MainActivity : ComponentActivity() {
    private val pink = Color(0xFFFF55B8)
    private val cyan = Color(0xFF43DDE5)
    private val navy = Color(0xFF10152B)
    private val panel = Color(0xFF191F3B)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var message by remember { mutableStateOf("Offline map not downloaded yet") }
            var downloading by remember { mutableStateOf(false) }
            var mapBitmap by remember { mutableStateOf(loadMap()) }
            var locations by remember { mutableStateOf(loadLocations()) }
            var categories by remember { mutableStateOf(loadCategories()) }
            var found by remember { mutableStateOf(loadFound()) }
            var selectedGroup by remember { mutableStateOf("Collectibles") }
            var selectedKind by remember { mutableStateOf("all") }
            var search by remember { mutableStateOf("") }

            val categoryByKey = categories.associateBy { it.optString("key") }
            val groupNames = listOf("Collectibles", "Activities", "Crime", "Places", "All")
            val groupLocations = locations.filter { item ->
                val cat = categoryByKey[item.optString("kind")]
                selectedGroup == "All" || cat?.optString("group") == selectedGroup
            }
            val categoryKeys = groupLocations.map { it.optString("kind") }.distinct().sortedBy { categoryByKey[it]?.optString("name") ?: it }
            val filtered = groupLocations.filter { item ->
                (selectedKind == "all" || item.optString("kind") == selectedKind) &&
                (search.isBlank() || item.optString("name").contains(search, true) ||
                    item.optString("type").contains(search, true) ||
                    item.optString("district").contains(search, true) ||
                    item.optString("area").contains(search, true))
            }
            val trackableCount = locations.count { categoryByKey[it.optString("kind")]?.optBoolean("pinnable", false) == true }
            val foundTrackable = locations.count { it.optString("id") in found && categoryByKey[it.optString("kind")]?.optBoolean("pinnable", false) == true }

            MaterialTheme(colorScheme = darkColorScheme(primary = pink, secondary = cyan, background = navy, surface = panel)) {
                Column(Modifier.fillMaxSize().background(navy).padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("LEONIDA EXPLORER", color = pink, style = MaterialTheme.typography.headlineSmall)
                    Text("YOUR LEONIDA FIELD GUIDE", color = cyan, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = panel), modifier = Modifier.fillMaxWidth().height(190.dp), shape = RoundedCornerShape(18.dp)) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (mapBitmap != null) {
                                Image(bitmap = mapBitmap!!.asImageBitmap(), contentDescription = "Offline Leonida overview map", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("LEONIDA MAP", color = pink, style = MaterialTheme.typography.titleLarge)
                                    Text("Download the offline map to get started", color = Color.White)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        if (!downloading) {
                            downloading = true
                            message = "Preparing offline map…"
                            thread {
                                try {
                                    val assembled = downloadAndAssembleBaseMap { done ->
                                        runOnUiThread { message = "Downloading map tiles: $done / 16" }
                                    }
                                    download("$BASE/data/locations.json", File(filesDir, "locations.json"))
                                    download("$BASE/data/categories.json", File(filesDir, "categories.json"))
                                    runOnUiThread {
                                        mapBitmap = assembled
                                        locations = loadLocations()
                                        categories = loadCategories()
                                        message = "Offline data ready • ${locations.size} locations"
                                        downloading = false
                                    }
                                } catch (e: Exception) {
                                    runOnUiThread { message = "Download failed: ${e.message ?: "connection error"}"; downloading = false }
                                }
                            }
                        }
                    }, enabled = !downloading, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = pink), shape = RoundedCornerShape(14.dp)) {
                        Text(if (downloading) "DOWNLOADING…" else if (mapBitmap == null) "DOWNLOAD OFFLINE MAP" else "UPDATE OFFLINE MAP", color = navy)
                    }
                    Text(message, color = Color.LightGray, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("COLLECTION TRACKER", color = cyan, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.weight(1f))
                        Text("$foundTrackable / $trackableCount", color = Color.White)
                    }
                    LinearProgressIndicator(progress = { if (trackableCount == 0) 0f else foundTrackable.toFloat() / trackableCount }, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), color = pink, trackColor = panel)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groupNames.forEach { group ->
                            FilterChip(selected = selectedGroup == group, onClick = {
                                selectedGroup = group
                                selectedKind = "all"
                            }, label = { Text(group) })
                        }
                    }
                    OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth().padding(top = 5.dp), singleLine = true, placeholder = { Text("Search name, district or area…") }, leadingIcon = { Text("⌕", color = cyan) })
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = selectedKind == "all", onClick = { selectedKind = "all" }, label = { Text("All (${groupLocations.size})") })
                        categoryKeys.forEach { key ->
                            val cat = categoryByKey[key]
                            val count = groupLocations.count { it.optString("kind") == key }
                            FilterChip(selected = selectedKind == key, onClick = { selectedKind = if (selectedKind == key) "all" else key }, label = {
                                Text("${cat?.optString("icon") ?: "📍"} ${cat?.optString("name") ?: key} ($count)")
                            })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 5.dp, bottom = 3.dp)) {
                        Text("${filtered.size} locations", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.weight(1f))
                        Text("Tap checkbox to save progress", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        filtered.take(250).forEach { item ->
                            val id = item.optString("id")
                            val kind = item.optString("kind")
                            val cat = categoryByKey[kind]
                            val name = item.optString("name", id)
                            val district = item.optString("district").ifBlank { item.optString("area") }
                            val canTrack = cat?.optBoolean("pinnable", false) == true
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (canTrack) {
                                    Checkbox(checked = found.contains(id), onCheckedChange = { checked ->
                                        found = if (checked) found + id else found - id
                                        saveFound(found)
                                    })
                                } else {
                                    Spacer(Modifier.width(48.dp))
                                }
                                Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                                    Text("${cat?.optString("icon") ?: "📍"}  $name", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                    if (district.isNotBlank()) Text(district, color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                                }
                                if (found.contains(id) && canTrack) Text("FOUND", color = cyan, style = MaterialTheme.typography.labelSmall)
                            }
                            HorizontalDivider(color = panel)
                        }
                        if (filtered.size > 250) Text("Showing first 250 results. Narrow the search to find a specific location.", color = Color.Gray, modifier = Modifier.padding(12.dp))
                    }
                    Text("Open GTA 6 Map contributors • CC BY 4.0", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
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
        for (y in 0..3) for (x in 0..3) {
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
        if (decoded == 0) {
            assembled.recycle()
            throw IllegalStateException("No valid map tiles were returned")
        }
        File(filesDir, "leonida_base.png").outputStream().use { assembled.compress(Bitmap.CompressFormat.PNG, 100, it) }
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

    private fun loadLocations(): List<JSONObject> = runCatching {
        val file = File(filesDir, "locations.json")
        if (!file.exists()) emptyList() else {
            val array = JSONArray(file.readText())
            (0 until array.length()).map { array.getJSONObject(it) }
        }
    }.getOrDefault(emptyList())

    private fun loadCategories(): List<JSONObject> = runCatching {
        val root = JSONObject(File(filesDir, "categories.json").readText())
        val array = root.getJSONArray("kinds")
        (0 until array.length()).map { array.getJSONObject(it) }
    }.getOrDefault(emptyList())

    private fun loadFound(): Set<String> = getSharedPreferences("progress", MODE_PRIVATE).getStringSet("found", emptySet())?.toSet() ?: emptySet()

    private fun saveFound(found: Set<String>) {
        getSharedPreferences("progress", MODE_PRIVATE).edit().putStringSet("found", found).apply()
    }
}
