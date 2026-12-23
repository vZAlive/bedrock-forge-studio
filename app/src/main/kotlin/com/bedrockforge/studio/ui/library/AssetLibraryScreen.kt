package com.bedrockforge.studio.ui.library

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.AssetEntry
import com.bedrockforge.engine.pack.ImportedPack
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.Screen
import com.bedrockforge.studio.ui.components.AssetThumb
import com.bedrockforge.studio.ui.components.EmptyState
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeChip
import com.bedrockforge.studio.ui.components.ForgeProgress
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.projects.ConfirmDialog
import com.bedrockforge.studio.ui.projects.forgeFieldColors
import com.bedrockforge.studio.ui.projects.tint
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import com.bedrockforge.studio.ui.theme.springPress
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun AssetLibraryScreen(vm: ForgeViewModel, navigator: AppNavigator, picker: DocumentPicker) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<AssetCategory?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var importedPack by remember { mutableStateOf<ImportedPack?>(null) }
    var renameTarget by remember { mutableStateOf<AssetEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<AssetEntry?>(null) }
    var copyTarget by remember { mutableStateOf<AssetEntry?>(null) }

    val filtered = vm.library.value.filter { entry ->
        (filter == null || entry.category == filter) &&
            (query.isBlank() || entry.name.contains(query, ignoreCase = true) ||
                entry.relativePath.contains(query, ignoreCase = true))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ForgeTopBar("Asset Library", "${vm.library.value.size} reusable assets", onBack = { navigator.pop() })
        }
        item {
            ForgeCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton("Import Assets", icon = Icons.Default.Add, modifier = Modifier.weight(1f)) {
                        picker.pickMany(DocumentPicker.IMAGE_TYPES + DocumentPicker.AUDIO_TYPES) { uris ->
                            scope.launch {
                                busy = "Importing ${uris.size} asset(s)…"
                                var count = 0
                                val errs = mutableListOf<String>()
                                uris.forEach { uri ->
                                    runCatching {
                                        val name = DocumentPicker.fileName(vm.appContext, uri)
                                        val cat = com.bedrockforge.studio.core.AssetLibraryRepository
                                            .categorize(name, name.substringAfterLast('.').lowercase())
                                        vm.importIntoLibrary(vm.appContext, uri, cat)
                                        count++
                                    }.onFailure { errs += it.message ?: "Error" }
                                }
                                busy = null
                                navigator.notify("Added $count to library" +
                                    if (errs.isNotEmpty()) " · ${errs.first()}" else "")
                            }
                        }
                    }
                    ForgeButton("Import Pack", icon = Icons.Default.FolderOpen, primary = false,
                        modifier = Modifier.weight(1f)) {
                        picker.pickOne(DocumentPicker.ARCHIVE_TYPES) { uri ->
                            scope.launch {
                                busy = "Indexing pack…"
                                runCatching {
                                    val name = DocumentPicker.fileName(vm.appContext, uri)
                                    val tmp = File(vm.appContext.cacheDir, "import_${System.currentTimeMillis()}_${name.replace(Regex("[^A-Za-z0-9_.-]"), "_")}")
                                    tmp.writeBytes(vm.readBytes(vm.appContext, uri))
                                    val pack = vm.container.library.importPackArchive(tmp)
                                    tmp.delete()
                                    importedPack = pack
                                }.onFailure { navigator.notify("Import failed: ${it.message}") }
                                busy = null
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Search assets by name or path") },
                leadingIcon = { androidx.compose.material3.Icon(Icons.Default.Search, null, tint = ForgeColors.Muted) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                colors = forgeFieldColors()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ForgeChip("All", filter == null, onClick = { filter = null })
                AssetCategory.entries.forEach { cat ->
                    ForgeChip(cat.label.split(' ').first(), filter == cat, onClick = { filter = cat })
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyState(Icons.Default.FolderOpen, "No matching assets",
                    "Import individual textures/audio or an entire .mcpack / .mcaddon to index and reuse its assets.") {
                    ForgeButton("Import Asset", icon = Icons.Default.Upload) {
                        picker.pickMany(DocumentPicker.IMAGE_TYPES) { uris ->
                            scope.launch {
                                uris.forEach { uri ->
                                    val name = DocumentPicker.fileName(vm.appContext, uri)
                                    val cat = com.bedrockforge.studio.core.AssetLibraryRepository
                                        .categorize(name, name.substringAfterLast('.').lowercase())
                                    vm.importIntoLibrary(vm.appContext, uri, cat)
                                }
                                navigator.notify("Imported ${uris.size} asset(s)")
                            }
                        }
                    }
                }
            }
        }
        items(filtered, key = { it.id }) { entry ->
            ForgeCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssetThumb(File(entry.sourcePath).takeIf { it.isFile }, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold,
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.relativePath, color = ForgeColors.Muted, fontSize = 10.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (entry.sourcePack != null) {
                            Text("Source: ${entry.sourcePack}", color = ForgeColors.Subtle, fontSize = 10.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (entry.attribution != null) {
                            Text("Attribution preserved", color = ForgeColors.Success, fontSize = 10.sp)
                        }
                    }
                    StatusPill(entry.category.name, entry.category.tint())
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton("Use in Project", icon = Icons.Default.Upload,
                        modifier = Modifier.weight(1f), primary = false) { copyTarget = entry }
                    androidx.compose.material3.IconButton(onClick = { renameTarget = entry }) {
                        androidx.compose.material3.Icon(Icons.Default.Edit, "Rename", tint = ForgeColors.Muted)
                    }
                    androidx.compose.material3.IconButton(onClick = { deleteTarget = entry }) {
                        androidx.compose.material3.Icon(Icons.Default.Delete, "Delete", tint = ForgeColors.Danger)
                    }
                }
            }
        }
    }

    if (busy != null) ForgeProgress(busy!!)

    importedPack?.let { pack ->
        ImportedPackSheet(
            pack = pack,
            onDismiss = { importedPack = null },
            onExtract = { selected ->
                scope.launch {
                    busy = "Extracting ${selected.size} asset(s)…"
                    val dest = vm.container.library.rootForImportedPack()
                    val copied = com.bedrockforge.engine.pack.PackImporter.extractSelected(pack, selected, dest)
                    copied.forEach { rel ->
                        val f = File(dest, rel)
                        val cat = com.bedrockforge.studio.core.AssetLibraryRepository
                            .categorize(rel, f.extension.lowercase())
                        vm.container.library.add(f.nameWithoutExtension, f.inputStream().use { it.readBytes() }, cat,
                            f.extension.lowercase(), subFolder = File(rel).parentFile?.path ?: "",
                            sourcePack = pack.name, attribution = pack.attribution)
                    }
                    vm.refresh()
                    busy = null
                    navigator.notify("Extracted ${copied.size} asset(s) with attribution")
                }
            }
        )
    }

    renameTarget?.let { entry ->
        var newName by remember { mutableStateOf(entry.name) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename asset", color = ForgeColors.Text) },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it },
                    singleLine = true, colors = forgeFieldColors())
            },
            confirmButton = {
                ForgeButton("Save") {
                    if (vm.container.library.rename(entry.id, newName) != null) {
                        vm.refresh(); navigator.notify("Renamed")
                    }
                    renameTarget = null
                }
            },
            dismissButton = { ForgeButton("Cancel", primary = false) { renameTarget = null } },
            containerColor = ForgeColors.Surface
        )
    }
    deleteTarget?.let { entry ->
        ConfirmDialog("Delete asset?", "Remove '${entry.name}' from your library?",
            "Delete", true, onConfirm = {
                vm.container.library.delete(entry.id); vm.refresh(); deleteTarget = null
            }, onDismiss = { deleteTarget = null })
    }
    copyTarget?.let { entry ->
        CopyToProjectSheet(vm, entry, onDismiss = { copyTarget = null }, onDone = {
            copyTarget = null; navigator.notify("Copied '${entry.name}' into project")
        })
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ImportedPackSheet(
    pack: ImportedPack,
    onDismiss: () -> Unit,
    onExtract: (List<String>) -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = ForgeColors.Surface, dragHandle = null
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Indexed Pack", color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Text("${pack.name} · ${pack.assets.size} assets · MC ${pack.minEngineVersion.joinToString(".")}+",
                    color = ForgeColors.Muted, fontSize = 12.sp)
                val attr = pack.attribution
                if (attr != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("Attribution / licence preserved: ${attr.take(160)}",
                        color = ForgeColors.Success, fontSize = 11.sp)
                }
                if (pack.warnings.isNotEmpty()) {
                    Text(pack.warnings.joinToString(" · "), color = ForgeColors.Warning, fontSize = 11.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton("Select All", primary = false) { selected = pack.assets.map { it.relativePath }.toSet() }
                    ForgeButton("Extract ${selected.size}", enabled = selected.isNotEmpty()) {
                        onExtract(selected.toList())
                    }
                }
            }
            items(pack.assets.take(250), key = { it.relativePath }) { asset ->
                val isSelected = asset.relativePath in selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) ForgeColors.CardHover else ForgeColors.Card)
                        .border(1.dp,
                            if (isSelected) LocalForgeTheme.current.accent.primary else ForgeColors.Border,
                            RoundedCornerShape(12.dp))
                        .springPress(onClick = {
                            selected = if (isSelected) selected - asset.relativePath else selected + asset.relativePath
                        })
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssetThumb(File(asset.sourcePath).takeIf { it.isFile }, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(asset.name, color = ForgeColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(asset.relativePath, color = ForgeColors.Muted, fontSize = 10.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    StatusPill(asset.category.name, asset.category.tint())
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CopyToProjectSheet(
    vm: ForgeViewModel,
    entry: AssetEntry,
    onDismiss: () -> Unit,
    onDone: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = ForgeColors.Surface, dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Copy '${entry.name}' to project", color = ForgeColors.Text,
                fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Existing paths are automatically renamed to prevent silent overwrites.",
                color = ForgeColors.Muted, fontSize = 12.sp)
            if (vm.projects.value.isEmpty()) {
                Text("Create a project first.", color = ForgeColors.Warning, fontSize = 13.sp)
            }
            vm.projects.value.forEach { project ->
                ForgeCard(onClick = {
                    runCatching {
                        val bytes = File(entry.sourcePath).readBytes()
                        val rel = vm.container.projects.defaultPathFor(entry.category, entry.name)
                        vm.container.projects.importBytes(project.id, rel, bytes,
                            com.bedrockforge.engine.model.ConflictPolicy.RENAME)
                        vm.refresh()
                        onDone()
                    }.onFailure { onDismiss() }
                }) {
                    Text(project.displayName, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("${project.packType.name} · MC ${project.targetVersion.semver}",
                        color = ForgeColors.Muted, fontSize = 11.sp)
                }
            }
        }
    }
}
