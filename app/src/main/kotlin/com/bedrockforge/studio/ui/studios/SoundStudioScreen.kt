package com.bedrockforge.studio.ui.studios

import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.pack.DefinitionStore
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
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
fun SoundStudioScreen(
    vm: ForgeViewModel,
    navigator: AppNavigator,
    projectId: String,
    picker: DocumentPicker
) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf<String?>(null) }
    var editJson by remember { mutableStateOf(false) }
    val player = remember { mutableStateOf<MediaPlayer?>(null) }

    fun stop() {
        player.value?.runCatching { stop(); release() }
        player.value = null
        playing = null
    }

    DisposableEffect(Unit) { onDispose { stop() } }

    fun play(file: File, key: String) {
        stop()
        runCatching {
            MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
                setOnCompletionListener { stop() }
            }.also { player.value = it; playing = key }
        }.onFailure { navigator.notify("Playback failed: ${it.message}") }
    }

    val sounds = remember(version, vm.projects.value) {
        vm.container.projects.listAssets(projectId).filter { it.category == AssetCategory.SOUND }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ForgeTopBar("Sound Studio", "OGG / WAV import & sound_definitions", onBack = { navigator.pop() }) }

        item {
            ForgeCard(accent = true) {
                Text("Bedrock supports .ogg (Vorbis) and .wav for resource-pack sounds. Invalid formats and corrupt files are rejected.",
                    color = ForgeColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(12.dp))
                ForgeButton("Import Sound Files", icon = Icons.Default.Upload,
                    modifier = Modifier.fillMaxWidth()) {
                    picker.pickMany(DocumentPicker.AUDIO_TYPES) { uris ->
                        scope.launch {
                            var count = 0
                            val errs = mutableListOf<String>()
                            uris.forEach { uri ->
                                runCatching {
                                    val name = DocumentPicker.fileName(vm.appContext, uri)
                                    val ext = name.substringAfterLast('.').lowercase()
                                    require(ext in setOf("ogg", "wav")) { "Unsupported sound format .$ext (use OGG or WAV)" }
                                    val bytes = vm.readBytes(vm.appContext, uri)
                                    require(validAudioHeader(ext, bytes)) { "Corrupt or invalid $ext header" }
                                    val safe = vm.container.projects.sanitizeFileName(name)
                                    val key = safe.substringBeforeLast('.')
                                    val outcome = vm.container.projects.importBytes(projectId,
                                        "sounds/$safe", bytes, ConflictPolicy.RENAME)
                                    val relNoExt = outcome.relativePath.substringBeforeLast('.')
                                    val json = vm.container.projects.readDefinition(projectId, "sounds/sound_definitions.json")
                                    vm.container.projects.saveDefinition(projectId, "sounds/sound_definitions.json",
                                        DefinitionStore.registerSound(json, key, relNoExt))
                                    count++
                                }.onFailure { errs += it.message ?: "Error" }
                            }
                            version++
                            navigator.notify("Imported $count sound(s)" + if (errs.isNotEmpty()) " · ${errs.first()}" else "")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ForgeButton("Edit sound_definitions.json", icon = Icons.Default.Description,
                    primary = false, modifier = Modifier.fillMaxWidth()) { editJson = true }
            }
        }

        item { SectionHeader("Sound Assets", "${sounds.size} imported") }
        if (sounds.isEmpty()) {
            item { Text("No sounds imported.", color = ForgeColors.Muted, fontSize = 12.sp) }
        }
        items(sounds, key = { it.relativePath }) { sound ->
            val f = File(sound.sourcePath)
            ForgeCard {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(sound.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("${sound.format.uppercase()} · ${f.length() / 1024} KB · ${sound.relativePath}",
                            color = ForgeColors.Muted, fontSize = 10.sp)
                        StatusPill(if (playing == sound.relativePath) "PLAYING" else "READY",
                            if (playing == sound.relativePath) LocalForgeTheme.current.accent.primary else ForgeColors.Success)
                    }
                    Spacer(Modifier.width(8.dp))
                    ForgeButton(
                        if (playing == sound.relativePath) "Stop" else "Preview",
                        icon = if (playing == sound.relativePath) Icons.Default.Stop else Icons.Default.PlayArrow,
                        primary = false
                    ) {
                        if (playing == sound.relativePath) stop() else play(f, sound.relativePath)
                    }
                }
            }
        }
    }

    if (editJson) {
        JsonEditorSheet(
            content = vm.container.projects.readDefinition(projectId, "sounds/sound_definitions.json"),
            title = "sounds/sound_definitions.json",
            onSave = {
                runCatching {
                    vm.container.projects.saveDefinition(projectId, "sounds/sound_definitions.json", it)
                    editJson = false; version++
                    navigator.notify("Saved sound_definitions.json")
                }.onFailure { navigator.notify("Invalid JSON: ${it.message}") }
            },
            onDismiss = { editJson = false }
        )
    }
}

private fun validAudioHeader(ext: String, bytes: ByteArray): Boolean {
    if (bytes.size < 12) return false
    return if (ext == "ogg") {
        bytes.copyOfRange(0, 4).contentEquals("OggS".toByteArray(Charsets.US_ASCII))
    } else {
        bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray(Charsets.US_ASCII)) &&
            bytes.copyOfRange(8, 12).contentEquals("WAVE".toByteArray(Charsets.US_ASCII))
    }
}
