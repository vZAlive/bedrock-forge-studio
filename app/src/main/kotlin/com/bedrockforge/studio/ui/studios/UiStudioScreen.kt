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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Upload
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.json.StrictJson
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.Screen
import com.bedrockforge.studio.ui.components.AssetThumb
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.projects.JsonEditorSheet
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun UiStudioScreen(
    vm: ForgeViewModel,
    navigator: AppNavigator,
    projectId: String,
    picker: DocumentPicker
) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var editUiDefs by remember { mutableStateOf(false) }
    val uiAssets = remember(version, vm.projects.value) {
        vm.container.projects.listAssets(projectId).filter { it.category == AssetCategory.UI }
    }
    val hotbar = uiAssets.firstOrNull { it.name.contains("hotbar", true) }
    val crosshair = uiAssets.firstOrNull { it.name.contains("crosshair", true) }
    val hotbarBmp = remember(version, hotbar?.sourcePath) {
        hotbar?.let { runCatching { ImageCodec.toBitmap(ImageCodec.decode(File(it.sourcePath).readBytes())) }.getOrNull() }
    }
    val crosshairBmp = remember(version, crosshair?.sourcePath) {
        crosshair?.let { runCatching { ImageCodec.toBitmap(ImageCodec.decode(File(it.sourcePath).readBytes())) }.getOrNull() }
    }
    val uiDefsFile = File(vm.container.projects.projectDir(projectId), "assets/textures/ui/_ui_defs.json")

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ForgeTopBar("UI & HUD Studio", "Interface textures & UI definitions", onBack = { navigator.pop() }) }

        item {
            ForgeCard(accent = true) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Info, null, tint = LocalForgeTheme.current.accent.primary,
                        modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Texture swaps vs UI systems", color = ForgeColors.Text,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Replacing hotbar.png, heart.png, hunger.png or crosshair.png is texture-only. Changing element positions, sizes or behavior requires _ui_defs.json and JSON UI tree edits.",
                            color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                }
            }
        }

        item { SectionHeader("HUD Preview", "Shows imported hotbar & crosshair if present") }
        item {
            Box(
                Modifier.fillMaxWidth().height(180.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2C4A32))
                    .border(1.dp, ForgeColors.Border, RoundedCornerShape(14.dp))
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val barW = size.width * 0.86f
                    val barH = 40.dp.toPx()
                    val left = (size.width - barW) / 2
                    val top = size.height - barH - 14.dp.toPx()
                    if (hotbarBmp != null) {
                        drawImage(hotbarBmp.asImageBitmap(), dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()), dstSize = androidx.compose.ui.unit.IntSize(barW.toInt(), barH.toInt()))
                    } else {
                        drawRect(Color(0x88000000), Offset(left, top), Size(barW, barH))
                        for (i in 0 until 9) {
                            drawRect(Color(0x55FFFFFF),
                                Offset(left + i * (barW / 9) + 3, top + 3),
                                Size(barW / 9 - 6, barH - 6))
                        }
                    }
                    val cb = crosshairBmp
                    if (cb != null) {
                        drawImage(cb.asImageBitmap(),
                            dstOffset = androidx.compose.ui.unit.IntOffset((size.width / 2 - 10).toInt(), (size.height / 2 - 26.dp.toPx() - 10).toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(20, 20))
                    } else {
                        drawLine(Color.White.copy(alpha = 0.85f),
                            Offset(size.width / 2 - 7, size.height / 2 - 26.dp.toPx()),
                            Offset(size.width / 2 + 7, size.height / 2 - 26.dp.toPx()), strokeWidth = 2f)
                        drawLine(Color.White.copy(alpha = 0.85f),
                            Offset(size.width / 2, size.height / 2 - 26.dp.toPx() - 7),
                            Offset(size.width / 2, size.height / 2 - 26.dp.toPx() + 7), strokeWidth = 2f)
                    }
                }
                Text("Preview only · in-game layout depends on Bedrock UI definitions",
                    color = Color.White.copy(alpha = 0.7f), fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
            }
        }

        item {
            ForgeButton("Import UI Textures", icon = Icons.Default.Upload, modifier = Modifier.fillMaxWidth()) {
                picker.pickMany(DocumentPicker.IMAGE_TYPES) { uris ->
                    scope.launch {
                        var count = 0
                        val errs = mutableListOf<String>()
                        uris.forEach { uri ->
                            runCatching {
                                val name = DocumentPicker.fileName(vm.appContext, uri)
                                val img = ImageCodec.decode(vm.readBytes(vm.appContext, uri))
                                val safe = vm.container.projects.sanitizeFileName(name)
                                vm.container.projects.importBytes(projectId, "textures/ui/$safe",
                                    ImageCodec.encodePng(img), ConflictPolicy.REPLACE)
                                count++
                            }.onFailure { errs += it.message ?: "Error" }
                        }
                        version++
                        navigator.notify("Imported $count UI asset(s)" + if (errs.isNotEmpty()) " · ${errs.first()}" else "")
                    }
                }
            }
        }

        item {
            ForgeCard(onClick = { editUiDefs = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Description, null, tint = LocalForgeTheme.current.accent.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("_ui_defs.json", color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Declares which JSON UI screens are used", color = ForgeColors.Muted, fontSize = 10.sp)
                    }
                    StatusPill(if (uiDefsFile.isFile) "PRESENT" else "OPTIONAL",
                        if (uiDefsFile.isFile) ForgeColors.Success else ForgeColors.Subtle)
                }
            }
        }

        item { SectionHeader("UI Assets", "${uiAssets.size} imported") }
        if (uiAssets.isEmpty()) {
            item {
                Text("No UI textures imported yet. Try hotbar.png, heart.png, hunger.png or crosshair.png.",
                    color = ForgeColors.Muted, fontSize = 12.sp)
            }
        }
        items(uiAssets, key = { it.relativePath }) { asset ->
            ForgeCard(onClick = { navigator.push(Screen.TextureEditor(projectId, asset.relativePath)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssetThumb(File(asset.sourcePath).takeIf { it.isFile }, modifier = Modifier.size(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(asset.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("${asset.width}×${asset.height} · ${asset.relativePath}",
                            color = ForgeColors.Muted, fontSize = 10.sp)
                    }
                    StatusPill("Texture", LocalForgeTheme.current.accent.primary)
                }
            }
        }
    }

    if (editUiDefs) {
        val initial = if (uiDefsFile.isFile) uiDefsFile.readText() else
            "{\n  \"ui_defs\": []\n}\n"
        JsonEditorSheet(
            content = initial,
            title = "textures/ui/_ui_defs.json",
            onSave = { text ->
                val error = StrictJson.check(text)
                if (error != null) navigator.notify("Invalid JSON at line ${error.line}: ${error.message}")
                else {
                    uiDefsFile.parentFile?.mkdirs()
                    uiDefsFile.writeText(text)
                    editUiDefs = false
                    navigator.notify("Saved _ui_defs.json")
                }
            },
            onDismiss = { editUiDefs = false }
        )
    }
}
