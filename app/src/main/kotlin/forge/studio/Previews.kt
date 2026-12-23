package forge.studio

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import forge.core.PackPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Decodes at most about [max] pixels per side, off the main thread. */
@Composable
fun Thumbnail(file: File, size: Dp, max: Int = 256) {
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, o)
            if (o.outWidth <= 0) null else {
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / sample > max) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }
        }
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        image?.let {
            Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
        } ?: Text("▫")
    }
}

@Composable
fun ProjectIcon(model: ForgeViewModel, projectId: Long) {
    val entries by remember(projectId) { model.repo.dao.entries(projectId) }.collectAsState(emptyList())
    val icon = entries.firstOrNull { it.entry.path.equals("pack_icon.png", true) }
    if (icon != null) Thumbnail(model.repo.file(icon.asset), 48.dp)
    else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Text("▦", color = MaterialTheme.colorScheme.secondary) }
}

@Composable
fun AssetPreview(model: ForgeViewModel, asset: Asset) {
    val file = model.repo.file(asset)
    val ext = PackPaths.extension(asset.name)
    when {
        ext in setOf("png", "jpg", "jpeg", "webp") -> Thumbnail(file, 220.dp, 1024)
        ext in setOf("ogg", "wav", "mp3") -> {
            val player = remember { MediaPlayer() }
            var ready by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            DisposableEffect(file.path) {
                try {
                    player.setDataSource(file.path)
                    player.prepare()
                    ready = true
                } catch (e: Exception) {
                    error = "This audio cannot be played"
                }
                onDispose { player.release() }
            }
            Button(onClick = { player.seekTo(0); player.start() }, enabled = ready) { Text("Play") }
            error?.let { Text(it) }
        }
        ext in setOf("json", "txt", "md", "lang", "") -> {
            val text by produceState("Loading…", file.path) {
                value = withContext(Dispatchers.IO) { file.reader().use { r ->
                    val buffer = CharArray(3000)
                    val n = r.read(buffer)
                    if (n <= 0) "" else String(buffer, 0, n)
                } }
            }
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
        else -> Text("No preview for .$ext files")
    }
}
