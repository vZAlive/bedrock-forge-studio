package forge.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import forge.core.Pixels
import forge.core.Reference
import forge.core.Style

data class Match(val asset: Asset, val score: Int)

/** On-device screenshot analysis. Matching only finds art you already imported. */
@Composable
fun ReferenceScreen(model: ForgeViewModel) {
    var shot by remember { mutableStateOf<Pixels?>(null) }
    var box by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var style by remember { mutableStateOf<Style?>(null) }
    var matches by remember { mutableStateOf<List<Match>>(emptyList()) }
    var chosen by remember { mutableStateOf(setOf<Long>()) }
    var name by remember { mutableStateOf("") }
    var profiles by remember { mutableStateOf<List<Profile>>(emptyList()) }
    LaunchedEffect(Unit) { model.run({ profiles() }) { profiles = it } }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({ loadScreenshot(uri) }) { shot = it; box = null; style = null; matches = emptyList(); chosen = emptySet() }
    }

    fun region(): Pixels? {
        val p = shot ?: return null
        val (a, b) = box ?: return p
        if (view.width == 0 || view.height == 0) return p
        fun x(v: Float) = (v / view.width * p.width).toInt()
        fun y(v: Float) = (v / view.height * p.height).toInt()
        return p.crop(x(a.x), y(a.y), x(b.x), y(b.y))
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Reference Studio", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text("Runs on your phone. It measures colours and compares a selected area with textures in your library. It does not recognise objects or generate new art.",
            style = MaterialTheme.typography.bodySmall)
        Button(onClick = { pick.launch(arrayOf("image/*")) }, enabled = !model.busy) { Text("Choose screenshot") }

        shot?.let { p ->
            Text("Drag a tight box around one item or block, or leave empty for the whole image.")
            val image = remember(p) { Bitmaps.toImage(p) }
            val outline = MaterialTheme.colorScheme.primary
            Image(image, "Screenshot", Modifier.fillMaxWidth().aspectRatio(p.width / p.height.toFloat())
                .onSizeChanged { view = it }
                .pointerInput(p) {
                    var start = Offset.Zero
                    detectDragGestures(onDragStart = { start = it; box = it to it }) { change, _ ->
                        change.consume(); box = start to change.position; style = null; matches = emptyList()
                    }
                }
                .drawWithContent {
                    drawContent()
                    box?.let { (a, b) ->
                        drawRect(outline, Offset(minOf(a.x, b.x), minOf(a.y, b.y)),
                            Size(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y)), style = Stroke(3.dp.toPx()))
                    }
                }, contentScale = ContentScale.FillBounds)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { val r = region()!!; model.run({ Reference.analyze(r) }) { style = it } }) { Text("Read colours") }
                Button(onClick = { val r = region()!!; model.run({ match(r) }) { matches = it; if (it.isEmpty()) model.message = "No item or block textures in the library" } },
                    enabled = box != null) { Text("Find textures") }
                TextButton(onClick = { box = null }) { Text("Clear box") }
            }
        }

        style?.let { s ->
            Swatches(s.palette)
            Text("Brightness %.0f%% · Saturation %.0f%% · Contrast %.0f%%".format(s.brightness * 100, s.saturation * 100, s.contrast * 100))
        }
        if (matches.isNotEmpty()) Text("Similarity candidates. Tick only what you have checked by eye.", style = MaterialTheme.typography.titleSmall)
        matches.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(m.asset.id in chosen, { on -> chosen = if (on) chosen + m.asset.id else chosen - m.asset.id })
                Thumbnail(model.repo.file(m.asset), 48.dp)
                Text("  ${m.asset.name}\n  similarity ${m.score}/100")
            }
        }
        if (style != null) {
            Field(name, "Profile name") { name = it }
            Button(enabled = name.isNotBlank() && !model.busy, onClick = {
                val s = style!!; val p = shot!!
                model.run({ saveProfile(name.trim(), s, chosen, p); profiles() }) { profiles = it; name = ""; model.message = "Profile saved" }
            }) { Text("Save Reference Profile") }
        }

        if (profiles.isNotEmpty()) Text("Saved profiles", style = MaterialTheme.typography.titleMedium)
        profiles.forEach { profile -> ProfileCard(model, profile) { model.run({ deleteProfile(profile); profiles() }) { profiles = it } } }
    }
}

@Composable
private fun Swatches(colors: List<Int>) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    colors.forEach { Box(Modifier.size(30.dp).background(Color(it), MaterialTheme.shapes.small)) }
}

@Composable
private fun ProfileCard(model: ForgeViewModel, profile: Profile, onDelete: () -> Unit) {
    val projects by remember { model.repo.dao.projects() }.collectAsState(emptyList())
    var open by remember(profile.id) { mutableStateOf(false) }
    Springy({ open = !open }, Modifier.fillMaxWidth()) {
        Text(profile.name, style = MaterialTheme.typography.titleMedium)
        Swatches(profile.palette)
        Text("${profile.assetIds.size} matched textures", style = MaterialTheme.typography.bodySmall)
    }
    androidx.compose.animation.AnimatedVisibility(open) {
        Column {
            Thumbnail(profile.screenshot, 200.dp, 512)
            projects.forEach { p ->
                TextButton(enabled = profile.assetIds.isNotEmpty(), onClick = {
                    model.run({ applyProfile(profile, p.id) }) { model.message = it }
                }) { Text("Add its textures to ${p.name}") }
            }
            TextButton(onClick = onDelete) { Text("Delete profile", color = MaterialTheme.colorScheme.error) }
        }
    }
}
