package forge.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun Dashboard(model: ForgeViewModel, onOpen: (Long) -> Unit) {
    val projects by remember { model.repo.dao.projects() }.collectAsState(emptyList())
    val counts by remember { model.repo.dao.counts() }.collectAsState(emptyList())
    var creating by remember { mutableStateOf(false) }
    var appearance by remember { mutableStateOf(false) }
    val pickExisting = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({ openPack(uri) }, onOpen)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Bedrock Forge Studio", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = { appearance = true }) { Text("Theme") }
            }
            val accent = LocalUi.current.accent
            Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Springy({ creating = true }, Modifier.width(170.dp), listOf(accent.third, accent.secondary)) {
                    Text("✦", style = MaterialTheme.typography.headlineMedium)
                    Text("New pack", style = MaterialTheme.typography.titleMedium)
                }
                Springy({ pickExisting.launch(arrayOf("*/*")) }, Modifier.width(170.dp),
                    listOf(accent.primary.copy(alpha = 0.55f), accent.third.copy(alpha = 0.55f)), !model.busy) {
                    Text("⇪", style = MaterialTheme.typography.headlineMedium)
                    Text("Open .mcpack", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (projects.isEmpty()) item { Text("No projects yet. Create a pack or open an existing one.") }
        items(projects, key = { it.id }) { p ->
            Springy({ onOpen(p.id) }, Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProjectIcon(model, p.id)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        val n = counts.firstOrNull { it.projectId == p.id }?.count ?: 0
                        Text("Resource pack · ${p.engine} · $n files", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Edited ${DateFormat.getDateInstance().format(Date(p.modified))} · " +
                                if (p.exported != null) "Exported" else "Not exported",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }

    if (appearance) {
        val ui = LocalUi.current
        FormDialog("Appearance", "Done", { appearance = false }, { appearance = false }) {
            Accent.values().forEach { a ->
                Springy({ ui.choose(a) }, Modifier.fillMaxWidth(), listOf(a.primary.copy(alpha = 0.6f), a.secondary.copy(alpha = 0.6f))) {
                    Text(a.label + if (ui.accent == a) "  ✓" else "")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(ui.reduceMotion, { ui.reduce(it) })
                Text("  Reduce motion")
            }
        }
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        var engine by remember { mutableStateOf("1.26.0") }
        FormDialog("New resource pack", "Create", { creating = false }, {
            creating = false
            model.run({ createProject(name.trim(), description, engine) }, onOpen)
        }, enabled = name.isNotBlank()) {
            Field(name, "Name") { name = it }
            Field(description, "Description") { description = it }
            EnginePicker(engine) { engine = it }
        }
    }
}
