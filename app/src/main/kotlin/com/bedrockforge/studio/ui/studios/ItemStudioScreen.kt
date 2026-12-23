package com.bedrockforge.studio.ui.studios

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import kotlinx.coroutines.launch
import java.io.File

private val BACKGROUNDS = listOf(
    "Inventory" to Color(0xFFC6C6C6),
    "Dark Slot" to Color(0xFF3B3B3B),
    "Hotbar" to Color(0xFF8B8B8B),
    "Night" to Color(0xFF1E2433)
)

@Composable
fun ItemStudioScreen(
    vm: ForgeViewModel,
    navigator: AppNavigator,
    projectId: String,
    picker: DocumentPicker
) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var bgIndex by remember { mutableIntStateOf(0) }
    var categoryFilter by remember { mutableStateOf<String>("All") }
    var editJson by remember { mutableStateOf(false) }
    var customItemName by remember { mutableStateOf<String?>(null) }
    val items = remember(version, vm.projects.value) {
        vm.container.projects.listAssets(projectId).filter { it.category == AssetCategory.ITEM }
    }
    val categories = listOf("All", "Weapons", "Tools", "Food", "Materials", "Custom")
    val filtered = items.filter { item ->
        categoryFilter == "All" || inferItemCategory(item.name) == categoryFilter
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ForgeTopBar("Item Studio", "Item icons & item_texture.json", onBack = { navigator.pop() })
        }
        item {
            ForgeCard {
                ForgeButton("Import Item Textures / Icons", icon = Icons.Default.Upload,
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
                                    val shortName = safe.substringBeforeLast('.')
                                    val rel = "textures/items/$safe"
                                    vm.container.projects.importBytes(projectId, rel,
                                        ImageCodec.encodePng(img), ConflictPolicy.RENAME)
                                    val json = vm.container.projects.readDefinition(projectId, "textures/item_texture.json")
                                    vm.container.projects.saveDefinition(projectId, "textures/item_texture.json",
                                        DefinitionStore.registerItemTexture(json, shortName, "textures/items/$shortName"))
                                    count++
                                }.onFailure { errs += it.message ?: "Error" }
                            }
                            version++
                            navigator.notify("Registered $count item(s)" + if (errs.isNotEmpty()) " · ${errs.first()}" else "")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton("Edit item_texture.json", icon = Icons.Default.Description,
                        primary = false, modifier = Modifier.weight(1f)) { editJson = true }
                    ForgeButton("Open in Editor", icon = Icons.Default.Edit, primary = false,
                        modifier = Modifier.weight(1f)) { navigator.push(Screen.TextureEditor(projectId, null)) }
                }
            }
        }

        item { SectionHeader("Inventory Background Preview", BACKGROUNDS[bgIndex].first) }
        item {
            val featured = items.firstOrNull()
            val bmp = remember(version, featured?.sourcePath) {
                featured?.let { runCatching { ImageCodec.toBitmap(ImageCodec.decode(it.sourcePath.let { p -> File(p).readBytes() })) }.getOrNull() }
            }
            ForgeCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BACKGROUNDS[bgIndex].second),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        androidx.compose.foundation.Image(bmp.asImageBitmap(), "Item preview",
                            modifier = Modifier.size(96.dp))
                    } else {
                        Text("Import an item texture to preview", color = Color(0xFF333333), fontSize = 13.sp)
                    }
                    Box(
                        Modifier.align(Alignment.BottomStart).padding(10.dp)
                            .clip(RoundedCornerShape(6.dp)).background(Color(0xAA000000))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(featured?.name ?: "No item selected", color = Color.White, fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BACKGROUNDS.forEachIndexed { i, (label, color) ->
                        ForgeChip(label, i == bgIndex, onClick = { bgIndex = i })
                    }
                }
            }
        }

        item { SectionHeader("Categories", "${filtered.size} item(s)") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEach { c -> ForgeChip(c, c == categoryFilter, onClick = { categoryFilter = c }) }
            }
        }

        items(filtered, key = { it.relativePath }) { asset ->
            ForgeCard(onClick = { navigator.push(Screen.TextureEditor(projectId, asset.relativePath)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssetThumb(File(asset.sourcePath).takeIf { it.isFile }, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(asset.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${asset.relativePath} · ${asset.width}×${asset.height}",
                            color = ForgeColors.Muted, fontSize = 10.sp)
                        Text("Atlas key: ${asset.name}", color = LocalForgeTheme.current.accent.primary, fontSize = 10.sp)
                    }
                    ForgeChip("Custom?", false, onClick = { customItemName = asset.name })
                }
            }
        }

        item {
            ForgeCard(accent = true) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Info, null, tint = LocalForgeTheme.current.accent.primary,
                        modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Custom items need a Behavior Pack", color = ForgeColors.Text,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("A texture + item_texture.json entry only reskins an existing item. A genuinely new custom item requires items/<name>.json and attachables/<name>.json in a behavior pack, plus .mcaddon packaging.",
                            color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
    }

    if (editJson) {
        JsonEditorSheet(
            content = vm.container.projects.readDefinition(projectId, "textures/item_texture.json"),
            title = "textures/item_texture.json",
            onSave = {
                runCatching {
                    vm.container.projects.saveDefinition(projectId, "textures/item_texture.json", it)
                    editJson = false; version++
                    navigator.notify("Saved item_texture.json")
                }.onFailure { err -> navigator.notify("Invalid JSON: ${err.message}") }
            },
            onDismiss = { editJson = false }
        )
    }
    customItemName?.let { name ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { customItemName = null },
            title = { Text("Custom item requirements", color = ForgeColors.Text) },
            text = {
                Column {
                    Text("To make '$name' a functional custom item, add these behavior-pack files (not created by a texture alone):",
                        color = ForgeColors.Muted, fontSize = 13.sp)
                    Text("• items/$name.json\n• attachables/$name.json\n• A behavior pack manifest (type: data)\n• Export as .mcaddon",
                        color = ForgeColors.Text, fontSize = 12.sp, lineHeight = 18.sp)
                }
            },
            confirmButton = { ForgeButton("Understood") { customItemName = null } },
            containerColor = ForgeColors.Surface
        )
    }
}

private fun inferItemCategory(name: String): String = when {
    name.contains("sword", true) || name.contains("bow", true) || name.contains("axe", true) ||
        name.contains("trident", true) || name.contains("spear", true) -> "Weapons"
    name.contains("pickaxe", true) || name.contains("shovel", true) || name.contains("hoe", true) ||
        name.contains("shears", true) || name.contains("fishing", true) -> "Tools"
    name.contains("apple", true) || name.contains("bread", true) || name.contains("meat", true) ||
        name.contains("beef", true) || name.contains("chicken", true) || name.contains("cake", true) -> "Food"
    name.contains("custom", true) || name.startsWith("forge_", true) -> "Custom"
    else -> "Materials"
}
