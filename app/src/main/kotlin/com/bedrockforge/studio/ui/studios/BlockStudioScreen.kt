package com.bedrockforge.studio.ui.studios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.pack.DefinitionStore
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.Screen
import com.bedrockforge.studio.ui.components.AssetThumb
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeChip
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.projects.JsonEditorSheet
import com.bedrockforge.studio.ui.projects.forgeFieldColors
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun BlockStudioScreen(
    vm: ForgeViewModel,
    navigator: AppNavigator,
    projectId: String,
    picker: DocumentPicker
) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var editTarget by remember { mutableStateOf<String?>(null) }
    var blockKey by remember { mutableStateOf("") }
    var missing by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedFace by remember { mutableIntStateOf(0) }
    val assets = remember(version, vm.projects.value) {
        vm.container.projects.listAssets(projectId).filter { it.category == AssetCategory.BLOCK }
    }

    fun refreshMissing() {
        val json = vm.container.projects.readDefinition(projectId, "textures/terrain_texture.json")
        val refs = runCatching { DefinitionStore.listAtlasReferences(json) }.getOrDefault(emptyList())
        missing = refs.filter { ref ->
            val candidates = listOf("$ref.png", ref)
            candidates.none { vm.container.projects.packFile(projectId, it)?.exists() == true }
        }.distinct()
    }
    remember(version) { refreshMissing() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ForgeTopBar("Block Studio", "Textures, terrain atlas & blocks.json", onBack = { navigator.pop() }) }

        item {
            ForgeCard {
                ForgeButton("Import Block Textures", icon = Icons.Default.Upload,
                    modifier = Modifier.fillMaxWidth()) {
                    picker.pickMany(DocumentPicker.IMAGE_TYPES) { uris ->
                        scope.launch {
                            var count = 0
                            val errs = mutableListOf<String>()
                            uris.forEach { uri ->
                                runCatching {
                                    val name = DocumentPicker.fileName(vm.appContext, uri)
                                    val img = ImageCodec.decode(vm.readBytes(vm.appContext, uri))
                                    val safe = vm.container.projects.sanitizeFileName(name)
                                    val key = safe.substringBeforeLast('.')
                                    val outcome = vm.container.projects.importBytes(projectId,
                                        "textures/blocks/$safe", ImageCodec.encodePng(img), ConflictPolicy.RENAME)
                                    val json = vm.container.projects.readDefinition(projectId, "textures/terrain_texture.json")
                                    val atlasKey = outcome.relativePath.substringAfterLast('/').substringBeforeLast('.')
                                    vm.container.projects.saveDefinition(projectId, "textures/terrain_texture.json",
                                        DefinitionStore.registerTerrainTexture(json, atlasKey,
                                            "textures/blocks/$atlasKey"))
                                    if (blockKey.isBlank()) blockKey = key
                                    count++
                                }.onFailure { errs += it.message ?: "Error" }
                            }
                            version++
                            navigator.notify("Imported $count block texture(s)" +
                                if (errs.isNotEmpty()) " · ${errs.first()}" else "")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton("terrain_texture.json", icon = Icons.Default.Description,
                        primary = false, modifier = Modifier.weight(1f)) {
                        editTarget = "textures/terrain_texture.json"
                    }
                    ForgeButton("blocks.json", icon = Icons.Default.Description,
                        primary = false, modifier = Modifier.weight(1f)) { editTarget = "blocks.json" }
                }
            }
        }

        item { SectionHeader("Visual Block Preview", "Top / Side / Bottom faces") }
        item {
            ForgeCard {
                val faceAssets = assets.take(3)
                val bitmaps = faceAssets.map { a ->
                    runCatching { ImageCodec.toBitmap(ImageCodec.decode(File(a.sourcePath).readBytes())) }.getOrNull()
                }
                Box(
                    Modifier.fillMaxWidth().height(190.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ForgeColors.Base)
                        .border(1.dp, ForgeColors.Border, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (bitmaps.isNotEmpty() && bitmaps[0] != null) {
                        Canvas(Modifier.size(180.dp)) {
                            val cx = size.width / 2
                            val topY = size.height * 0.14f
                            val midY = size.height * 0.42f
                            val centerY = size.height * 0.56f
                            val bottomY = size.height * 0.86f
                            val halfW = size.width * 0.38f
                            val topQuad = floatArrayOf(cx, topY, cx + halfW, midY, cx, centerY, cx - halfW, midY)
                            val leftQuad = floatArrayOf(cx - halfW, midY, cx, centerY, cx, bottomY, cx - halfW, bottomY - (centerY - midY))
                            val rightQuad = floatArrayOf(cx, centerY, cx + halfW, midY, cx + halfW, bottomY - (centerY - midY), cx, bottomY)
                            val topBmp = bitmaps.getOrNull(0)
                            val leftBmp = bitmaps.getOrNull(1) ?: topBmp
                            val rightBmp = bitmaps.getOrNull(2) ?: leftBmp
                            drawIntoCanvas { native ->
                                val paint = android.graphics.Paint().apply { isFilterBitmap = true; isDither = true }
                                fun drawFace(bitmap: android.graphics.Bitmap?, quad: FloatArray, shade: Int) {
                                    val path = Path().apply {
                                        moveTo(quad[0], quad[1]); lineTo(quad[2], quad[3])
                                        lineTo(quad[4], quad[5]); lineTo(quad[6], quad[7]); close()
                                    }
                                    drawPath(path, Color(0xFF1A2030))
                                    if (bitmap != null) {
                                        val w = bitmap.width.toFloat(); val h = bitmap.height.toFloat()
                                        val src = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
                                        val matrix = android.graphics.Matrix()
                                        matrix.setPolyToPoly(src, 0, quad, 0, 4)
                                        native.nativeCanvas.save()
                                        native.nativeCanvas.clipPath(android.graphics.Path().apply {
                                            moveTo(quad[0], quad[1]); lineTo(quad[2], quad[3])
                                            lineTo(quad[4], quad[5]); lineTo(quad[6], quad[7]); close()
                                        })
                                        native.nativeCanvas.drawBitmap(bitmap, matrix, paint)
                                        native.nativeCanvas.drawColor(shade)
                                        native.nativeCanvas.restore()
                                    }
                                }
                                drawFace(leftBmp, leftQuad, 0x33000000)
                                drawFace(rightBmp, rightQuad, 0x55000000)
                                drawFace(topBmp, topQuad, 0x10FFFFFF)
                            }
                            val outline = androidx.compose.ui.graphics.Path().apply {
                                moveTo(cx, topY); lineTo(cx + halfW, midY)
                                lineTo(cx + halfW, bottomY - (centerY - midY)); lineTo(cx, bottomY)
                                lineTo(cx - halfW, bottomY - (centerY - midY)); lineTo(cx - halfW, midY); close()
                            }
                            drawPath(outline, Color(0x66FFFFFF), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                        }
                    } else Text("Import block textures to see a 3D preview", color = ForgeColors.Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text("Uses the first 3 imported textures as Top, Side and Bottom approximations.",
                    color = ForgeColors.Subtle, fontSize = 10.sp)
            }
        }

        item {
            ForgeCard(accent = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null, tint = if (missing.isEmpty()) ForgeColors.Success else ForgeColors.Warning)
                    Spacer(Modifier.width(8.dp))
                    Text("Missing terrain references: ${missing.size}",
                        color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                if (missing.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(missing.take(10).joinToString("\n"), color = ForgeColors.Warning, fontSize = 11.sp,
                        lineHeight = 16.sp)
                }
            }
        }

        item {
            ForgeCard {
                Text("Register a block mapping in blocks.json", color = ForgeColors.Text,
                    fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = blockKey, onValueChange = { blockKey = it },
                    label = { Text("Key (e.g. mypack:ruby_block)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors()
                )
                Spacer(Modifier.height(8.dp))
                ForgeButton("Add Texture Set Mapping", enabled = blockKey.contains(":") && assets.isNotEmpty()) {
                    val texName = assets[selectedFace.coerceIn(0, assets.lastIndex)].name
                    val cur = vm.container.projects.readDefinition(projectId, "blocks.json")
                    runCatching {
                        vm.container.projects.saveDefinition(projectId, "blocks.json",
                            DefinitionStore.registerBlockMapping(cur, blockKey, texName))
                        version++
                        navigator.notify("Mapped $blockKey → $texName")
                    }.onFailure { navigator.notify("Invalid JSON: ${it.message}") }
                }
            }
        }

        item { SectionHeader("Block Textures", "${assets.size} imported") }
        items(assets, key = { it.relativePath }) { asset ->
            ForgeCard(onClick = { navigator.push(Screen.TextureEditor(projectId, asset.relativePath)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssetThumb(File(asset.sourcePath).takeIf { it.isFile }, modifier = Modifier.size(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(asset.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("${asset.width}×${asset.height} · ${asset.relativePath}",
                            color = ForgeColors.Muted, fontSize = 10.sp)
                    }
                    ForgeChip("Use as face", selectedFace == assets.indexOf(asset), onClick = { selectedFace = assets.indexOf(asset).coerceAtLeast(0) })
                    StatusPill("atlas", LocalForgeTheme.current.accent.primary)
                }
            }
        }
    }

    editTarget?.let { path ->
        JsonEditorSheet(
            content = vm.container.projects.readDefinition(projectId, path),
            title = path,
            onSave = {
                runCatching {
                    vm.container.projects.saveDefinition(projectId, path, it)
                    editTarget = null; version++
                    navigator.notify("Saved $path")
                }.onFailure { navigator.notify("Invalid JSON: ${it.message}") }
            },
            onDismiss = { editTarget = null }
        )
    }
}
