package forge.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import forge.core.Pixels
import forge.core.Sky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI

@Composable
fun SkyScreen(model: ForgeViewModel) {
    var cube by remember { mutableStateOf<List<Pixels>?>(null) }
    var panorama by remember { mutableStateOf<ImageBitmap?>(null) }
    var size by remember { mutableIntStateOf(512) }
    var choosing by remember { mutableStateOf(false) }
    val projects by remember { model.repo.dao.projects() }.collectAsState(emptyList())

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({ skyFromPanorama(uri, size) }) { (faces, source) ->
            cube = faces
            panorama = Bitmaps.toImage(source.resize(1024, 512))
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Sky Studio", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text("Classic overworld cubemap. Vibrant Visuals lighting settings are not generated.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(256, 512, 1024).forEach { n -> FilterChip(size == n, { size = n }, { Text("$n px") }) }
        }
        Springy({ pick.launch(arrayOf("image/*")) }, Modifier.fillMaxWidth(),
            listOf(LocalUi.current.accent.third, LocalUi.current.accent.secondary), !model.busy) {
            Text("Convert a 360° panorama", style = MaterialTheme.typography.titleMedium)
            Text("Needs a 2:1 equirectangular image. An ordinary screenshot will not work.", style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { model.run({ skyFromLibrary() }) { cube = it; panorama = null } }) { Text("View library cubemap") }
            OutlinedButton(onClick = { cube = (0..5).map { Sky.calibrationFace(it) }; panorama = null }) { Text("Calibration sky") }
        }

        val faces = cube
        if (faces == null) {
            Text("Your sky appears here. Drag to look around.")
        } else {
            SkyViewer(faces)
            Button(onClick = { choosing = true }, enabled = projects.isNotEmpty()) { Text("Add to a project") }
            if (projects.isEmpty()) Text("Create a project first.")
            panorama?.let {
                Text("Source panorama", style = MaterialTheme.typography.labelMedium)
                Image(it, "Source panorama", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            }
        }
    }

    if (choosing) {
        var replace by remember { mutableStateOf(false) }
        FormDialog("Add six faces to", "Close", { choosing = false }, { choosing = false }) {
            Row {
                Switch(replace, { replace = it })
                Text("  Replace existing sky faces")
            }
            projects.forEach { p ->
                Springy({
                    choosing = false
                    val faces = cube ?: return@Springy
                    model.run({ addSky(p.id, faces, replace) }) { model.message = it }
                }, Modifier.fillMaxWidth()) { Text(p.name) }
            }
        }
    }
}

@Composable
private fun SkyViewer(cube: List<Pixels>) {
    var yaw by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    // One renderer at a time; while dragging, intermediate angles are skipped.
    LaunchedEffect(cube) {
        var drawn: Pair<Float, Float>? = null
        while (true) {
            val wanted = yaw to pitch
            if (wanted != drawn) {
                frame = withContext(Dispatchers.Default) {
                    val out = Pixels(360, 270)
                    Sky.render(cube, wanted.first.toDouble(), wanted.second.toDouble(), PI / 2, out)
                    Bitmaps.toImage(out)
                }
                drawn = wanted
            }
            withFrameNanos { }
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(MaterialTheme.shapes.medium).pointerInput(Unit) {
        detectDragGestures { change, drag ->
            change.consume()
            yaw -= drag.x / 250f
            pitch = (pitch + drag.y / 250f).coerceIn(-1.5f, 1.5f)
        }
    }) {
        frame?.let { Image(it, "360 degree sky preview", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.Low) }
    }
}
