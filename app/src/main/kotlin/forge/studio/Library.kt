package forge.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import forge.core.AssetCategory
import forge.core.PackPaths

@Composable
fun LibraryScreen(model: ForgeViewModel) {
    val assets by remember { model.repo.dao.assets() }.collectAsState(emptyList())
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<AssetCategory?>(null) }
    var selected by remember { mutableStateOf<Asset?>(null) }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) model.run({
            val failures = uris.mapNotNull { runCatching { importFile(it) }.exceptionOrNull()?.message }
            "Imported ${uris.size - failures.size} of ${uris.size}" +
                if (failures.isEmpty()) "" else ": ${failures.first()}"
        }) { model.message = it }
    }
    val pickPack = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({ importPackToLibrary(uri) }) { model.message = it }
    }

    val shown = assets.filter {
        (category == null || it.category == category!!.name) && it.name.contains(query, true)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Asset library", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pickFiles.launch(arrayOf("*/*")) }, enabled = !model.busy) { Text("Import files") }
            OutlinedButton(onClick = { pickPack.launch(arrayOf("*/*")) }, enabled = !model.busy) { Text("Import pack") }
        }
        Field(query, "Search by name") { query = it }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(category == null, { category = null }, { Text("All") })
            AssetCategory.values().forEach { c -> FilterChip(category == c, { category = c }, { Text(c.label) }) }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (shown.isEmpty()) item { Text(if (assets.isEmpty()) "Nothing imported yet." else "No matches.") }
            items(shown, key = { it.id }) { a ->
                Row(Modifier.fillMaxWidth().clickable { selected = a }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (PackPaths.extension(a.name) in setOf("png", "jpg", "jpeg", "webp")) Thumbnail(model.repo.file(a), 44.dp, 128)
                    else Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Text("◇") }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(a.name)
                        Text("${a.source} · ${a.size / 1024} KB", style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
            }
        }
    }
    selected?.let { a -> AssetDialog(model, a) { selected = null } }
}

@Composable
private fun AssetDialog(model: ForgeViewModel, asset: Asset, onClose: () -> Unit) {
    var name by remember(asset.id) { mutableStateOf(asset.name) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) { model.run({ exportAsset(asset, uri) }) { model.message = "Asset exported" }; onClose() }
    }
    FormDialog(asset.name, "Save name", onClose, { model.run({ rename(asset, name) }); onClose() }, name.isNotBlank()) {
        AssetPreview(model, asset)
        if (PackPaths.extension(asset.name) in setOf("png", "jpg", "jpeg", "webp"))
            Button(onClick = { model.editing = asset; onClose() }) { Text("Edit pixels") }
        Field(name, "Name") { name = it }
        Text("Source: ${asset.source}" + (asset.originalPath?.let { "\nOriginal path: $it" } ?: ""))
        if (asset.attribution.isNotBlank()) Text("Licence / credits\n${asset.attribution.take(2000)}", style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton(onClick = { save.launch(asset.name) }) { Text("Export") }
            TextButton(onClick = { model.run({ delete(asset) }) { model.message = "Deleted" }; onClose() }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
