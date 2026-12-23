package com.bedrockforge.studio.ui.studios

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bedrockforge.engine.imaging.Extract
import com.bedrockforge.engine.imaging.PackTarget
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.MinecraftVersion
import com.bedrockforge.engine.model.PackType
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.Screen
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeChip
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.theme.ForgeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Corners as fractions of the screenshot: TL, TR, BR, BL. */
private val START = listOf(Offset(0.4f, 0.4f), Offset(0.6f, 0.4f), Offset(0.6f, 0.6f), Offset(0.4f, 0.6f))

@Composable
fun ShotScreen(vm: ForgeViewModel, navigator: AppNavigator, picker: DocumentPicker) {
    val scope = rememberCoroutineScope()
    var shot by remember { mutableStateOf<PngCodec.Image?>(null) }
    var corners by remember { mutableStateOf(START) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var items by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(Extract.BLOCKS.first()) }
    var size by remember { mutableIntStateOf(16) }
    var brightness by remember { mutableFloatStateOf(1f) }
    var tolerance by remember { mutableFloatStateOf(40f) }
    var picked by remember { mutableStateOf(mapOf<PackTarget, PngCodec.Image>()) }
    var choosing by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ForgeTopBar("Screenshot to Pack", "Copy blocks and items from a picture", onBack = { navigator.goRoot(Screen.Dashboard) })
        ForgeCard {
            Text("1. Choose a screenshot\n2. Drag the four dots around one block face or item\n3. Say what it is and tap Add\n4. Make your pack",
                color = ForgeColors.Muted)
        }
        ForgeButton("Choose screenshot", Modifier.fillMaxWidth(), enabled = !busy) {
            picker.pickOne(DocumentPicker.IMAGE_TYPES) { uri ->
                scope.launch {
                    busy = true
                    runCatching { withContext(Dispatchers.IO) { ImageCodec.decodeUri(vm.appContext, uri) } }
                        .onSuccess { shot = it; corners = START }
                        .onFailure { navigator.notify("Could not open that picture: ${it.message}") }
                    busy = false
                }
            }
        }

        val p = shot
        if (p != null) {
            val image = remember(p) { ImageCodec.toBitmap(p).asImageBitmap() }
            val line = MaterialTheme.colorScheme.primary
            Image(image, "Screenshot", Modifier.fillMaxWidth().aspectRatio(p.width / p.height.toFloat())
                .onSizeChanged { view = it }
                // Moves the nearest dot by the finger's movement, so the finger need not cover it.
                .pointerInput(p) {
                    var active = 0
                    detectDragGestures(onDragStart = { at ->
                        active = corners.indices.minByOrNull {
                            (Offset(corners[it].x * view.width, corners[it].y * view.height) - at).getDistance()
                        }!!
                    }) { change, drag ->
                        change.consume()
                        val c = corners[active]
                        val moved = Offset((c.x + drag.x / view.width).coerceIn(0f, 1f), (c.y + drag.y / view.height).coerceIn(0f, 1f))
                        corners = corners.toMutableList().also { it[active] = moved }
                    }
                }
                .drawWithContent {
                    drawContent()
                    val points = corners.map { Offset(it.x * this.size.width, it.y * this.size.height) }
                    for (i in 0 until 4) drawLine(line, points[i], points[(i + 1) % 4], 2.dp.toPx())
                    points.forEachIndexed { i, o -> drawCircle(if (i == 0) Color.White else line, 5.dp.toPx(), o) }
                }, contentScale = ContentScale.FillBounds)
            Text("The white dot is the top left corner.", color = ForgeColors.Subtle)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ForgeChip("Block", !items, { items = false; target = Extract.BLOCKS.first() })
                ForgeChip("Item", items, { items = true; target = Extract.ITEMS.first() })
                ForgeChip("16 px", size == 16, { size = 16 })
                ForgeChip("32 px", size == 32, { size = 32 })
            }

            val result = remember(p, corners, brightness, size, items, tolerance) {
                val points = DoubleArray(8) { i ->
                    val c = corners[i / 2]
                    (if (i % 2 == 0) c.x * p.width else c.y * p.height).toDouble()
                }
                runCatching {
                    var pixels = Extract.face(p.pixels, p.width, p.height, points, size, brightness.toDouble())
                    if (items) pixels = Extract.cutBackground(pixels, size, tolerance.toInt())
                    PngCodec.Image(size, size, pixels)
                }.getOrNull()
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (result != null) {
                    val preview = remember(result) { ImageCodec.toBitmap(result).asImageBitmap() }
                    Image(preview, "Result", Modifier.size(128.dp), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None)
                } else Text("Move the dots to form a square.", color = ForgeColors.Muted)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton(target.label, primary = false) { choosing = true }
                    ForgeButton("Add", enabled = result != null) {
                        picked = picked + (target to result!!)
                        navigator.notify("${target.label} added")
                    }
                }
            }
            Text("Brightness", color = ForgeColors.Muted)
            Slider(brightness, { brightness = it }, valueRange = 0.6f..1.8f)
            if (items) {
                Text("Background removal (raise until the slot disappears)", color = ForgeColors.Muted)
                Slider(tolerance, { tolerance = it }, valueRange = 0f..150f)
            }
        }

        if (picked.isNotEmpty()) {
            Text("In your pack (tap to remove)", color = ForgeColors.Text)
            picked.forEach { (what, img) ->
                ForgeCard(Modifier.fillMaxWidth(), onClick = { picked = picked - what }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val small = remember(img) { ImageCodec.toBitmap(img).asImageBitmap() }
                        Image(small, null, Modifier.size(40.dp), filterQuality = FilterQuality.None, contentScale = ContentScale.FillBounds)
                        Text("   ${what.label}", color = ForgeColors.Text)
                    }
                }
            }
            ForgeButton("Make my pack (${picked.size})", Modifier.fillMaxWidth(), enabled = !busy) { naming = true }
        }
    }

    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text("What is it?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (if (items) Extract.ITEMS else Extract.BLOCKS).forEach { t ->
                    TextButton(onClick = { target = t; choosing = false }, modifier = Modifier.fillMaxWidth()) { Text(t.label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }) { Text("Close") } }
    )

    if (naming) {
        var name by remember { mutableStateOf("My screenshot pack") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Name your pack") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                    naming = false
                    scope.launch {
                        busy = true
                        val chosen = picked
                        runCatching {
                            val project = vm.createProject(name.trim(), "Made from a screenshot",
                                PackType.RESOURCE, MinecraftVersion.CURRENT)
                            withContext(Dispatchers.IO) {
                                chosen.forEach { (what, img) ->
                                    vm.container.projects.importBytes(project.id, what.path,
                                        ImageCodec.encodePng(img), ConflictPolicy.REPLACE)
                                }
                            }
                            vm.refresh()
                            project
                        }.onSuccess {
                            navigator.notify("Pack created. Tap Export to use it in Minecraft.")
                            navigator.push(Screen.ProjectDetail(it.id))
                        }.onFailure { navigator.notify("Could not create the pack: ${it.message}") }
                        busy = false
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } }
        )
    }
}
