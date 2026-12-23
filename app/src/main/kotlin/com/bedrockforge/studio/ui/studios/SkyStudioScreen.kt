package com.bedrockforge.studio.ui.studios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.imaging.ImageMath
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.engine.sky.SkyFormat
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.components.AssetThumb
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeChip
import com.bedrockforge.studio.ui.components.ForgeProgress
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val SKY_DIR = "textures/environment/overworld_cubemap"

@Composable
fun SkyStudioScreen(
    vm: ForgeViewModel,
    navigator: AppNavigator,
    projectId: String,
    picker: DocumentPicker
) {
    val scope = rememberCoroutineScope()
    val project = remember(projectId, vm.projects.value) { vm.loadProject(projectId) }
    var version by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var resolution by remember { mutableIntStateOf(128) }
    var yaw by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(0f) }
    var panoramaApproxWarning by remember { mutableStateOf<String?>(null) }
    val structure = SkyFormat.structureFor(SkyFormat.OVERWORLD_CUBEMAP, project?.targetVersion
        ?: com.bedrockforge.engine.model.MinecraftVersion.CURRENT)

    fun faceFile(index: Int): File = File(vm.container.projects.projectDir(projectId), "$SKY_DIR/cubemap_$index.png")

    fun faces(): List<PngCodec.Image?> = (0..5).map { i ->
        faceFile(i).takeIf { it.isFile }?.inputStream()?.use {
            runCatching { PngCodec.decode(it.readBytes()) }.getOrNull()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ForgeTopBar("Sky Studio", "Overworld cubemap & environment", onBack = { navigator.pop() })
        }

        item {
            ForgeCard(accent = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, null, tint = LocalForgeTheme.current.accent.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Format: ${structure.format.label}", color = ForgeColors.Text,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(8.dp))
                structure.compatibilityNotes.forEach { note ->
                    Text("• $note", color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(8.dp))
                StatusPill(if (structure.supported) "COMPATIBLE WITH MC ${project?.targetVersion?.semver ?: "1.21.0"}" else "INCOMPATIBLE VERSION",
                    if (structure.supported) ForgeColors.Success else ForgeColors.Danger)
            }
        }

        item {
            SectionHeader("360° Skybox Preview", "Drag to look around")
        }
        item {
            val loaded = remember(version) { faces() }
            SkySphereViewer(loaded, yaw, pitch,
                onDrag = { dx, dy -> yaw += dx * 0.006f; pitch = (pitch + dy * 0.006f).coerceIn(-1.3f, 1.3f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, ForgeColors.Border, RoundedCornerShape(16.dp)))
            Text("Drag horizontally/vertically to rotate the interior cubemap view.",
                color = ForgeColors.Subtle, fontSize = 10.sp)
        }

        item { SectionHeader("Cubemap Faces", "0 S · 1 E · 2 N · 3 W · 4 Up · 5 Down") }
        item {
            val faceImgs = remember(version) { faces() }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                faceImgs.chunked(3).forEachIndexed { rowIdx, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEachIndexed { colIdx, img ->
                            val index = rowIdx * 3 + colIdx
                            val bmp = remember(version, index) {
                                runCatching { img?.let { ImageCodec.toBitmap(it) } }.getOrNull()?.asImageBitmap()
                            }
                            Box(Modifier.weight(1f)) {
                                ForgeCard(onClick = {
                                    picker.pickOne(DocumentPicker.IMAGE_TYPES) { uri ->
                                        scope.launch {
                                            runCatching {
                                                val bytes = vm.readBytes(vm.appContext, uri)
                                                val decoded = ImageCodec.decode(bytes)
                                                require(decoded.width == decoded.height) { "Cubemap face must be square" }
                                                vm.container.projects.importBytes(projectId, "$SKY_DIR/cubemap_$index.png",
                                                    ImageCodec.encodePng(decoded), ConflictPolicy.REPLACE)
                                                version++
                                                navigator.notify("Replaced cubemap_$index.png")
                                            }.onFailure { navigator.notify("Import failed: ${it.message}") }
                                        }
                                    }
                                }) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            Modifier.fillMaxWidth().height(76.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(ForgeColors.Base)
                                                .border(1.dp, ForgeColors.Border, RoundedCornerShape(8.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (bmp != null) {
                                                androidx.compose.foundation.Image(bmp, "Face $index",
                                                    modifier = Modifier.fillMaxSize())
                                            } else Text("Empty", color = ForgeColors.Subtle, fontSize = 11.sp)
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Text("$index · ${SkyFormat.OVERWORLD_CUBEMAP.faceDescriptions[index]}",
                                            color = ForgeColors.Text, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        if (img != null) Text("${img.width}×${img.height}", color = ForgeColors.Muted, fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            ForgeButton("Import All Six Faces / From Pack", icon = Icons.Default.Upload,
                modifier = Modifier.fillMaxWidth()) {
                picker.pickMany(DocumentPicker.IMAGE_TYPES) { uris ->
                    scope.launch {
                        busy = "Importing sky faces…"
                        var count = 0
                        val errs = mutableListOf<String>()
                        uris.forEach { uri ->
                            runCatching {
                                val name = DocumentPicker.fileName(vm.appContext, uri)
                                val idx = Regex("cubemap[_\\-]?([0-5])").find(name)?.groupValues?.get(1)?.toInt()
                                    ?: count
                                if (idx in 0..5) {
                                    val img = ImageCodec.decode(vm.readBytes(vm.appContext, uri))
                                    require(img.width == img.height) { "$name is not square" }
                                    vm.container.projects.importBytes(projectId, "$SKY_DIR/cubemap_$idx.png",
                                        ImageCodec.encodePng(img), ConflictPolicy.REPLACE)
                                    count++
                                }
                            }.onFailure { errs += it.message ?: "Error" }
                        }
                        version++
                        busy = null
                        navigator.notify("Imported $count face(s)" + if (errs.isNotEmpty()) " · ${errs.first()}" else "")
                    }
                }
            }
        }

        item { SectionHeader("Panorama → Cubemap", "Equirectangular 2:1 or screenshot approximation") }
        item {
            ForgeCard {
                Text("Face resolution", color = ForgeColors.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(64, 128, 256, 512).forEach { res ->
                        ForgeChip("$res px", res == resolution, onClick = { resolution = res })
                    }
                }
                Spacer(Modifier.height(12.dp))
                ForgeButton("Convert 360° Equirectangular Panorama", icon = Icons.Default.ViewInAr,
                    modifier = Modifier.fillMaxWidth()) {
                    picker.pickOne(DocumentPicker.IMAGE_TYPES) { uri ->
                        scope.launch {
                            busy = "Converting panorama…"
                            runCatching {
                                val img = ImageCodec.decode(vm.readBytes(vm.appContext, uri), 4096)
                                val ratio = img.width.toFloat() / img.height
                                require(ratio in 1.7f..2.3f) {
                                    "Expected a 2:1 equirectangular panorama (found ${img.width}×${img.height}, ratio ${"%.2f".format(ratio)}). Use screenshot approximation for ordinary photos."
                                }
                                val faces = ImageMath.equirectToCubemap(img.pixels, img.width, img.height, resolution)
                                faces.forEachIndexed { i, face ->
                                    vm.container.projects.importBytes(projectId, "$SKY_DIR/cubemap_$i.png",
                                        PngCodec.encode(face, resolution, resolution), ConflictPolicy.REPLACE)
                                }
                                panoramaApproxWarning = null
                                version++
                                navigator.notify("Generated 6 cubemap faces at ${resolution}×${resolution}")
                            }.onFailure { navigator.notify("Conversion failed: ${it.message}") }
                            busy = null
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ForgeButton("Approximate from Ordinary Screenshot", icon = Icons.Default.Upload,
                    primary = false, modifier = Modifier.fillMaxWidth()) {
                    picker.pickOne(DocumentPicker.IMAGE_TYPES) { uri ->
                        scope.launch {
                            busy = "Estimating sky region…"
                            runCatching {
                                val img = ImageCodec.decode(vm.readBytes(vm.appContext, uri), 2048)
                                val faces = ImageMath.screenshotToApproxCubemap(img.pixels, img.width, img.height, resolution)
                                faces.forEachIndexed { i, face ->
                                    vm.container.projects.importBytes(projectId, "$SKY_DIR/cubemap_$i.png",
                                        PngCodec.encode(face, resolution, resolution), ConflictPolicy.REPLACE)
                                }
                                panoramaApproxWarning = "Approximation: a normal screenshot does not contain a 360° environment. The visible upper sky was extended into faces; review seams and refine in the Texture Editor."
                                version++
                                navigator.notify("Generated approximate cubemap")
                            }.onFailure { navigator.notify("Failed: ${it.message}") }
                            busy = null
                        }
                    }
                }
                panoramaApproxWarning?.let { warning ->
                    Spacer(Modifier.height(8.dp))
                    Text(warning, color = ForgeColors.Warning, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }

        item { SectionHeader("Environment Textures", "Sun, moon, stars and clouds") }
        item {
            val envNames = listOf("sun.png", "sun_vv.png", "moon.png", "stars.png", "clouds.png")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                envNames.forEach { name ->
                    val path = "textures/environment/$name"
                    ForgeCard(onClick = {
                        picker.pickOne(DocumentPicker.IMAGE_TYPES) { uri ->
                            scope.launch {
                                runCatching {
                                    val img = ImageCodec.decode(vm.readBytes(vm.appContext, uri))
                                    vm.container.projects.importBytes(projectId, path,
                                        ImageCodec.encodePng(img), ConflictPolicy.REPLACE)
                                    version++
                                    navigator.notify("Imported $name")
                                }.onFailure { navigator.notify("Failed: ${it.message}") }
                            }
                        }
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val f = File(vm.container.projects.projectDir(projectId), "assets/$path")
                            AssetThumb(f.takeIf { it.isFile }, modifier = Modifier.size(42.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(name, color = ForgeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f))
                            StatusPill(if (f.isFile) "IMPORTED" else "EMPTY",
                                if (f.isFile) ForgeColors.Success else ForgeColors.Subtle)
                        }
                    }
                }
            }
        }
    }
    if (busy != null) ForgeProgress(busy!!)
}

@Composable
private fun SkySphereViewer(
    faces: List<PngCodec.Image?>,
    yaw: Float,
    pitch: Float,
    onDrag: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalForgeTheme.current.accent
    Box(modifier.background(ForgeColors.Base)) {
        if (faces.all { it == null }) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.ViewInAr, null, tint = accent.primary.copy(alpha = 0.6f),
                        modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Import cubemap faces to preview your 360° sky",
                        color = ForgeColors.Muted, fontSize = 12.sp)
                }
            }
        } else {
            Canvas(
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                    detectDragGestures { change, dragAmount -> onDrag(dragAmount.x, dragAmount.y) }
                }
            ) {
                val step = 4
                val cy = cos(yaw); val sy = sin(yaw)
                val cp = cos(pitch); val sp = sin(pitch)
                val fov = 1.05f
                for (py in 0 until size.height.toInt() step step) {
                    val ny = (1f - 2f * py / size.height) * fov
                    for (px in 0 until size.width.toInt() step step) {
                        val nx = (2f * px / size.width - 1f) * fov * (size.width / size.height)
                        var dx = nx * cy - fov * sy
                        var dz = nx * sy + fov * cy
                        var dy = ny
                        val dy2 = dy * cp - dz * sp
                        val dz2 = dy * sp + dz * cp
                        dy = dy2; dz = dz2
                        val len = sqrt(dx * dx + dy * dy + dz * dz)
                        dx /= len; dy /= len; dz /= len
                        val ax = kotlin.math.abs(dx); val ay = kotlin.math.abs(dy); val az = kotlin.math.abs(dz)
                        val face = when {
                            ay >= ax && ay >= az -> if (dy > 0) 4 else 5
                            ax >= az -> if (dx > 0) 1 else 3
                            else -> if (dz > 0) 0 else 2
                        }
                        val img = faces[face]
                        val color = if (img != null) {
                            val pair = when (face) {
                                0 -> (dx / az + 1) / 2 to (-dy / az + 1) / 2
                                2 -> (-dx / az + 1) / 2 to (-dy / az + 1) / 2
                                1 -> (-dz / ax + 1) / 2 to (-dy / ax + 1) / 2
                                3 -> (dz / ax + 1) / 2 to (-dy / ax + 1) / 2
                                4 -> (dx / ay + 1) / 2 to (dz / ay + 1) / 2
                                else -> (dx / ay + 1) / 2 to (-dz / ay + 1) / 2
                            }
                            val ix = (pair.first * img.width).toInt().coerceIn(0, img.width - 1)
                            val iy = (pair.second * img.height).toInt().coerceIn(0, img.height - 1)
                            Color(img.pixels[iy * img.width + ix])
                        } else Color(0xFF0B0E14)
                        drawRect(color, Offset(px.toFloat(), py.toFloat()), Size(step.toFloat(), step.toFloat()))
                    }
                }
            }
        }
    }
}
