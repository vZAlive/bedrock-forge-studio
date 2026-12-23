package forge.studio

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import forge.core.Issue
import forge.core.PackPaths
import forge.core.Severity
import forge.core.Version

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectScreen(model: ForgeViewModel, projectId: Long, onBack: () -> Unit) {
    val projects by remember { model.repo.dao.projects() }.collectAsState(emptyList())
    val project = projects.firstOrNull { it.id == projectId } ?: return
    val entries by remember(projectId) { model.repo.dao.entries(projectId) }.collectAsState(emptyList())
    var issues by remember { mutableStateOf<List<Issue>?>(null) }
    var editing by remember { mutableStateOf<EntryWithAsset?>(null) }
    var adding by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) model.run({ export(projectId, uri) }) { model.celebrate = true }
    }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) model.run({ backup(projectId, uri) }) { model.message = "Backup saved" }
    }
    val icon = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({ setIcon(projectId, uri) })
    }
    val fileName = project.name.replace(Regex("[^A-Za-z0-9 _-]"), "_")

    fun openInMinecraft() = model.run({ buildPack(projectId) }) { file ->
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/octet-stream")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(Intent.createChooser(intent, "Open pack with"))
        } catch (e: ActivityNotFoundException) {
            model.message = "No app can open it. Export the file and open it from your file manager."
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            TextButton(onClick = onBack) { Text("‹ Projects") }
            Text(project.name, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text("Pack ${project.version} · engine ${project.engine}", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { adding = true }) { Text("Add assets") }
                Button(onClick = { model.run({ validate(projectId) }) { issues = it } }) { Text("Validate") }
                OutlinedButton(onClick = { exportPicker.launch("$fileName.mcpack") }) { Text("Export .mcpack") }
                OutlinedButton(onClick = { openInMinecraft() }) { Text("Open in Minecraft") }
                OutlinedButton(onClick = { backupPicker.launch("$fileName-backup.zip") }) { Text("Backup ZIP") }
                OutlinedButton(onClick = { icon.launch(arrayOf("image/*")) }) { Text("Set icon") }
                OutlinedButton(onClick = { settings = true }) { Text("Settings") }
            }
        }
        issues?.let { list ->
            item { Text(if (list.isEmpty()) "No problems found by the current checks." else "${list.size} issue(s)", style = MaterialTheme.typography.titleMedium) }
            items(list) { i ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${i.severity} · ${i.file}", color = if (i.severity == Severity.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                        Text(i.message)
                        Text(i.suggestion, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { Text("${entries.size} files", style = MaterialTheme.typography.titleMedium) }
        items(entries, key = { it.entry.id }) { e ->
            Column(Modifier.fillMaxWidth().clickable { editing = e }.padding(vertical = 6.dp)) {
                Text(e.entry.path)
                if (e.entry.shortName.isNotBlank()) Text("short name: ${e.entry.shortName}", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
            }
        }
    }

    editing?.let { e ->
        var path by remember(e.entry.id) { mutableStateOf(e.entry.path) }
        var short by remember(e.entry.id) { mutableStateOf(e.entry.shortName) }
        FormDialog("Pack file", "Save", { editing = null }, {
            editing = null
            model.run({
                val clean = requireNotNull(PackPaths.normalize(path)) { "Invalid path" }
                require(!clean.equals("manifest.json", true)) { "manifest.json is generated by the app" }
                require(dao.entriesNow(projectId).none { it.entry.id != e.entry.id && it.entry.path.equals(clean, true) }) {
                    "Another file already uses $clean"
                }
                dao.update(e.entry.copy(path = clean, shortName = short.trim()))
                touch(projectId)
            }) { issues = null }
        }) {
            AssetPreview(model, e.asset)
            Field(path, "Path inside the pack") { path = it }
            if (path.startsWith("textures/items/") || path.startsWith("textures/blocks/")) {
                Field(short, "Custom short name (optional)") { short = it }
                Text("Leave empty when replacing a built-in texture. A custom item or block also needs a behavior pack, which this version does not create.",
                    style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = {
                editing = null
                model.run({ dao.delete(e.entry); touch(projectId) }) { issues = null }
            }) { Text("Remove from pack", color = MaterialTheme.colorScheme.error) }
        }
    }

    if (adding) AddAssets(model, projectId) { adding = false; issues = null }

    if (settings) {
        var name by remember { mutableStateOf(project.name) }
        var description by remember { mutableStateOf(project.description) }
        var version by remember { mutableStateOf(project.version) }
        var engine by remember { mutableStateOf(project.engine) }
        FormDialog("Pack settings", "Save", { settings = false }, {
            settings = false
            model.run({
                dao.update(project.copy(name = name.trim(), description = description, version = version.trim(),
                    engine = engine, modified = System.currentTimeMillis(), exported = null))
            })
        }, name.isNotBlank() && Version.parse(version) != null) {
            Field(name, "Name") { name = it }
            Field(description, "Description") { description = it }
            Field(version, "Pack version (x.y.z)") { version = it }
            EnginePicker(engine) { engine = it }
            TextButton(onClick = {
                settings = false
                model.run({ dao.delete(project) }) { onBack() }
            }) { Text("Delete project (library assets are kept)", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun AddAssets(model: ForgeViewModel, projectId: Long, onClose: () -> Unit) {
    val assets by remember { model.repo.dao.assets() }.collectAsState(emptyList())
    var chosen by remember { mutableStateOf(setOf<Long>()) }
    var query by remember { mutableStateOf("") }
    var conflict by remember { mutableStateOf(Conflict.RENAME) }

    FormDialog("Add from library", "Add ${chosen.size}", onClose, {
        onClose()
        model.run({
            var added = 0
            var skipped = 0
            for (a in assets.filter { it.id in chosen }) {
                val category = forge.core.AssetCategory.valueOf(a.category)
                val path = a.originalPath ?: PackPaths.suggestedPath(a.name, category)
                if (addToProject(projectId, a, path, conflict)) added++ else skipped++
            }
            "Added $added, skipped $skipped"
        }) { model.message = it }
    }, enabled = chosen.isNotEmpty()) {
        if (assets.isEmpty()) Text("The library is empty. Import files in the Library tab first.")
        Text("If a file already exists:", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Conflict.values().forEach { c ->
                FilterChip(conflict == c, { conflict = c }, { Text(c.name.lowercase().replaceFirstChar { it.uppercase() }) })
            }
        }
        Field(query, "Search") { query = it }
        // Capped so a large library cannot stall this scrolling dialog.
        val matches = assets.filter { it.name.contains(query, true) }
        matches.take(100).forEach { a ->
            Row(Modifier.fillMaxWidth().clickable { chosen = if (a.id in chosen) chosen - a.id else chosen + a.id }) {
                Checkbox(a.id in chosen, onCheckedChange = { chosen = if (it) chosen + a.id else chosen - a.id })
                Text(a.name, Modifier.padding(top = 12.dp))
            }
        }
        if (matches.size > 100) Text("Showing 100 of ${matches.size}. Search to narrow.")
    }
}
