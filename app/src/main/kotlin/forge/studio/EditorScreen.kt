package forge.studio

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import forge.core.History
import forge.core.Pixels
import kotlin.math.floor
import kotlin.math.roundToInt

private enum class Tool(val label: String) { BRUSH("Brush"), ERASE("Eraser"), FILL("Fill"), PICK("Picker"), SELECT("Select"), MOVE("Pan") }

private val SWATCHES = listOf(0xFF000000, 0xFFFFFFFF, 0xFF7F7F7F, 0xFFC62828, 0xFFFF8F00, 0xFFFFEB3B,
    0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA, 0xFF6D4C41, 0xFFF48FB1).map { it.toInt() }

/** Edits a copy. Saving always creates a new library asset; the original is never changed. */
@Composable
fun EditorScreen(model: ForgeViewModel, asset: Asset, onClose: () -> Unit) {
    var image by remember(asset.id) { mutableStateOf<Pixels?>(null) }
    var failure by remember(asset.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(asset.id) {
        try {
            image = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                Bitmaps.load(model.repo.file(asset), 512, false)
            }
        } catch (e: Exception) {
            failure = e.message
        }
    }
    var dirty by remember(asset.id) { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    fun leave() { if (dirty) confirmDiscard = true else onClose() }
    BackHandler { leave() }
    if (confirmDiscard) FormDialog("Discard unsaved changes?", "Discard", { confirmDiscard = false }, onClose) {
        Text("Use Save copy to keep your edits.")
    }
    val loaded = image
    if (loaded == null) {
        Column(Modifier.padding(16.dp)) {
            TextButton(onClick = onClose) { Text("‹ Back") }
            if (failure == null) CircularProgressIndicator() else Text(failure!!)
        }
        return
    }

    val history = remember(asset.id) { History() }
    var version by remember { mutableIntStateOf(0) } // bumped after in-place edits
    var tool by remember { mutableStateOf(Tool.BRUSH) }
    var color by remember { mutableIntStateOf(SWATCHES[0]) }
    var brush by remember { mutableIntStateOf(1) }
    var zoom by remember { mutableFloatStateOf(0f) } // 0 = fit
    var pan by remember { mutableStateOf(Offset.Zero) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var selection by remember { mutableStateOf<Pair<IntOffset, IntOffset>?>(null) }
    var grid by remember { mutableStateOf(true) }
    var resizing by remember { mutableStateOf(false) }

    fun scale(p: Pixels) = if (zoom > 0f) zoom else minOf(view.width / p.width.toFloat(), view.height / p.height.toFloat()) * 0.9f
    fun origin(p: Pixels, s: Float) = Offset((view.width - p.width * s) / 2, (view.height - p.height * s) / 2) + pan

    fun edit(operation: (Pixels) -> Pixels) {
        val current = image ?: return
        history.record(current)
        image = operation(current)
        selection = null; dirty = true; version++
    }

    val exportPng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) model.run({ exportImage(image!!, uri, Bitmap.CompressFormat.PNG) }) { model.message = "Image exported" }
    }
    val exportJpg = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        if (uri != null) model.run({ exportImage(image!!, uri, Bitmap.CompressFormat.JPEG) }) { model.message = "Image exported" }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { leave() }) { Text("‹ Back") }
            TextButton(onClick = { model.run({ saveImage(image!!, asset) }) { dirty = false; model.message = "Saved as a new library asset" } }) { Text("Save copy") }
            TextButton(enabled = version >= 0 && history.canUndo, onClick = { image = history.undo(image!!); selection = null; dirty = true; version++ }) { Text("Undo") }
            TextButton(enabled = version >= 0 && history.canRedo, onClick = { image = history.redo(image!!); selection = null; dirty = true; version++ }) { Text("Redo") }
            TextButton(onClick = { exportPng.launch(asset.name.substringBeforeLast('.') + ".png") }) { Text("PNG") }
            TextButton(onClick = { exportJpg.launch(asset.name.substringBeforeLast('.') + ".jpg") }) { Text("JPG") }
        }

        // Rebuilt only when pixels change, not on every pan or zoom frame.
        val shown = remember(image, version) { Bitmaps.toImage(image!!) }
        Canvas(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().background(Color(0xFF0B0C10))
                .onSizeChanged { view = it }
                .pointerInput(asset.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun pixel(o: Offset): IntOffset {
                            val p = image!!; val s = scale(p); val at = origin(p, s)
                            return IntOffset(floor((o.x - at.x) / s).toInt(), floor((o.y - at.y) / s).toInt())
                        }
                        val start = pixel(down.position)
                        var last = start
                        var multi = false
                        var painted = false
                        var moved = false
                        // Records undo state once, only when a stroke really changes something.
                        fun paint(to: IntOffset) {
                            val p = image!!
                            if (!painted) { history.record(p); painted = true; dirty = true }
                            p.stroke(last.x, last.y, to.x, to.y, if (tool == Tool.ERASE) 0 else color, brush)
                            version++
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val down2 = event.changes.count { it.pressed }
                            if (down2 == 0) break
                            if (down2 > 1 || tool == Tool.MOVE) {
                                multi = multi || down2 > 1
                                val p = image!!
                                val old = scale(p)
                                zoom = (old * event.calculateZoom()).coerceIn(0.5f, 96f)
                                pan += event.calculatePan()
                            } else if (!multi) {
                                val change = event.changes.first { it.pressed }
                                if (change.positionChanged()) {
                                    moved = true
                                    val now = pixel(change.position)
                                    if (tool == Tool.BRUSH || tool == Tool.ERASE) paint(now)
                                    if (tool == Tool.SELECT) selection = start to now
                                    last = now
                                }
                            }
                            event.changes.forEach { it.consume() }
                        }
                        // A plain tap.
                        if (!multi && !moved) {
                            val p = image!!
                            when (tool) {
                                Tool.BRUSH, Tool.ERASE -> paint(start)
                                Tool.FILL -> if (p.inside(start.x, start.y)) edit { it.copy().apply { fill(start.x, start.y, color) } }
                                Tool.PICK -> if (p.inside(start.x, start.y)) { color = p[start.x, start.y]; tool = Tool.BRUSH }
                                Tool.SELECT -> selection = null
                                Tool.MOVE -> {}
                            }
                        }
                    }
                }
        ) {
            val p = image!!
            val frame = version // redraw when pixels change in place
            val s = scale(p); val at = origin(p, s)
            val w = p.width * s; val h = p.height * s
            // transparency checkerboard
            val cell = 12.dp.toPx()
            var y = 0
            while (frame >= 0 && y * cell < h) {
                var x = 0
                while (x * cell < w) {
                    drawRect(if ((x + y) % 2 == 0) Color(0xFF3A3C44) else Color(0xFF2A2C33),
                        at + Offset(x * cell, y * cell), Size(minOf(cell, w - x * cell), minOf(cell, h - y * cell)))
                    x++
                }
                y++
            }
            drawImage(shown, dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()),
                dstSize = IntSize(w.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.None)
            if (grid && s >= 8f) {
                val line = Color(0x40FFFFFF)
                for (i in 0..p.width) drawLine(line, at + Offset(i * s, 0f), at + Offset(i * s, h))
                for (i in 0..p.height) drawLine(line, at + Offset(0f, i * s), at + Offset(w, i * s))
            }
            selection?.let { (a, b) ->
                drawRect(Color.White, at + Offset(minOf(a.x, b.x) * s, minOf(a.y, b.y) * s),
                    Size((kotlin.math.abs(a.x - b.x) + 1) * s, (kotlin.math.abs(a.y - b.y) + 1) * s), style = Stroke(2.dp.toPx()))
            }
        }

        Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tool.values().forEach { t ->
                val tint by animateColorAsState(if (tool == t) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "tool")
                Springy({ tool = t }, colors = listOf(tint, tint)) { Text(t.label) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(color)).border(3.dp, MaterialTheme.colorScheme.primary, CircleShape))
            SWATCHES.forEach { c -> Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c)).clickable { color = c }) }
        }
        var hex by remember(color) { mutableStateOf("%08X".format(color)) }
        OutlinedTextField(hex, { text ->
            hex = text.take(8)
            if (hex.length == 8) hex.toLongOrNull(16)?.let { color = it.toInt() }
        }, Modifier.padding(horizontal = 8.dp).fillMaxWidth(), label = { Text("Colour (AARRGGBB)") }, singleLine = true)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            TextButton(onClick = { brush = brush % 4 + 1 }) { Text("Size $brush") }
            TextButton(onClick = { grid = !grid }) { Text(if (grid) "Grid on" else "Grid off") }
            TextButton(onClick = { zoom = 0f; pan = Offset.Zero }) { Text("Fit") }
            TextButton(onClick = { edit { it.flipHorizontal() } }) { Text("Flip ↔") }
            TextButton(onClick = { edit { it.flipVertical() } }) { Text("Flip ↕") }
            TextButton(onClick = { edit { it.rotateClockwise() } }) { Text("Rotate") }
            TextButton(enabled = selection != null, onClick = { selection?.let { (a, b) -> edit { it.crop(a.x, a.y, b.x, b.y) } } }) { Text("Crop") }
            TextButton(onClick = { resizing = true }) { Text("Resize") }
        }
    }

    if (resizing) {
        var w by remember { mutableStateOf(loaded.width.toString()) }
        var h by remember { mutableStateOf(loaded.height.toString()) }
        val nw = w.toIntOrNull()?.takeIf { it in 1..512 }
        val nh = h.toIntOrNull()?.takeIf { it in 1..512 }
        FormDialog("Resize (1 to 512)", "Resize", { resizing = false }, {
            resizing = false
            edit { it.resize(nw!!, nh!!) }
        }, nw != null && nh != null) {
            Field(w, "Width") { w = it }
            Field(h, "Height") { h = it }
        }
    }
}
