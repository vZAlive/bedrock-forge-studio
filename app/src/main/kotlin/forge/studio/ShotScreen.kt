package forge.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import forge.core.Extract
import forge.core.Pixels
import forge.core.BlockTarget

/** Corners as fractions of the screenshot: TL, TR, BR, BL. */
private val START = listOf(Offset(0.4f, 0.4f), Offset(0.6f, 0.4f), Offset(0.6f, 0.6f), Offset(0.4f, 0.6f))

@Composable
fun ShotScreen(model: ForgeViewModel, onOpenProject: (Long) -> Unit) {
    var shot by remember { mutableStateOf<Pixels?>(null) }
    var corners by remember { mutableStateOf(START) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var target by remember { mutableStateOf(Extract.TARGETS.first()) }
    var brightness by remember { mutableFloatStateOf(1f) }
    var picked by remember { mutableStateOf(mapOf<BlockTarget, Pixels>()) }
    var choosing by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({ loadScreenshot(uri) }) { shot = it; corners = START }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Screenshot to Pack", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text("1. Choose a screenshot. 2. Drag the four dots onto one block face. 3. Say which block it is and add it. Repeat, then make your pack.",
            style = MaterialTheme.typography.bodySmall)
        Button(onClick = { pick.launch(arrayOf("image/*")) }, enabled = !model.busy) { Text("Choose screenshot") }

        val p = shot
        if (p != null) {
            val image = remember(p) { Bitmaps.toImage(p) }
            val line = MaterialTheme.colorScheme.primary
            Image(image, "Screenshot", Modifier.fillMaxWidth().aspectRatio(p.width / p.height.toFloat())
                .onSizeChanged { view = it }
                // Moves the nearest dot by the finger's movement, so the finger never has to cover it.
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
                    val points = corners.map { Offset(it.x * size.width, it.y * size.height) }
                    for (i in 0 until 4) drawLine(line, points[i], points[(i + 1) % 4], 2.dp.toPx())
                    points.forEachIndexed { i, o ->
                        drawCircle(if (i == 0) Color.White else line, 5.dp.toPx(), o)
                    }
                }, contentScale = ContentScale.FillBounds)
            Text("White dot = top left of the block.", style = MaterialTheme.typography.bodySmall)

            val face = remember(p, corners, brightness) {
                val points = DoubleArray(8) { i ->
                    val c = corners[i / 2]
                    (if (i % 2 == 0) c.x * p.width else c.y * p.height).toDouble()
                }
                runCatching { Extract.face(p, points, 16, brightness.toDouble()) }.getOrNull()
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (face != null) {
                    val preview = remember(face) { Bitmaps.toImage(face) }
                    Image(preview, "Extracted texture", Modifier.size(128.dp), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None)
                } else Text("Move the dots to form a square shape.")
                Column {
                    OutlinedButton(onClick = { choosing = true }) { Text(target.label) }
                    Button(enabled = face != null, onClick = {
                        picked = picked + (target to face!!)
                        model.message = "${target.label} added"
                    }) { Text("Add block") }
                }
            }
            Text("Brightness (game shading makes side faces darker)", style = MaterialTheme.typography.labelMedium)
            Slider(brightness, { brightness = it }, valueRange = 0.6f..1.8f)
        }

        if (picked.isNotEmpty()) {
            Text("Your blocks (tap to remove)", style = MaterialTheme.typography.titleMedium)
            picked.forEach { (block, pixels) ->
                Springy({ picked = picked - block }, Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val small = remember(pixels) { Bitmaps.toImage(pixels) }
                        Image(small, null, Modifier.size(40.dp), filterQuality = FilterQuality.None, contentScale = ContentScale.FillBounds)
                        Text("  ${block.label}")
                    }
                }
            }
            Button(onClick = { naming = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) { Text("Make my pack (${picked.size})") }
        }
    }

    if (choosing) FormDialog("Which block is it?", "Close", { choosing = false }, { choosing = false }) {
        Extract.TARGETS.forEach { t ->
            TextButton(onClick = { target = t; choosing = false }, modifier = Modifier.fillMaxWidth()) { Text(t.label) }
        }
    }
    if (naming) {
        var name by remember { mutableStateOf("My screenshot pack") }
        FormDialog("Name your pack", "Create", { naming = false }, {
            naming = false
            val blocks = picked
            model.run({ packFromBlocks(name.trim(), blocks) }) { id ->
                model.message = "Pack created. Tap Export .mcpack or Open in Minecraft."
                onOpenProject(id)
            }
        }, name.isNotBlank()) {
            Field(name, "Pack name") { name = it }
        }
    }
}
