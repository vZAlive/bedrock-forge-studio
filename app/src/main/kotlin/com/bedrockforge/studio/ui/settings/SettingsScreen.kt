package com.bedrockforge.studio.ui.settings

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.pack.ManifestFormat
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.engine.version.VersionCompatibility
import com.bedrockforge.studio.core.OpenAiCompatibleProvider
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.components.EmptyState
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeChip
import com.bedrockforge.studio.ui.components.ForgeProgress
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.projects.forgeFieldColors
import com.bedrockforge.studio.ui.theme.ACCENTS
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import com.bedrockforge.studio.ui.theme.springPress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(vm: ForgeViewModel, navigator: AppNavigator) {
    val scope = rememberCoroutineScope()
    val settings = vm.settings.value
    var endpoint by remember(settings.aiEndpoint) { mutableStateOf(settings.aiEndpoint) }
    var model by remember(settings.aiModel) { mutableStateOf(settings.aiModel) }
    var apiKey by remember(settings.aiApiKey) { mutableStateOf(settings.aiApiKey) }
    var busy by remember { mutableStateOf<String?>(null) }
    var testResult by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ForgeTopBar("Settings", "Appearance, motion & compatibility", onBack = { navigator.pop() }) }

        item {
            ForgeCard(accent = true) {
                SectionHeader("Accent Theme", "Applies instantly across studios")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ACCENTS.forEach { accent ->
                        val selected = settings.accentTheme == accent.key
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) ForgeColors.CardHover else ForgeColors.Card)
                                .border(1.dp, if (selected) accent.primary else ForgeColors.Border, RoundedCornerShape(12.dp))
                                .springPress(onClick = {
                                    vm.updateSettings { it.copy(accentTheme = accent.key) }
                                })
                                .padding(8.dp)
                        ) {
                            Box(
                                Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                                    .background(androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(accent.primary, accent.secondary)))
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(accent.label.split(' ').first(), color = ForgeColors.Text,
                                fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }

        item {
            ForgeCard {
                SectionHeader("Motion & Feedback")
                Spacer(Modifier.height(8.dp))
                ToggleRow("Reduced motion", "Disable spring animations and animated gradients",
                    checked = { settings.reducedMotion },
                    onChange = { enabled -> vm.updateSettings { it.copy(reducedMotion = enabled) } })
                Spacer(Modifier.height(8.dp))
                ToggleRow("Haptic feedback", "Subtle tactile response on interactions",
                    checked = { settings.haptics },
                    onChange = { enabled -> vm.updateSettings { it.copy(haptics = enabled) } })
            }
        }
        item {
            ForgeCard {
                SectionHeader("Manifest Generation", "Version-aware pack structure")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeChip("Format 2 (stable)", settings.manifestFormat == ManifestFormat.STABLE_V2,
                        onClick = { vm.updateSettings { it.copy(manifestFormat = ManifestFormat.STABLE_V2) } })
                    ForgeChip("Format 3 (preview)", settings.manifestFormat == ManifestFormat.PREVIEW_V3,
                        onClick = { vm.updateSettings { it.copy(manifestFormat = ManifestFormat.PREVIEW_V3) } })
                }
                Spacer(Modifier.height(8.dp))
                Text("Format 3 requires SemVer strings and is still labeled preview in current Creator documentation. Format 2 works on the widest range of Bedrock clients.",
                    color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }

        item { SectionHeader("External AI Provider (Optional)", "No keys bundled · internet required") }
        item {
            ForgeCard {
                Text("Local screenshot analysis, palette extraction, cubemap conversion and asset matching run fully offline. Advanced vision or texture generation requires your own OpenAI-compatible endpoint.",
                    color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = endpoint, onValueChange = { endpoint = it },
                    label = { Text("Endpoint URL (e.g. https://your-host/v1/chat/completions)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = model, onValueChange = { model = it },
                    label = { Text("Model name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = apiKey, onValueChange = { apiKey = it },
                    label = { Text("API key (stored locally on device only)") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors())
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ForgeButton("Save Provider", modifier = Modifier.weight(1f)) {
                        vm.updateSettings { it.copy(aiEndpoint = endpoint.trim(), aiModel = model.trim(), aiApiKey = apiKey.trim()) }
                        navigator.notify("Provider settings saved locally")
                    }
                    ForgeButton("Test", primary = false,
                        enabled = endpoint.isNotBlank() && model.isNotBlank()) {
                        scope.launch {
                            busy = "Testing connection…"
                            runCatching {
                                val provider = OpenAiCompatibleProvider(endpoint.trim(), model.trim(), apiKey.trim())
                                val tiny = PngCodec.encode(IntArray(4 * 4) { -0x1000000 }, 4, 4)
                                val result = withContext(Dispatchers.IO) { provider.analyze(tiny) }
                                testResult = result.fold(
                                    onSuccess = { "Connected · ${it.size} elements returned" },
                                    onFailure = { "Failed: ${it.message}" }
                                )
                            }.onFailure { testResult = "Invalid config: ${it.message}" }
                            busy = null
                        }
                    }
                }
                testResult?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = if (it.startsWith("Connected")) ForgeColors.Success else ForgeColors.Warning,
                        fontSize = 11.sp)
                }
            }
        }

        item { SectionHeader("Version Compatibility", "Feature requirements & notes") }
        items(VersionCompatibility.FEATURES, key = { it.id }) { spec ->
            ForgeCard {
                Text(spec.label, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text("Minimum MC Bedrock ${spec.minVersion.semver}",
                    color = LocalForgeTheme.current.accent.primary, fontSize = 11.sp)
                if (spec.experimental) StatusPill("EXPERIMENTAL / EXTRA SETUP", ForgeColors.Warning)
                Spacer(Modifier.height(4.dp))
                if (spec.requiredFiles.isNotEmpty()) {
                    Text("Required: ${spec.requiredFiles.joinToString(", ")}",
                        color = ForgeColors.Muted, fontSize = 10.sp)
                }
                if (spec.limitations.isNotBlank()) {
                    Text(spec.limitations, color = ForgeColors.Subtle, fontSize = 10.sp, lineHeight = 14.sp)
                }
            }
        }
    }
    if (busy != null) ForgeProgress(busy!!)
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: () -> Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(subtitle, color = ForgeColors.Muted, fontSize = 10.sp)
        }
        Switch(
            checked = checked(),
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ForgeColors.Base,
                checkedTrackColor = LocalForgeTheme.current.accent.primary,
                uncheckedTrackColor = ForgeColors.Border
            )
        )
    }
}
