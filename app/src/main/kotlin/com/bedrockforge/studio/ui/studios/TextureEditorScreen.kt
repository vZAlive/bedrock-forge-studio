package com.bedrockforge.studio.ui.studios

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.imaging.ImageMath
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
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.projects.forgeFieldColors
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import com.bedrockforge.studio.ui.theme.springPress
import kotlinx.coroutines.launch
import java.io.File

enum class EditorTool(val label: String) {
    BRUSH("Brush"), ERASER("Erase"), FILL("Fill"), EYEDROPPER("Pick"), SELECT("Select")
}

private val PALETTE = listOf(
    -0x1000000, -0x1F1F1F, -0x333333, -0x555555, -0x7F7F7F, -0xB3B3B3, -0x1, -0x100,
    0xFFFF0000.toInt(), 0xFFFF8A00.toInt(), 0xFFFFD600.toInt(), 0xFF22C55E.toInt(),
    0xFF22D3EE.toInt(), 0xFF3B82F6.toInt(), 0xFFA855F7.toInt(), 0xFFFF69B4.toInt()
)

@Composable
fun TextureEditorScreen(
    vm: ForgeViewModel,
    navigator: AppNavigator,
    projectId: String,
    initialPath: String?,
    picker: DocumentPicker
) {
    val scope = rememberCoroutineScope()
    var image by remember(projectId, initialPath) {
        val file = if (initialPath != null) vm.container.projects.packFile(projectId, initialPath) else null
        val loaded = runCatching { file?.inputStream()?.use { ImageCodec.decode(it.readBytes()) } }.getOrNull()
        mutableStateOf(loaded ?: PngCodec.Image(16, 16, IntArray(16 * 16) { 0 }))
    }
    var path by remember { mutableStateOf(initialPath ?: "textures/items/custom_texture.png") }
    var tool by remember { mutableStateOf(EditorTool.BRUSH) }
    var color by remember { mutableIntStateOf(0xFF22D3EE.toInt()) }
    var brushRadius by remember { mutableIntStateOf(1) }
    var zoom by remember { mutableFloatStateOf(14f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var showGrid by remember { mutableStateOf(true) }
    var selection by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var resizeDialog by remember { mutableStateOf(false) }
    val undo = remember(projectId, initialPath) { ArrayDeque<PngCodec.Image>(30) }
    val redo = remember(projectId, initialPath) { ArrayDeque<PngCodec.Image>(30) }
    var strokeActive by remember { mutableStateOf(false) }

    fun pushUndo() {
        undo.addLast(PngCodec.Image(image.width, image.height, image.pixels.copyOf()))
        if (undo.size > 30) undo.removeFirst()
        redo.clear()
    }

    fun commit(next: PngCodec.Image) {
        image = next
        version++
    }

    fun mutate(recordUndo: Boolean = true, operation: (IntArray, Int, Int) -> Unit) {
        if (recordUndo) pushUndo()
        val copy = image.pixels.copyOf()
        operation(copy, image.width, image.height)
        commit(PngCodec.Image(image.width, image.height, copy))
    }

    fun toImageCoord(pos: Offset): Offset = (pos - pan) / zoom

    fun applyAt(pos: Offset, previous: Offset?) {
        val ix = toImageCoord(pos).x.toInt()
        val iy = toImageCoord(pos).y.toInt()
        when (tool) {
            EditorTool.EYEDROPPER -> {
                if (ix in 0 until image.width && iy in 0 until image.height) {
                    val picked = image.pixels[iy * image.width + ix]
                    if (ImageMath.alpha(picked) > 0) color = picked or (0xFF shl 24).toInt()
                }
            }
            EditorTool.FILL -> {
                if (ix in 0 until image.width && iy in 0 until image.height) {
                    mutate { p, w, h -> ImageMath.floodFill(p, w, h, ix, iy, color) }
                }
            }
            EditorTool.BRUSH, EditorTool.ERASER -> {
                val record = !strokeActive
                if (previous != null) {
                    val px = toImageCoord(previous).x.toInt()
                    val py = toImageCoord(previous).y.toInt()
                    mutate(recordUndo = record) { p, w, h ->
                        ImageMath.drawLine(p, w, h, px, py, ix, iy, brushRadius, color, tool == EditorTool.ERASER)
                    }
                } else {
                    mutate(recordUndo = record) { p, w, h ->
                        ImageMath.drawBrush(p, w, h, ix, iy, brushRadius, color, tool == EditorTool.ERASER)
                    }
                }
            }
            EditorTool.SELECT -> {
                selection = androidx.compose.ui.geometry.Rect(
                    minOf(previous?.x?.toInt() ?: ix, ix).toFloat(),
                    minOf(previous?.y?.toInt() ?: iy, iy).toFloat(),
                    (maxOf(previous?.x?.toInt() ?: ix, ix) + 1).toFloat(),
                    (maxOf(previous?.y?.toInt() ?: iy, iy) + 1).toFloat()
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ForgeTopBar("Texture Editor", "$path · ${image.width}×${image.height}", onBack = { navigator.pop() })
        }

        item {
            ForgeChipRow(EditorTool.entries.map { it.label }, tool.name) { label ->
                tool = EditorTool.valueOf(label)
                if (tool != EditorTool.SELECT) selection = null
            }
        }

        item {
            val bitmap = remember(version, image.width, image.height) {
                val b = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
                b.setPixels(image.pixels, 0, image.width, 0, 0, image.width, image.height)
                b.asImageBitmap()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ForgeColors.Base)
                    .border(1.dp, ForgeColors.Border, RoundedCornerShape(16.dp))
                    .onSizeChanged { size -> if (pan == Offset.Zero) pan = Offset(size.width / 2f - image.width * zoom / 2f, size.height / 2f - image.height * zoom / 2f) }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var last = down.position
                            var multi = false
                            strokeActive = false
                            do {
                                val event = awaitPointerEvent()
                                val changes = event.changes
                                if (changes.size >= 2) {
                                    multi = true
                                    strokeActive = false
                                    val c0 = changes[0]; val c1 = changes[1]
                                    val prevDist = (c0.previousPosition - c1.previousPosition).getDistance()
                                    val curDist = (c0.position - c1.position).getDistance()
                                    if (prevDist > 0f) zoom = (zoom * curDist / prevDist).coerceIn(1f, 48f)
                                    val prevCenter = (c0.previousPosition + c1.previousPosition) / 2f
                                    val curCenter = (c0.position + c1.position) / 2f
                                    pan += curCenter - prevCenter
                                    changes.forEach { it.consume() }
                                    last = curCenter
                                } else if (changes.size == 1) {
                                    val c = changes[0]
                                    if (!multi && c.pressed && c.position != c.previousPosition) {
                                        if (tool == EditorTool.BRUSH || tool == EditorTool.ERASER) {
                                            strokeActive = true
                                            applyAt(c.position, last)
                                        } else if (tool == EditorTool.SELECT) {
                                            val a = toImageCoord(last)
                                            val b = toImageCoord(c.position)
                                            selection = androidx.compose.ui.geometry.Rect(
                                                minOf(a.x, b.x), minOf(a.y, b.y),
                                                maxOf(a.x, b.x) + 1, maxOf(a.y, b.y) + 1
                                            )
                                        }
                                    }
                                    last = c.position
                                    c.consume()
                                }
                            } while (event.changes.any { it.pressed })
                            strokeActive = false
                        }
                    }
                    .pointerInput(tool) {
                        detectTapGestures(
                            onTap = { pos ->
                                if (tool == EditorTool.BRUSH || tool == EditorTool.ERASER || tool == EditorTool.FILL || tool == EditorTool.EYEDROPPER) {
                                    applyAt(pos, null)
                                } else if (tool == EditorTool.SELECT) {
                                    val p = toImageCoord(pos)
                                    selection = androidx.compose.ui.geometry.Rect(p.x, p.y, p.x + 1, p.y + 1)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val accentColor = LocalForgeTheme.current.accent.primary
            Canvas(Modifier.fillMaxSize()) {
                    val left = pan.x
                    val top = pan.y
                    val w = image.width * zoom
                    val h = image.height * zoom
                    for (y in 0 until 12) for (x in 0 until 12) {
                        if ((x + y) % 2 == 0) {
                            drawRect(Color(0xFF1A2030), Offset(left + x * w / 12, top + y * h / 12), Size(w / 12, h / 12))
                        }
                    }
                    drawImage(bitmap, dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()), dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()))
                    if (showGrid && zoom >= 6f) {
                        for (x in 0..image.width) {
                            drawLine(Color(0x44FFFFFF), Offset(left + x * zoom, top),
                                Offset(left + x * zoom, top + h), strokeWidth = 0.7f)
                        }
                        for (y in 0..image.height) {
                            drawLine(Color(0x44FFFFFF), Offset(left, top + y * zoom),
                                Offset(left + w, top + y * zoom), strokeWidth = 0.7f)
                        }
                    }
                    val sel = selection
                    if (sel != null) {
                        drawRect(
                            color = accentColor,
                            topLeft = Offset(left + sel.left * zoom, top + sel.top * zoom),
                            size = Size((sel.right - sel.left) * zoom, (sel.bottom - sel.top) * zoom),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
                        )
                    }
                    drawRect(Color(0x66FFFFFF), Offset(left, top), Size(w, h),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f))
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ForgeButton("Undo", icon = Icons.Default.Undo, primary = false,
                    enabled = undo.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    if (undo.isNotEmpty()) {
                        redo.addLast(image)
                        commit(undo.removeLast())
                    }
                }
                ForgeButton("Redo", icon = Icons.Default.Redo, primary = false,
                    enabled = redo.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    if (redo.isNotEmpty()) {
                        undo.addLast(image)
                        commit(redo.removeLast())
                    }
                }
                ForgeButton("Grid", primary = false, enabled = false, modifier = Modifier.weight(0.8f)) {
                    showGrid = !showGrid
                }
            }
        }

        item {
            ForgeCard {
                SectionHeader("Color & Brush", "Pixel-art friendly")
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                            .background(Color(color))
                            .border(2.dp, ForgeColors.Border, RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Brush size: $brushRadius px", color = ForgeColors.Text, fontSize = 12.sp)
                        Slider(value = brushRadius.toFloat(), onValueChange = { brushRadius = it.toInt().coerceIn(0, 8) },
                            valueRange = 0f..8f, steps = 7)
                    }
                }
                Spacer(Modifier.height(8.dp))
                for (row in PALETTE.chunked(8)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { c ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(c))
                                    .border(if (c == color) 2.dp else 1.dp,
                                        if (c == color) ForgeColors.Text else ForgeColors.Border,
                                        RoundedCornerShape(8.dp))
                                    .springPress(onClick = {
                                        color = c; tool = EditorTool.BRUSH
                                    })
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Slider(value = ((color ushr 24) and 0xFF).toFloat(),
                    onValueChange = { a -> color = ((a.toInt() and 0xFF) shl 24) or (color and 0xFFFFFF) },
                    valueRange = 0f..255f)
                Text("Alpha: ${(color ushr 24) and 0xFF}", color = ForgeColors.Muted, fontSize = 11.sp)
            }
        }

        item {
            SectionHeader("Transform", "Crop, rotate, flip, resize")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ForgeButton("Rotate", icon = Icons.Default.RotateRight, primary = false,
                    modifier = Modifier.weight(1f)) {
                    pushUndo()
                    val (p, w, h) = ImageMath.rotate90(image.pixels, image.width, image.height, true)
                    commit(PngCodec.Image(w, h, p))
                }
                ForgeButton("Flip H", icon = Icons.Default.Flip, primary = false,
                    modifier = Modifier.weight(1f)) {
                    mutate { p, w, h -> System.arraycopy(ImageMath.flip(p, w, h, true), 0, p, 0, p.size) }
                }
                ForgeButton("Flip V", icon = Icons.Default.Flip, primary = false,
                    modifier = Modifier.weight(1f)) {
                    mutate { p, w, h -> System.arraycopy(ImageMath.flip(p, w, h, false), 0, p, 0, p.size) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ForgeButton("Crop Sel.", icon = Icons.Default.Crop, primary = false,
                    enabled = selection != null, modifier = Modifier.weight(1f)) {
                    val sel = selection ?: return@ForgeButton
                    pushUndo()
                    val (p, w, h) = ImageMath.crop(image.pixels, image.width, image.height,
                        sel.left.toInt(), sel.top.toInt(), sel.right.toInt().coerceAtMost(image.width),
                        sel.bottom.toInt().coerceAtMost(image.height))
                    selection = null
                    commit(PngCodec.Image(w, h, p))
                }
                ForgeButton("Resize", icon = Icons.Default.ZoomIn, primary = false,
                    modifier = Modifier.weight(1f)) { resizeDialog = true }
                ForgeButton("Clear", icon = Icons.Default.Delete, primary = false,
                    modifier = Modifier.weight(1f)) {
                    mutate { p, _, _ -> p.fill(0) }
                }
            }
        }

        item {
            SectionHeader("File", "Save into project or export")
            OutlinedTextField(
                value = path, onValueChange = { path = it },
                label = { Text("Project asset path") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ForgeButton("Save PNG", icon = Icons.Default.Save, modifier = Modifier.weight(1f)) {
                    runCatching {
                        val safe = com.bedrockforge.engine.pack.ArchiveUtil.sanitizePath(path)
                            ?: throw IllegalArgumentException("Invalid path")
                        vm.container.projects.importBytes(projectId, safe,
                            ImageCodec.encodePng(image),
                            com.bedrockforge.engine.model.ConflictPolicy.REPLACE)
                        vm.refresh()
                        navigator.notify("Saved $safe")
                    }.onFailure { navigator.notify("Save failed: ${it.message}") }
                }
                ForgeButton("Import", icon = Icons.Default.Upload, primary = false,
                    modifier = Modifier.weight(1f)) {
                    picker.pickOne(DocumentPicker.IMAGE_TYPES) { uri ->
                        scope.launch {
                            runCatching {
                                val loaded = vm.container.projects.sanitizeFileName(DocumentPicker.fileName(vm.appContext, uri))
                                val bytes = vm.readBytes(vm.appContext, uri)
                                pushUndo()
                                commit(ImageCodec.decode(bytes))
                                path = "textures/items/$loaded"
                                navigator.notify("Loaded $loaded")
                            }.onFailure { navigator.notify("Load failed: ${it.message}") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("png", "jpg", "webp").forEach { ext ->
                    ForgeButton("Export $ext", icon = Icons.Default.Download, primary = false,
                        modifier = Modifier.weight(1f)) {
                        val format = ImageCodec.formatForExtension(ext)
                        val bytes = ImageCodec.compress(image, format)
                        vm.container.exporter.exportAsset(path, bytes, path.substringAfterLast('/'))
                        navigator.notify("Exported $ext to Downloads")
                    }
                }
            }
        }
    }

    if (resizeDialog) {
        var nw by remember { mutableIntStateOf(image.width) }
        var nh by remember { mutableIntStateOf(image.height) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { resizeDialog = false },
            title = { Text("Resize (nearest-neighbor)", color = ForgeColors.Text) },
            text = {
                Column {
                    OutlinedTextField(value = nw.toString(), onValueChange = { nw = it.toIntOrNull() ?: nw },
                        label = { Text("Width") }, colors = forgeFieldColors())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = nh.toString(), onValueChange = { nh = it.toIntOrNull() ?: nh },
                        label = { Text("Height") }, colors = forgeFieldColors())
                }
            },
            confirmButton = {
                ForgeButton("Apply") {
                    if (nw in 1..1024 && nh in 1..1024) {
                        pushUndo()
                        commit(PngCodec.Image(nw, nh, ImageMath.resizeNearest(image.pixels, image.width, image.height, nw, nh)))
                    }
                    resizeDialog = false
                }
            },
            dismissButton = { ForgeButton("Cancel", primary = false) { resizeDialog = false } },
            containerColor = ForgeColors.Surface
        )
    }
}

@Composable
private fun ForgeChipRow(items: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            ForgeChip(item, item == selected, onClick = { onSelect(item) })
        }
    }
}
