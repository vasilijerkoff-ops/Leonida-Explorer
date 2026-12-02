package com.leonida.explorer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min

private const val BASE = "https://fbritoferreira.github.io/gta6"
private const val GTADB_TILES = "https://raw.githubusercontent.com/rolux/gtadb.org/main/maps/tiles/6/day"

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    private val pink = Color(0xFFFF55B8)
    private val cyan = Color(0xFF43DDE5)
    private val navy = Color(0xFF10152B)
    private val panel = Color(0xF2191F3B)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        setContent {
            var mapBitmap by remember { mutableStateOf(loadMap()) }
            var locations by remember { mutableStateOf(loadLocations()) }
            var categories by remember { mutableStateOf(loadCategories()) }
            var found by remember { mutableStateOf(loadFound()) }
            var message by remember { mutableStateOf(if (mapBitmap == null) "Download the offline map to begin" else "Offline map ready") }
            var downloading by remember { mutableStateOf(false) }
            var showSheet by remember { mutableStateOf(false) }
            var selectedGroup by remember { mutableStateOf("Collectibles") }
            var selectedKind by remember { mutableStateOf("all") }
            var search by remember { mutableStateOf("") }
            var zoom by remember { mutableFloatStateOf(1f) }
            var pan by remember { mutableStateOf(Offset.Zero) }
            var selectedLocation by remember { mutableStateOf<JSONObject?>(null) }
            val latestZoom by rememberUpdatedState(zoom)
            val latestPan by rememberUpdatedState(pan)

            val categoryByKey = categories.associateBy { it.optString("key") }
            val groupLocations = locations.filter { item ->
                val cat = categoryByKey[item.optString("kind")]
                selectedGroup == "All" || cat?.optString("group") == selectedGroup
            }
            val categoryKeys = groupLocations.map { it.optString("kind") }.distinct().sortedBy { categoryByKey[it]?.optString("name") ?: it }
            val filtered = groupLocations.filter { item ->
                (selectedKind == "all" || item.optString("kind") == selectedKind) &&
                (search.isBlank() || item.optString("name").contains(search, true) || item.optString("district").contains(search, true) || item.optString("area").contains(search, true))
            }
            val visibleMarkers = filtered.filter { it.has("x") && it.has("y") }
            val trackableCount = locations.count { categoryByKey[it.optString("kind")]?.optBoolean("pinnable", false) == true }
            val foundTrackable = locations.count { it.optString("id") in found && categoryByKey[it.optString("kind")]?.optBoolean("pinnable", false) == true }

            MaterialTheme(colorScheme = darkColorScheme(primary = pink, secondary = cyan, background = navy, surface = Color(0xFF191F3B))) {
                Box(Modifier.fillMaxSize().background(navy)) {
                    Canvas(
                        modifier = Modifier.fillMaxSize()
                            .pointerInput(mapBitmap, filtered) {
                                detectTransformGestures(panZoomLock = false) { centroid, panChange, zoomChange, _ ->
                                    val oldZoom = latestZoom
                                    val oldPan = latestPan
                                    val nextZoom = (oldZoom * zoomChange).coerceIn(1f, 18f)
                                    val ratio = nextZoom / oldZoom
                                    val focus = centroid - Offset(size.width / 2f, size.height / 2f)
                                    pan = focus - (focus - oldPan) * ratio + panChange
                                    zoom = nextZoom
                                }
                            }
                            .pointerInput(mapBitmap, filtered, zoom, pan) {
                                detectTapGestures { tap ->
                                    val bitmap = mapBitmap ?: return@detectTapGestures
                                    val fit = min(size.width / bitmap.width.toFloat(), size.height / bitmap.height.toFloat())
                                    val left = (size.width - bitmap.width * fit) / 2f
                                    val top = (size.height - bitmap.height * fit) / 2f
                                    val scale = fit * zoom
                                    val mapX = (tap.x - left - pan.x) / scale
                                    val mapY = (tap.y - top - pan.y) / scale
                                    val coordScale = bitmap.width / 1024f
                                    if (mapX in 0f..bitmap.width.toFloat() && mapY in 0f..bitmap.height.toFloat()) {
                                        val nearest = visibleMarkers.mapNotNull { item ->
                                            val x = item.optDouble("x", -1.0).toFloat()
                                            val y = item.optDouble("y", -1.0).toFloat()
                                            if (x !in 0f..1024f || y !in 0f..1024f) null
                                            else {
                                                val sx = left + pan.x + x * coordScale * scale
                                                val sy = top + pan.y + y * coordScale * scale
                                                val distance = kotlin.math.hypot(tap.x - sx, tap.y - sy)
                                                if (distance <= 34f) item to distance else null
                                            }
                                        }.minByOrNull { it.second }?.first
                                        selectedLocation = nearest
                                    }
                                }
                            }
                    ) {
                        val bitmap = mapBitmap
                        if (bitmap != null) {
                            val fit = min(size.width / bitmap.width.toFloat(), size.height / bitmap.height.toFloat())
                            val baseW = bitmap.width * fit
                            val baseH = bitmap.height * fit
                            val left = (size.width - baseW) / 2f
                            val top = (size.height - baseH) / 2f
                            drawContext.canvas.nativeCanvas.apply {
                                save()
                                translate(left + pan.x, top + pan.y)
                                scale(fit * zoom, fit * zoom)
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
                                drawBitmap(bitmap, null, Rect(0, 0, bitmap.width, bitmap.height), paint)
                                visibleMarkers.forEach { item ->
                                    val x = item.optDouble("x", -1.0).toFloat()
                                    val y = item.optDouble("y", -1.0).toFloat()
                                    if (x in 0f..1024f && y in 0f..1024f) {
                                        val id = item.optString("id")
                                        val kind = item.optString("kind")
                                        val category = categoryByKey[kind]
                                        val colorString = category?.optString("colour", "#FF55B8") ?: "#FF55B8"
                                        val markerColor = runCatching { android.graphics.Color.parseColor(colorString) }.getOrDefault(android.graphics.Color.MAGENTA)
                                        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            color = if (id in found) android.graphics.Color.argb(75, 145, 153, 170) else markerColor
                                            style = Paint.Style.FILL
                                        }
                                        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            color = android.graphics.Color.WHITE
                                            style = Paint.Style.STROKE
                                            strokeWidth = 2.2f
                                        }
                                        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            color = if (id in found) android.graphics.Color.argb(100, 255, 255, 255) else android.graphics.Color.WHITE
                                            textAlign = Paint.Align.CENTER
                                            textSize = 21f
                                            typeface = android.graphics.Typeface.DEFAULT
                                        }
                                        save()
                                        val coordScale = bitmap.width / 1024f
                                        translate(x * coordScale, y * coordScale)
                                        scale(1f / (fit * zoom), 1f / (fit * zoom))
                                        drawCircle(0f, 0f, 13f, fill)
                                        drawCircle(0f, 0f, 13f, border)
                                        val icon = category?.optString("icon")?.takeIf { it.isNotBlank() } ?: "📍"
                                        drawText(icon, 0f, 7f, iconPaint)
                                        restore()
                                    }
                                }
                                restore()
                            }
                        } else {
                            drawContext.canvas.nativeCanvas.drawColor(android.graphics.Color.rgb(16, 21, 43))
                        }
                    }

                    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("LEONIDA EXPLORER", color = pink, style = MaterialTheme.typography.titleLarge)
                            Text("${visibleMarkers.size} MAP MARKERS • ${foundTrackable}/${trackableCount} FOUND", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                        Surface(shape = CircleShape, color = panel) {
                            TextButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("RESET", color = cyan) }
                        }
                    }

                    val progressItems = if (selectedKind == "all") groupLocations.filter { categoryByKey[it.optString("kind")]?.optBoolean("pinnable", false) == true } else groupLocations.filter { it.optString("kind") == selectedKind }
                    val progressFound = progressItems.count { it.optString("id") in found }
                    val progressTotal = progressItems.size
                    if (showSheet && progressTotal > 0) {
                        Surface(Modifier.align(Alignment.TopEnd).padding(top = 72.dp, end = 16.dp), color = panel, shape = MaterialTheme.shapes.large) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(progress = { progressFound.toFloat() / progressTotal }, modifier = Modifier.size(42.dp), color = pink, trackColor = Color(0xFF414763), strokeWidth = 5.dp)
                                    Text("${if (progressTotal == 0) 0 else (progressFound * 100 / progressTotal)}%", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                                Column {
                                    Text(if (selectedKind == "all") selectedGroup else categoryByKey[selectedKind]?.optString("name") ?: "Category", color = cyan, style = MaterialTheme.typography.labelMedium)
                                    Text("$progressFound / $progressTotal found", color = Color.White, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    Column(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FloatingActionButton(onClick = { zoom = (zoom * 1.5f).coerceAtMost(18f) }, containerColor = panel, contentColor = Color.White) { Text("+") }
                        FloatingActionButton(onClick = { zoom = (zoom / 1.5f).coerceAtLeast(1f) }, containerColor = panel, contentColor = Color.White) { Text("−") }
                        FloatingActionButton(onClick = { showSheet = true }, containerColor = pink, contentColor = navy) { Text("☷") }
                    }

                    if (mapBitmap == null) {
                        Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("OFFLINE MAP NOT DOWNLOADED", color = Color.White)
                            Button(onClick = {
                                if (!downloading) {
                                    downloading = true
                                    message = "Downloading map tiles…"
                                    thread {
                                        try {
                                            val assembled = downloadAndAssembleBaseMap { done -> runOnUiThread { message = "Downloading detailed Leonida tiles: $done / 99" } }
                                            download("$BASE/data/locations.json", File(filesDir, "locations.json"))
                                            download("$BASE/data/categories.json", File(filesDir, "categories.json"))
                                            runOnUiThread { mapBitmap = assembled; locations = loadLocations(); categories = loadCategories(); message = "Offline map ready"; downloading = false }
                                        } catch (e: Exception) { runOnUiThread { message = "Download failed: ${e.message}"; downloading = false } }
                                    }
                                }
                            }, enabled = !downloading) { Text(if (downloading) "DOWNLOADING…" else "DOWNLOAD OFFLINE MAP") }
                            Text(message, color = Color.LightGray)
                        }
                    }

                    if (showSheet) {
                        ModalBottomSheet(onDismissRequest = { showSheet = false }, containerColor = Color(0xFF191F3B), contentColor = Color.White) {
                            Text("MAP LAYERS & COLLECTIBLES", color = pink, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
                            Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Collectibles", "Activities", "Crime", "Places", "All").forEach { group ->
                                    FilterChip(selected = selectedGroup == group, onClick = { selectedGroup = group; selectedKind = "all" }, label = { Text(group) })
                                }
                            }
                            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text("Search locations…") })
                            Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = selectedKind == "all", onClick = { selectedKind = "all" }, label = { Text("All (${groupLocations.size})") })
                                categoryKeys.forEach { key ->
                                    val cat = categoryByKey[key]
                                    FilterChip(selected = selectedKind == key, onClick = { selectedKind = if (selectedKind == key) "all" else key }, label = { Text("${cat?.optString("icon") ?: "📍"} ${cat?.optString("name") ?: key}") })
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${filtered.size} locations", color = cyan)
                                Spacer(Modifier.weight(1f))
                                Text("Tap an item to locate it", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                            }
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp).padding(horizontal = 12.dp)) {
                                items(filtered.take(500)) { item ->
                                    val id = item.optString("id")
                                    val kind = item.optString("kind")
                                    val cat = categoryByKey[kind]
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = found.contains(id), onCheckedChange = { checked -> found = if (checked) found + id else found - id; saveFound(found) })
                                        TextButton(onClick = { selectedLocation = item; showSheet = false; zoom = 3f }) {
                                            Column(Modifier.fillMaxWidth()) {
                                                Text("${cat?.optString("icon") ?: "📍"} ${item.optString("name", id)}", color = Color.White)
                                                Text(item.optString("district", item.optString("area")), color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                    HorizontalDivider(color = Color(0xFF343B59))
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                    selectedLocation?.let { item ->
                        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), color = panel, shape = MaterialTheme.shapes.large) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.optString("name"), color = pink)
                                    Text(item.optString("district", item.optString("area")), color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = { val id = item.optString("id"); found = found + id; saveFound(found); selectedLocation = null }) { Text("MARK FOUND", color = cyan) }
                                TextButton(onClick = { selectedLocation = null }) { Text("×", color = Color.White) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun downloadAndAssembleBaseMap(onProgress: (Int) -> Unit): Bitmap {
        // GTADB Z2 coverage: X 2..10, Y 2..12. Keep tiles in their
        // global 256px tile positions so the existing 0..1024 marker
        // coordinates (scaled by 4 at Z2) remain in the same map space.
        val zoomLevel = 2
        val firstX = 2
        val lastX = 10
        val firstY = 2
        val lastY = 12
        val totalTiles = (lastX - firstX + 1) * (lastY - firstY + 1)
        val dir = File(filesDir, "gtadb_tiles_z$zoomLevel").apply { mkdirs() }
        val mapPixels = 4096
        val bitmap = Bitmap.createBitmap(mapPixels, mapPixels, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bitmap)
        val dst = Rect()
        var completed = 0
        var decoded = 0
        for (y in firstY..lastY) for (x in firstX..lastX) {
            val file = File(dir, "${x}_${y}.jpg")
            completed++
            try {
                if (!file.exists() || file.length() == 0L) {
                    download("$GTADB_TILES/$zoomLevel/$zoomLevel,$y,$x.jpg", file)
                }
                val tile = BitmapFactory.decodeFile(file.absolutePath)
                if (tile != null) {
                    dst.set(x * 256, y * 256, (x + 1) * 256, (y + 1) * 256)
                    canvas.drawBitmap(tile, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    decoded++
                    tile.recycle()
                }
            } catch (e: Exception) {
                if (e.message?.contains("HTTP 404") != true) throw e
            }
            onProgress(completed)
        }
        if (decoded < totalTiles / 2) {
            bitmap.recycle()
            throw IllegalStateException("Only $decoded of $totalTiles GTADB tiles loaded")
        }
        File(filesDir, "leonida_base_z2.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return bitmap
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

    private fun loadMap() = runCatching { File(filesDir, "leonida_base_z2.png").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) } }.getOrNull()
    private fun loadLocations(): List<JSONObject> = runCatching {
        val array = JSONArray(File(filesDir, "locations.json").readText())
        (0 until array.length()).map { array.getJSONObject(it) }
    }.getOrDefault(emptyList())
    private fun loadCategories(): List<JSONObject> = runCatching {
        val array = JSONObject(File(filesDir, "categories.json").readText()).getJSONArray("kinds")
        (0 until array.length()).map { array.getJSONObject(it) }
    }.getOrDefault(emptyList())
    private fun loadFound(): Set<String> = getSharedPreferences("progress", MODE_PRIVATE).getStringSet("found", emptySet())?.toSet() ?: emptySet()
    private fun saveFound(found: Set<String>) { getSharedPreferences("progress", MODE_PRIVATE).edit().putStringSet("found", found).apply() }
}
