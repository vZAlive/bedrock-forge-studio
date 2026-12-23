package com.bedrockforge.studio.ui.projects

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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.MinecraftVersion
import com.bedrockforge.engine.model.PackType
import com.bedrockforge.engine.model.ProjectInfo
import com.bedrockforge.engine.model.ValidationReport
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.core.Exporter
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
import com.bedrockforge.studio.ui.theme.AccentBrush
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import com.bedrockforge.studio.ui.theme.cardShape
import com.bedrockforge.studio.ui.theme.springPress
import kotlinx.coroutines.launch
import java.io.File

enum class PackTemplate(val title: String, val desc: String, val type: PackType) {
    STANDARD("Resource Pack", "Standard textures, items, blocks & UI", PackType.RESOURCE),
    SKY("Custom Sky", "Overworld cubemap & environment pack", PackType.RESOURCE),
    HD("HD Textures", "Higher resolution block & item pack", PackType.RESOURCE),
    ADDON("Add-on Base", "Resource pack + behavior pack structure", PackType.ADDON)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePackSheet(
    vm: ForgeViewModel,
    onDismiss: () -> Unit,
    onCreated: (ProjectInfo) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var packType by remember { mutableStateOf(PackType.RESOURCE) }
    var version by remember { mutableStateOf(MinecraftVersion.CURRENT) }
    var template by remember { mutableStateOf(PackTemplate.STANDARD) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ForgeColors.Surface,
        dragHandle = null
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Create New Pack", color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("Generates valid manifests, unique UUIDs and definition skeletons.",
                    color = ForgeColors.Muted, fontSize = 12.sp)
            }
            item {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Pack name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = forgeFieldColors()
                )
            }
            item {
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = forgeFieldColors()
                )
            }
            item {
                Text("Template", color = ForgeColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PackTemplate.entries.forEach { t ->
                        ForgeChip(t.title.split(' ').first(), t == template,
                            onClick = { template = t; packType = t.type })
                    }
                }
                Text(template.desc, color = ForgeColors.Subtle, fontSize = 11.sp)
            }
            item {
                Text("Pack type", color = ForgeColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PackType.RESOURCE, PackType.ADDON, PackType.BEHAVIOR).forEach { t ->
                        ForgeChip(t.name.lowercase().replaceFirstChar { it.uppercase() }, t == packType,
                            onClick = { packType = t })
                    }
                }
            }
            item {
                Text("Target Minecraft Bedrock version", color = ForgeColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MinecraftVersion.SUPPORTED.forEach { v ->
                        ForgeChip(v.semver, v == version, onClick = { version = v })
                    }
                }
            }
            item {
                ForgeButton("Create Project", icon = Icons.Default.Add, modifier = Modifier.fillMaxWidth()) {
                    val info = vm.createProject(
                        name.ifBlank { "Untitled Pack" },
                        description.ifBlank { template.desc },
                        packType, version
                    )
                    if (template == PackTemplate.SKY) {
                        File(vm.container.projects.projectDir(info.id),
                            "assets/textures/environment/overworld_cubemap").mkdirs()
                    }
                    onCreated(info)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun ProjectsScreen(vm: ForgeViewModel, navigator: AppNavigator) {
    var showCreate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<ProjectInfo?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ForgeTopBar("My Projects", "${vm.projects.value.size} local projects", onBack = { navigator.pop() })
        }
        item {
            ForgeButton("Create New Pack", icon = Icons.Default.Add, modifier = Modifier.fillMaxWidth()) {
                showCreate = true
            }
        }
        if (vm.projects.value.isEmpty()) {
            item {
                EmptyState(Icons.Default.FolderOpen, "No projects yet",
                    "Create a project to start composing a Bedrock resource pack.") {
                    ForgeButton("Create Pack", icon = Icons.Default.Add) { showCreate = true }
                }
            }
        }
        items(vm.projects.value, key = { it.id }) { p ->
            ForgeCard(onClick = { navigator.push(Screen.ProjectDetail(p.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val iconFile = File(vm.container.projects.projectDir(p.id), "pack_icon.png")
                    AssetThumb(iconFile.takeIf { it.isFile }, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.displayName, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.packType.name} · MC ${p.targetVersion.semver} · v${p.version.joinToString(".")}",
                            color = ForgeColors.Muted, fontSize = 11.sp)
                        Text("${vm.assetCountByProject.value[p.id] ?: 0} assets",
                            color = LocalForgeTheme.current.accent.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        StatusPill(p.exportStatus.name, if (p.exportStatus.name == "EXPORTED") ForgeColors.Success else ForgeColors.Muted)
                        Spacer(Modifier.height(8.dp))
                        IconButton(onClick = { confirmDelete = p }) {
                            Icon(Icons.Default.Delete, "Delete", tint = ForgeColors.Danger)
                        }
                    }
                }
            }
        }
    }
    if (showCreate) {
        CreatePackSheet(vm, onDismiss = { showCreate = false }, onCreated = { info ->
            showCreate = false
            navigator.push(Screen.ProjectDetail(info.id))
        })
    }
    confirmDelete?.let { p ->
        ConfirmDialog(
            title = "Delete ${p.displayName}?",
            message = "This permanently removes the project and all of its imported assets from this device.",
            confirmText = "Delete",
            destructive = true,
            onConfirm = { vm.deleteProject(p.id); confirmDelete = null },
            onDismiss = { confirmDelete = null }
        )
    }
}

@Composable
fun ProjectDetailScreen(vm: ForgeViewModel, navigator: AppNavigator, projectId: String, picker: DocumentPicker) {
    val scope = rememberCoroutineScope()
    val project = remember(projectId, vm.projects.value) { vm.loadProject(projectId) }
    val assets by remember(projectId, vm.projects.value) {
        mutableStateOf(runCatching { vm.container.projects.listAssets(projectId) }.getOrDefault(emptyList()))
    }
    var showExport by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var definitionToEdit by remember { mutableStateOf<String?>(null) }
    var conflictPolicy by remember { mutableStateOf(ConflictPolicy.RENAME) }
    var validationReport by remember { mutableStateOf<ValidationReport?>(null) }

    if (project == null) {
        ForgeTopBar("Project missing", onBack = { navigator.pop() })
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ForgeTopBar(project.displayName, "${project.packType.name} · MC ${project.targetVersion.semver}",
                onBack = { navigator.pop() },
                actions = {
                    IconButton(onClick = { navigator.push(Screen.Settings) }) {
                        Icon(Icons.Default.Edit, "Settings", tint = ForgeColors.Muted)
                    }
                })
        }

        item {
            ForgeCard(accent = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = File(vm.container.projects.projectDir(projectId), "pack_icon.png")
                    AssetThumb(icon.takeIf { it.isFile }, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(project.displayName, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(project.description.ifBlank { "No description" }, color = ForgeColors.Muted,
                            fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill("UUID ${project.headerUuid.take(8)}", LocalForgeTheme.current.accent.primary)
                            StatusPill(project.exportStatus.name,
                                if (project.exportStatus.name == "EXPORTED") ForgeColors.Success else ForgeColors.Warning)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton("Export", icon = Icons.Default.Download,
                        modifier = Modifier.weight(1f)) { showExport = true }
                    ForgeButton("Validate", icon = Icons.Default.Warning, primary = false,
                        modifier = Modifier.weight(1f)) { navigator.push(Screen.Validation(projectId)) }
                }
            }
        }

        item { SectionHeader("Studios", "Edit assets in this project") }
        item {
            val studioButtons = listOf(
                "Sky" to { navigator.push(Screen.SkyStudio(projectId)) },
                "Items" to { navigator.push(Screen.ItemStudio(projectId)) },
                "Blocks" to { navigator.push(Screen.BlockStudio(projectId)) },
                "UI/HUD" to { navigator.push(Screen.UiStudio(projectId)) },
                "Sounds" to { navigator.push(Screen.SoundStudio(projectId)) },
                "Editor" to { navigator.push(Screen.TextureEditor(projectId, null)) }
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                studioButtons.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (label, action) ->
                            ForgeButton(label, primary = false, modifier = Modifier.weight(1f), onClick = action)
                        }
                    }
                }
            }
        }

        item { SectionHeader("Import Assets", "Conflict handling prevents silent overwrites") }
        item {
            ForgeCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConflictPolicy.entries.forEach { policy ->
                        ForgeChip(policy.name.lowercase().replaceFirstChar { it.uppercase() },
                            policy == conflictPolicy, onClick = { conflictPolicy = policy })
                    }
                }
                Spacer(Modifier.height(12.dp))
                ForgeButton("Import Images / Audio", icon = Icons.Default.Upload,
                    modifier = Modifier.fillMaxWidth()) {
                    picker.pickMany(DocumentPicker.IMAGE_TYPES + DocumentPicker.AUDIO_TYPES) { uris ->
                        scope.launch {
                            busy = "Importing ${uris.size} asset(s)…"
                            var imported = 0
                            val errors = mutableListOf<String>()
                            uris.forEach { uri ->
                                runCatching {
                                    val name = DocumentPicker.fileName(vm.appContext, uri)
                                    val ext = name.substringAfterLast('.').lowercase()
                                    val cat = AssetLibraryRepositoryCategorize(name)
                                    vm.importIntoProject(vm.appContext, uri, projectId, cat,
                                        policy = conflictPolicy)
                                    imported++
                                }.onFailure { errors += it.message ?: "Unknown error" }
                            }
                            busy = null
                            navigator.notify("Imported $imported asset(s)" +
                                if (errors.isNotEmpty()) " · ${errors.size} failed: ${errors.first()}" else "")
                        }
                    }
                }
            }
        }

        item { SectionHeader("Project Assets", "${assets.size} files") }
        if (assets.isEmpty()) {
            item {
                EmptyState(Icons.Default.FolderOpen, "No assets imported",
                    "Import sky faces, block/item textures or sounds to build your pack.")
            }
        }
        items(assets, key = { it.relativePath }) { asset ->
            ForgeCard(onClick = {
                if (asset.format in setOf("png", "jpg", "jpeg", "webp")) {
                    navigator.push(Screen.TextureEditor(projectId, asset.relativePath))
                }
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssetThumb(File(asset.sourcePath).takeIf { it.isFile }, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(asset.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold,
                            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(asset.relativePath, color = ForgeColors.Muted, fontSize = 10.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (asset.width > 0) {
                            Text("${asset.width}×${asset.height} PNG", color = LocalForgeTheme.current.accent.primary, fontSize = 10.sp)
                        }
                    }
                    StatusPill(asset.category.name, asset.category.tint())
                    IconButton(onClick = {
                        vm.container.projects.deleteAsset(projectId, asset.relativePath)
                        vm.refresh()
                    }) {
                        Icon(Icons.Default.Delete, "Delete asset", tint = ForgeColors.Danger)
                    }
                }
            }
        }

        item { SectionHeader("JSON Definitions", "Edit atlas & block mappings") }
        items(com.bedrockforge.engine.pack.DefinitionStore.MANAGED, key = { it }) { def ->
            ForgeCard(onClick = { definitionToEdit = def }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Description, null, tint = LocalForgeTheme.current.accent.primary,
                        modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(def, color = ForgeColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Edit, null, tint = ForgeColors.Muted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    if (busy != null) ForgeProgress(busy!!)
    if (showExport) {
        ExportSheet(
            vm = vm,
            project = project,
            picker = picker,
            onDismiss = { showExport = false },
            onResult = { message ->
                showExport = false
                navigator.notify(message)
            }
        )
    }
    definitionToEdit?.let { path ->
        JsonEditorSheet(
            content = vm.container.projects.readDefinition(projectId, path),
            title = path,
            onSave = { text ->
                runCatching {
                    vm.container.projects.saveDefinition(projectId, path, text)
                    navigator.notify("Saved $path")
                    definitionToEdit = null
                }.onFailure { navigator.notify("Invalid JSON: ${it.message}") }
            },
            onDismiss = { definitionToEdit = null }
        )
    }
    validationReport?.let {
        ConfirmDialog("Validation", "${it.errors.size} errors, ${it.warnings.size} warnings",
            "OK", false, onConfirm = { validationReport = null }, onDismiss = { validationReport = null })
    }
}

private fun AssetLibraryRepositoryCategorize(name: String): AssetCategory =
    com.bedrockforge.studio.core.AssetLibraryRepository.categorize(name, name.substringAfterLast('.').lowercase())

fun AssetCategory.tint(): Color = when (this) {
    AssetCategory.SKY -> Color(0xFF38BDF8)
    AssetCategory.BLOCK -> Color(0xFF34D399)
    AssetCategory.ITEM -> Color(0xFFC084FC)
    AssetCategory.UI -> Color(0xFF60A5FA)
    AssetCategory.SOUND -> Color(0xFFFB7185)
    AssetCategory.ENTITY -> Color(0xFFFBBF24)
    AssetCategory.OTHER -> ForgeColors.Muted
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    vm: ForgeViewModel,
    project: ProjectInfo,
    picker: DocumentPicker,
    onDismiss: () -> Unit,
    onResult: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(Exporter.ExportKind.MCPACK) }
    var busy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<ValidationReport?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = ForgeColors.Surface, dragHandle = null) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Export Pack", color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("Structure and manifests are validated before any .mcpack / .mcaddon export.",
                    color = ForgeColors.Muted, fontSize = 12.sp)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Exporter.ExportKind.entries.forEach { k ->
                        ForgeChip(k.name, kind == k, onClick = { kind = k })
                    }
                }
            }
            item {
                LaunchedEffect(kind) {
                    report = runCatching {
                        vm.container.exporter.buildArchive(project.id, kind, vm.manifestFormat()).third
                    }.getOrNull()
                }
                val r = report
                if (r != null) {
                    ForgeCard {
                        Text("Validation: ${r.errors.size} errors · ${r.warnings.size} warnings",
                            color = if (r.errors.isEmpty()) ForgeColors.Success else ForgeColors.Danger,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        if (r.errors.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(r.errors.take(3).joinToString("\n") { "• ${it.code}: ${it.description}" },
                                color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                } else Text("Preparing validation…", color = ForgeColors.Muted, fontSize = 12.sp)
            }
            item {
                val canExport = kind == Exporter.ExportKind.BACKUP_ZIP || (report?.errors?.isEmpty() == true)
                ForgeButton("Choose Save Location (SAF)", icon = Icons.Default.Download,
                    modifier = Modifier.fillMaxWidth(), enabled = canExport && !busy) {
                    scope.launch {
                        busy = true
                        val (file, _, rep) = vm.container.exporter.buildArchive(project.id, kind, vm.manifestFormat())
                        busy = false
                        picker.createExport(file.name) { uri ->
                            scope.launch {
                                runCatching {
                                    val size = vm.container.exporter.saveToUri(file, uri)
                                    vm.container.projects.save(project.copy(
                                        exportStatus = if (kind == Exporter.ExportKind.BACKUP_ZIP) project.exportStatus
                                        else com.bedrockforge.engine.model.ExportStatus.EXPORTED))
                                    vm.refresh()
                                    onResult("Exported ${file.name} (${size / 1024} KB) · ${rep.errors.size} errors")
                                }.onFailure { onResult("Export failed: ${it.message}") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ForgeButton("Save to Downloads", icon = Icons.Default.Download, primary = false,
                    modifier = Modifier.fillMaxWidth(), enabled = canExport && !busy) {
                    scope.launch {
                        busy = true
                        runCatching {
                            val (file, _, rep) = vm.container.exporter.buildArchive(project.id, kind, vm.manifestFormat())
                            val uri = vm.container.exporter.saveToDownloads(file)
                            if (uri != null) {
                                vm.container.projects.save(project.copy(
                                    exportStatus = if (kind == Exporter.ExportKind.BACKUP_ZIP) project.exportStatus
                                    else com.bedrockforge.engine.model.ExportStatus.EXPORTED))
                                vm.refresh()
                                onResult("Saved ${file.name} to Downloads · ${rep.errors.size} errors")
                            } else onResult("Could not save to Downloads")
                        }.onFailure { onResult("Export failed: ${it.message}") }
                        busy = false
                    }
                }
            }
        }
    }
    if (busy) ForgeProgress("Building ${kind.name}…")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JsonEditorSheet(
    content: String,
    title: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember { mutableStateOf(content) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = ForgeColors.Surface, dragHandle = null) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().height(340.dp),
                colors = forgeFieldColors(),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    fontSize = 11.sp, color = ForgeColors.Text
                ),
                label = { Text("Strict JSON") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ForgeButton("Save", modifier = Modifier.weight(1f), onClick = { onSave(text) })
                ForgeButton("Cancel", primary = false, modifier = Modifier.weight(1f), onClick = onDismiss)
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = ForgeColors.Text, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = ForgeColors.Muted, fontSize = 13.sp) },
        confirmButton = {
            ForgeButton(confirmText, primary = destructive) { onConfirm() }
        },
        dismissButton = {
            ForgeButton("Cancel", primary = false) { onDismiss() }
        },
        containerColor = ForgeColors.Surface
    )
}

@Composable
fun forgeFieldColors() = TextFieldDefaults.colors(
    focusedTextColor = ForgeColors.Text,
    unfocusedTextColor = ForgeColors.Text,
    focusedContainerColor = ForgeColors.Card,
    unfocusedContainerColor = ForgeColors.Card,
    focusedLabelColor = LocalForgeTheme.current.accent.primary,
    unfocusedLabelColor = ForgeColors.Muted,
    cursorColor = LocalForgeTheme.current.accent.primary,
    focusedIndicatorColor = LocalForgeTheme.current.accent.primary,
    unfocusedIndicatorColor = ForgeColors.Border
)
