package forge.studio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import forge.core.Manifests

@Composable
fun FormDialog(title: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit,
               enabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    },
    confirmButton = { TextButton(onClick = onConfirm, enabled = enabled) { Text(confirm) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
)

@Composable
fun Field(value: String, label: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) })

@Composable
fun EnginePicker(selected: String, onSelect: (String) -> Unit) {
    Text("Minimum Minecraft engine version", style = MaterialTheme.typography.labelMedium)
    Manifests.ENGINE_TARGETS.map { it.toString() }.forEach { v ->
        Row(Modifier.fillMaxWidth().clickable { onSelect(v) }.padding(vertical = 2.dp)) {
            RadioButton(selected == v, onClick = { onSelect(v) })
            Text(v, Modifier.padding(top = 12.dp))
        }
    }
}
