package com.bedrockforge.studio.ui.studios

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.imaging.ImageMath
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.Severity
import com.bedrockforge.engine.pack.ImportedPack
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.engine.reference.AssetMatch
import com.bedrockforge.engine.reference.DetectedElement
import com.bedrockforge.engine.reference.LocalReferenceAnalyzer
import com.bedrockforge.engine.reference.ReconstructionItem
import com.bedrockforge.engine.reference.ReconstructionPlan
import com.bedrockforge.engine.reference.ReferenceProfile
import com.bedrockforge.engine.reference.VisualFingerprint
import com.bedrockforge.engine.reference.WorldBlueprint
import com.bedrockforge.engine.validation.PackValidator
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.core.OpenAiCompatibleProvider
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.Screen
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeChip
import com.bedrockforge.studio.ui.components.ForgeProgress
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.projects.ConfirmDialog
import com.bedrockforge.studio.ui.projects.forgeFieldColors
import com.bedrockforge.studio.ui.projects.tint
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private enum class RefTab(val label: String) {
    ANALYZE("Analyze"), RECOVER("Recover"), RECONSTRUCT("Plan"), PROFILES("Profiles"), BLUEPRINT("Blueprint")
}

@Composable
fun ReferenceStudioScreen(vm: ForgeViewModel, navigator: AppNavigator, picker: DocumentPicker) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(RefTab.ANALYZE) }
    var busy by remember { mutableStateOf<String?>(null) }
    var shots by remember { mutableStateOf<List<String>>(emptyList()) }
    var activeImage by remember { mutableStateOf<PngCodec.Image?>(null) }
    var activePath by remember { mutableStateOf<String?>(null) }
    var fingerprint by remember { mutableStateOf<VisualFingerprint?>(null) }
    var detected by remember { mutableStateOf<List<DetectedElement>>(emptyList()) }
    var matches by remember { mutableStateOf<List<AssetMatch>>(emptyList()) }
    var plan by remember { mutableStateOf<List<ReconstructionItem>>(emptyList()) }
    var crop by remember { mutableStateOf<Rect?>(null) }
    var loadedPack by remember { mutableStateOf<ImportedPack?>(null) }
    var profileName by remember { mutableStateOf("") }
    var profiles by remember { mutableStateOf(vm.container.references.profiles()) }
    var blueprints by remember { mutableStateOf(vm.container.references.blueprints()) }
    var blueprintName by remember { mutableStateOf("") }
    var blueprintBlocks by remember { mutableStateOf("") }
    var resolution by remember { mutableIntStateOf(128) }
    var genPrompt by remember { mutableStateOf("") }
    var targetProjectId by remember { mutableStateOf(vm.projects.value.firstOrNull()?.id ?: "") }
    var deleteProfile by remember { mutableStateOf<ReferenceProfile?>(null) }
    var pendingSkyFaces by remember { mutableStateOf<List<IntArray>?>(null) }
    var pendingGenerated by remember { mutableStateOf<Map<String, ByteArray>>(emptyMap()) }
    val settings = vm.settings.value
    val providerReady = settings.aiEndpoint.isNotBlank() && settings.aiModel.isNotBlank()

    fun loadScreenshot(path: String) {
        activePath = path
        val img = runCatching { ImageCodec.decode(File(path).readBytes(), 1600) }.getOrNull()
        activeImage = img
        if (img != null) {
            fingerprint = LocalReferenceAnalyzer.fingerprint(img.pixels, img.width, img.height)
            val skyRows = ImageMath.estimateSkyRegion(img.pixels, img.width, img.height)
            val skyStats = ImageMath.analyzeColors(img.pixels, maxOf(1, img.width / 64), 6)
            val hudStart = (img.height * 0.78).toInt()
            val hudStats = ImageMath.analyzeColors(
                img.pixels.copyOfRange(hudStart * img.width, minOf(img.height, hudStart + 64) * img.width),
                maxOf(1, img.width / 64), 4
            )
            detected = listOf(
                DetectedElement("Sky region (upper ${skyRows}px)", AssetCategory.SKY,
                    0.75f, null, "Local edge/color heuristic; inspect to confirm"),
                DetectedElement("Dominant color ${String.format("#%06X", skyStats.dominant and 0xFFFFFF)}",
                    AssetCategory.OTHER, 0.9f, null, "Measured from pixels"),
                DetectedElement("Lower HUD / hotbar region", AssetCategory.UI,
                    0.55f, null, "Heuristic bottom-band analysis: brightness ${"%.0f".format(hudStats.brightness * 100)}%")
            )
        }
    }

    fun addPlanItem(item: ReconstructionItem) {
        plan = plan.filterNot { it.id == item.id } + item
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ForgeTopBar("Reference-to-Pack AI", "Screenshot analysis & reconstruction", onBack = { navigator.pop() }) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RefTab.entries.forEach { t ->
                    ForgeChip(t.label, t == tab, onClick = { tab = t })
                }
            }
        }

        if (tab == RefTab.ANALYZE) {
            item {
                ForgeCard {
                    ForgeButton("Import Screenshots", icon = Icons.Default.Upload,
                        modifier = Modifier.fillMaxWidth()) {
                        picker.pickMany(DocumentPicker.IMAGE_TYPES) { uris ->
                            scope.launch {
                                busy = "Analysing screenshots…"
                                val added = mutableListOf<String>()
                                uris.forEach { uri ->
                                    runCatching {
                                        val bytes = vm.readBytes(vm.appContext, uri)
                                        val img = ImageCodec.decode(bytes, 1600)
                                        val path = vm.container.references.saveScreenshot(
                                            ImageCodec.encodePng(img),
                                            DocumentPicker.fileName(vm.appContext, uri).substringBeforeLast('.')
                                        )
                                        added += path
                                    }
                                }
                                shots = added + shots
                                added.firstOrNull()?.let { loadScreenshot(it) }
                                busy = null
                                navigator.notify("Analysed ${added.size} screenshot(s) locally")
                            }
                        }
                    }
                    if (shots.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            shots.take(6).forEachIndexed { idx, path ->
                                ForgeChip("Shot ${idx + 1}", path == activePath, onClick = { loadScreenshot(path) })
                            }
                        }
                    }
                }
            }
            activeImage?.let { img ->
                item {
                    val bmp = remember(img) { ImageCodec.toBitmap(img) }
                    ForgeCard {
                        Image(bmp.asImageBitmap(), "Reference screenshot",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                        Spacer(Modifier.height(8.dp))
                        Text("${img.width}×${img.height} · Local pixel analysis (no internet required)",
                            color = ForgeColors.Muted, fontSize = 11.sp)
                    }
                }
            }
            fingerprint?.let { fp ->
                item {
                    ForgeCard(accent = true) {
                        Text("Visual Fingerprint", color = ForgeColors.Text,
                            fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(fp.summary(), color = LocalForgeTheme.current.accent.primary, fontSize = 12.sp)
                        Text("Pixel-art score: ${"%.0f".format(fp.pixelArtScore * 100)}% · Edge density: ${"%.0f".format(fp.edgeDensity * 100)}%",
                            color = ForgeColors.Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        fp.notes.forEach { Text("• $it", color = ForgeColors.Muted, fontSize = 11.sp) }
                        Spacer(Modifier.height(10.dp))
                        Text("Extracted palette", color = ForgeColors.Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            fp.palette.forEach { c ->
                                Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp))
                                    .background(Color(c))
                                    .border(1.dp, ForgeColors.Border, RoundedCornerShape(6.dp)))
                            }
                        }
                    }
                }
            }
            if (detected.isNotEmpty()) {
                item { SectionHeader("Detected Elements (heuristic)", "Local analysis — verify visually") }
                items(detected, key = { it.label }) { el ->
                    ForgeCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(el.label, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(el.notes, color = ForgeColors.Muted, fontSize = 10.sp)
                            }
                            StatusPill("${"%.0f".format(el.confidence * 100)}%", el.category.tint())
                        }
                    }
                }
            }
            if (providerReady) {
                item {
                    ForgeButton("Run External Vision Analysis", icon = Icons.Default.AutoAwesome,
                        primary = false, modifier = Modifier.fillMaxWidth()) {
                        scope.launch {
                            val img = activeImage ?: return@launch
                            busy = "Contacting configured provider…"
                            val provider = OpenAiCompatibleProvider(
                                settings.aiEndpoint, settings.aiModel, settings.aiApiKey)
                            runCatching {
                                val result = withContext(Dispatchers.IO) {
                                    provider.analyze(ImageCodec.encodePng(img))
                                }
                                detected = detected + result.getOrThrow()
                                navigator.notify("External vision added ${result.getOrThrow().size} elements")
                            }.onFailure { navigator.notify("Provider error: ${it.message}") }
                            busy = null
                        }
                    }
                }
            } else {
                item {
                    Text("Optional: configure an external vision/generation endpoint in Settings for AI detection and texture generation. Local analysis works offline.",
                        color = ForgeColors.Subtle, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }

        if (tab == RefTab.RECOVER) {
            item {
                ForgeCard(accent = true) {
                    Text("Original Asset Recovery", color = ForgeColors.Text,
                        fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Import a source .mcpack and compare its textures against a crop of your screenshot. Matches are heuristic color/pixel comparisons, never claimed as exact unless verified.",
                        color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
                    Spacer(Modifier.height(10.dp))
                    ForgeButton("Load Source Pack (.mcpack/.zip)", icon = Icons.Default.Upload,
                        modifier = Modifier.fillMaxWidth()) {
                        picker.pickOne(DocumentPicker.ARCHIVE_TYPES) { uri ->
                            scope.launch {
                                busy = "Indexing source pack…"
                                runCatching {
                                    val tmp = File(vm.appContext.cacheDir, "ref_pack_${System.currentTimeMillis()}.zip")
                                    tmp.writeBytes(vm.readBytes(vm.appContext, uri))
                                    loadedPack = vm.container.library.importPackArchive(tmp)
                                    tmp.delete()
                                }.onFailure { navigator.notify("Pack load failed: ${it.message}") }
                                busy = null
                            }
                        }
                    }
                    loadedPack?.let { pack ->
                        Spacer(Modifier.height(8.dp))
                        StatusPill("${pack.assets.size} assets indexed · ${pack.name}", ForgeColors.Success)
                    }
                }
            }
            activeImage?.let { img ->
                item {
                    ForgeCard {
                        Text("Select comparison region", color = ForgeColors.Text,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Full", "Upper", "Center", "Lower").forEach { region ->
                                ForgeChip(region, crop == null && region == "Full",
                                    onClick = {
                                        crop = when (region) {
                                            "Upper" -> Rect(0f, 0f, img.width.toFloat(), img.height * 0.4f)
                                            "Center" -> Rect(img.width * 0.25f, img.height * 0.25f,
                                                img.width * 0.75f, img.height * 0.75f)
                                            "Lower" -> Rect(0f, img.height * 0.6f, img.width.toFloat(), img.height.toFloat())
                                            else -> Rect(0f, 0f, img.width.toFloat(), img.height.toFloat())
                                        }
                                    })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        val bmp = remember(img) { ImageCodec.toBitmap(img) }
                        var boxSize by remember { mutableStateOf(IntSize.Zero) }
                        var dragStart by remember { mutableStateOf<Offset?>(null) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ForgeColors.Base)
                                .onSizeChanged { boxSize = it }
                                .pointerInput(img) {
                                    detectDragGestures(
                                        onDragStart = { dragStart = it },
                                        onDragEnd = { dragStart = null }
                                    ) { change, _ ->
                                        val start = dragStart ?: change.position
                                        val scaleX = img.width.toFloat() / boxSize.width.coerceAtLeast(1)
                                        val scaleY = img.height.toFloat() / boxSize.height.coerceAtLeast(1)
                                        val a = Offset(start.x * scaleX, start.y * scaleY)
                                        val b = Offset(change.position.x * scaleX, change.position.y * scaleY)
                                        crop = Rect(
                                            minOf(a.x, b.x).coerceIn(0f, img.width.toFloat()),
                                            minOf(a.y, b.y).coerceIn(0f, img.height.toFloat()),
                                            maxOf(a.x, b.x).coerceIn(1f, img.width.toFloat()),
                                            maxOf(a.y, b.y).coerceIn(1f, img.height.toFloat())
                                        )
                                    }
                                }
                        ) {
                            Image(bmp.asImageBitmap(), "Reference for crop",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                            val cropColor = LocalForgeTheme.current.accent.primary
                            Canvas(Modifier.fillMaxSize()) {
                                val c = crop
                                if (c != null && boxSize.width > 0) {
                                    val sx = boxSize.width.toFloat() / img.width
                                    val sy = boxSize.height.toFloat() / img.height
                                    drawRect(
                                        color = cropColor,
                                        topLeft = Offset(c.left * sx, c.top * sy),
                                        size = androidx.compose.ui.geometry.Size(c.width * sx, c.height * sy),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(2f)
                                    )
                                }
                            }
                        }
                        Text("Drag on the image to draw a custom crop. Crop: ${crop?.let { "${it.width.toInt()}×${it.height.toInt()}" } ?: "full image"}",
                            color = ForgeColors.Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        ForgeButton("Compare Against Indexed Pack", icon = Icons.Default.AutoAwesome,
                            enabled = loadedPack != null) {
                            scope.launch {
                                busy = "Comparing textures…"
                                val pack = loadedPack ?: return@launch
                                val rect = crop ?: Rect(0f, 0f, img.width.toFloat(), img.height.toFloat())
                                val cropped = ImageMath.crop(img.pixels, img.width, img.height,
                                    rect.left.toInt(), rect.top.toInt(),
                                    rect.right.toInt().coerceAtMost(img.width),
                                    rect.bottom.toInt().coerceAtMost(img.height))
                                val candidates = withContext(Dispatchers.IO) {
                                    pack.assets.filter { it.format == "png" }.take(90).mapNotNull { asset ->
                                        val data = runCatching { File(asset.sourcePath).readBytes() }.getOrNull() ?: return@mapNotNull null
                                        val tex = runCatching { PngCodec.decode(data) }.getOrNull() ?: return@mapNotNull null
                                        if (tex.width * tex.height > 1_000_000) return@mapNotNull null
                                        asset.relativePath to tex.pixels
                                    }
                                }
                                matches = LocalReferenceAnalyzer.matchCandidates(
                                    cropped.first, cropped.second, cropped.third, candidates
                                ).take(20)
                                busy = null
                                navigator.notify("Compared ${candidates.size} textures")
                            }
                        }
                    }
                }
            }
            if (matches.isNotEmpty()) {
                item { SectionHeader("Candidate Matches", "Confidence is heuristic — approve only verified assets") }
                items(matches, key = { it.assetPath }) { match ->
                    val fileName = match.assetPath.substringAfterLast('/')
                    val src = loadedPack?.let { File(it.root, match.assetPath) }
                    ForgeCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp))
                                .background(ForgeColors.Base).border(1.dp, ForgeColors.Border, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center) {
                                val bmp = remember(src?.absolutePath) {
                                    src?.takeIf { it.isFile }?.let { runCatching { ImageCodec.toBitmap(ImageCodec.decode(it.readBytes(), 128)) }.getOrNull() }
                                }
                                if (bmp != null) Image(bmp.asImageBitmap(), null, modifier = Modifier.size(44.dp))
                                else Text("—", color = ForgeColors.Subtle)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(fileName, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("${"%.0f".format(match.confidence * 100)}% · ${match.matchedBy}",
                                    color = ForgeColors.Muted, fontSize = 10.sp)
                                Text("Unverified approximation", color = ForgeColors.Warning, fontSize = 9.sp)
                            }
                            ForgeButton("Approve", primary = false) {
                                val cat = when (match.category) {
                                    AssetCategory.ITEM -> "textures/items/"
                                    AssetCategory.BLOCK -> "textures/blocks/"
                                    AssetCategory.UI -> "textures/ui/"
                                    AssetCategory.SKY -> "textures/environment/"
                                    else -> "textures/"
                                }
                                addPlanItem(ReconstructionItem(
                                    id = UUID.randomUUID().toString(),
                                    label = fileName,
                                    category = match.category,
                                    targetPath = cat + fileName,
                                    source = ReconstructionItem.Source.ORIGINAL_MATCH,
                                    approved = true,
                                    confidence = match.confidence,
                                    status = "approved"
                                ))
                                navigator.notify("Added '$fileName' to reconstruction plan")
                            }
                        }
                    }
                }
            }
        }

        if (tab == RefTab.RECONSTRUCT) {
            item { SectionHeader("Sky Reconstruction", "From equirectangular panorama or ordinary screenshot") }
            item {
                ForgeCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(64, 128, 256).forEach { r ->
                            ForgeChip("$r px", resolution == r, onClick = { resolution = r })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    ForgeButton("360° Panorama → Cubemap in Plan", icon = Icons.Default.Upload,
                        enabled = activeImage != null, modifier = Modifier.fillMaxWidth()) {
                        val img = activeImage ?: return@ForgeButton
                        scope.launch {
                            val ratio = img.width.toFloat() / img.height
                            if (ratio !in 1.7f..2.3f) {
                                navigator.notify("Need a 2:1 equirectangular panorama (found ${"%.2f".format(ratio)}:1)")
                                return@launch
                            }
                            busy = "Converting panorama…"
                            val faces = ImageMath.equirectToCubemap(img.pixels, img.width, img.height, resolution)
                            faces.forEachIndexed { i, face ->
                                val name = "cubemap_$i.png"
                                addPlanItem(ReconstructionItem(
                                    id = "sky_$i", label = name, category = AssetCategory.SKY,
                                    targetPath = "textures/environment/overworld_cubemap/$name",
                                    source = ReconstructionItem.Source.ORIGINAL_MATCH,
                                    approved = true, confidence = 0.8f, status = "panorama-derived"
                                ))
                            }
                            pendingSkyFaces = faces
                            busy = null
                            navigator.notify("Added 6 panorama-derived faces to plan")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ForgeButton("Approximate Cubemap from Screenshot", icon = Icons.Default.Image,
                        enabled = activeImage != null, primary = false, modifier = Modifier.fillMaxWidth()) {
                        val img = activeImage ?: return@ForgeButton
                        scope.launch {
                            busy = "Estimating sky…"
                            val faces = ImageMath.screenshotToApproxCubemap(
                                img.pixels, img.width, img.height, resolution)
                            faces.forEachIndexed { i, face ->
                                addPlanItem(ReconstructionItem(
                                    id = "sky_approx_$i", label = "cubemap_$i.png (approx)",
                                    category = AssetCategory.SKY,
                                    targetPath = "textures/environment/overworld_cubemap/cubemap_$i.png",
                                    source = ReconstructionItem.Source.LOCAL_APPROXIMATION,
                                    approved = false, confidence = 0.35f, status = "approximation"
                                ))
                            }
                            pendingSkyFaces = faces
                            busy = null
                            navigator.notify("Approximate sky added — review before approving")
                        }
                    }
                    Text("A normal screenshot is not a 360° environment. Approximations are marked and require your approval.",
                        color = ForgeColors.Warning, fontSize = 10.sp, lineHeight = 15.sp)
                }
            }
            if (providerReady) {
                item {
                    ForgeCard {
                        Text("External Texture Generation", color = ForgeColors.Text,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Uses your configured endpoint (internet required). Generated assets are unverified until approved.",
                            color = ForgeColors.Muted, fontSize = 10.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = genPrompt, onValueChange = { genPrompt = it },
                            label = { Text("Texture prompt (e.g. 'glowing ruby ore block')") },
                            modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors())
                        Spacer(Modifier.height(8.dp))
                        ForgeButton("Generate 16×16 Texture", icon = Icons.Default.AutoAwesome,
                            enabled = genPrompt.isNotBlank()) {
                            scope.launch {
                                busy = "Generating via configured provider…"
                                runCatching {
                                    val provider = OpenAiCompatibleProvider(
                                        settings.aiEndpoint, settings.aiModel, settings.aiApiKey)
                                    val bytes = withContext(Dispatchers.IO) {
                                        provider.generateTexture(genPrompt, null, 16, 16).getOrThrow()
                                    }
                                    val img = ImageCodec.decode(bytes)
                                    val name = "gen_${System.currentTimeMillis()}.png"
                                    pendingGenerated = pendingGenerated + (name to ImageCodec.encodePng(img))
                                    addPlanItem(ReconstructionItem(
                                        id = name, label = name, category = AssetCategory.BLOCK,
                                        targetPath = "textures/blocks/$name",
                                        source = ReconstructionItem.Source.GENERATED_BY_PROVIDER,
                                        approved = false, confidence = 0f, status = "generated"
                                    ))
                                    navigator.notify("Generated '$name' — approve after review")
                                }.onFailure { navigator.notify("Generation failed: ${it.message}") }
                                busy = null
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Editable Reconstruction Plan", "${plan.size} items · ${plan.count { it.approved }} approved") }
            if (plan.isEmpty()) {
                item { Text("Approve matches or generate approximations to build a plan.",
                    color = ForgeColors.Muted, fontSize = 12.sp) }
            }
            items(plan, key = { it.id }) { item ->
                ForgeCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.label, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(item.targetPath, color = ForgeColors.Muted, fontSize = 10.sp)
                            StatusPill(if (item.approved) "APPROVED" else "PENDING",
                                if (item.approved) ForgeColors.Success else ForgeColors.Warning)
                        }
                        ForgeButton(if (item.approved) "Reject" else "Approve", primary = false) {
                            plan = plan.map {
                                if (it.id == item.id) it.copy(approved = !it.approved,
                                    status = if (!it.approved) "approved" else "rejected") else it
                            }
                        }
                        androidx.compose.material3.IconButton(onClick = { plan = plan.filterNot { it.id == item.id } }) {
                            Icon(Icons.Default.Delete, "Remove", tint = ForgeColors.Danger)
                        }
                    }
                }
            }
            item {
                ForgeCard(accent = true) {
                    Text("Apply approved items to a project", color = ForgeColors.Text,
                        fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        vm.projects.value.forEach { p ->
                            ForgeChip(p.displayName.take(16), targetProjectId == p.id,
                                onClick = { targetProjectId = p.id })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ForgeButton("Apply Plan & Validate", icon = Icons.Default.Save,
                        enabled = targetProjectId.isNotBlank() && plan.any { it.approved }) {
                        scope.launch {
                            busy = "Applying reconstruction plan…"
                            var applied = 0
                            val errors = mutableListOf<String>()
                            plan.filter { it.approved }.forEach { item ->
                                runCatching {
                                    val bytes: ByteArray? = when (item.source) {
                                        ReconstructionItem.Source.ORIGINAL_MATCH -> {
                                            val packPath = matches.firstOrNull {
                                                it.assetPath.substringAfterLast('/') == item.label
                                            }?.assetPath
                                            val f = loadedPack?.let { p -> packPath?.let { p.root.resolve(it) } }
                                            f?.takeIf { it.isFile }?.readBytes()
                                        }
                                        ReconstructionItem.Source.LOCAL_APPROXIMATION -> {
                                            val idx = Regex("cubemap_([0-5])").find(item.label)?.groupValues?.get(1)?.toIntOrNull()
                                            idx?.let { pendingSkyFaces?.getOrNull(it) }?.let {
                                                PngCodec.encode(it, resolution, resolution)
                                            }
                                        }
                                        ReconstructionItem.Source.GENERATED_BY_PROVIDER -> pendingGenerated[item.label]
                                        ReconstructionItem.Source.MANUAL_UPLOAD -> null
                                    }
                                    if (bytes == null) throw IllegalStateException("Source bytes unavailable for ${item.label}")
                                    vm.container.projects.importBytes(targetProjectId, item.targetPath, bytes,
                                        ConflictPolicy.RENAME)
                                    applied++
                                }.onFailure { errors += it.message ?: "Error" }
                            }
                            val report = vm.container.projects.validate(targetProjectId)
                            vm.container.projects.clearValidationStage(targetProjectId)
                            vm.refresh()
                            busy = null
                            navigator.notify("Applied $applied asset(s) · validation: ${report.errors.size} errors" +
                                if (errors.isNotEmpty()) " · ${errors.first()}" else "")
                        }
                    }
                    Text("Never overwrites existing project assets; paths are renamed on conflict.",
                        color = ForgeColors.Subtle, fontSize = 10.sp)
                }
            }
        }

        if (tab == RefTab.PROFILES) {
            item {
                ForgeCard {
                    Text("Save Reference Profile", color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    OutlinedTextField(value = profileName, onValueChange = { profileName = it },
                        label = { Text("Profile name (e.g. Nebula PvP)") },
                        modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors())
                    Spacer(Modifier.height(8.dp))
                    ForgeButton("Save Profile", icon = Icons.Default.Save,
                        enabled = profileName.isNotBlank() && fingerprint != null) {
                        val fp = fingerprint ?: return@ForgeButton
                        val profile = ReferenceProfile(
                            id = UUID.randomUUID().toString(),
                            name = profileName.trim(),
                            screenshotPaths = shots,
                            fingerprint = fp,
                            detected = detected,
                            matches = matches,
                            skyConfigJson = if (pendingSkyFaces != null) "generated_approximation" else null,
                            reconstructionSettings = mapOf("resolution" to resolution.toString())
                        )
                        vm.container.references.saveProfile(profile)
                        profiles = vm.container.references.profiles()
                        profileName = ""
                        navigator.notify("Saved Reference Profile '${profile.name}'")
                    }
                }
            }
            item { SectionHeader("Saved Profiles", "${profiles.size} reusable references") }
            items(profiles, key = { it.id }) { profile ->
                ForgeCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(profile.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("${profile.screenshotPaths.size} shots · ${profile.matches.size} matches · ${profile.fingerprint.summary()}",
                                color = ForgeColors.Muted, fontSize = 10.sp)
                        }
                        androidx.compose.material3.IconButton(onClick = { deleteProfile = profile }) {
                            Icon(Icons.Default.Delete, "Delete", tint = ForgeColors.Danger)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ForgeButton("Load Profile", primary = false) {
                        shots = profile.screenshotPaths
                        fingerprint = profile.fingerprint
                        detected = profile.detected
                        matches = profile.matches
                        resolution = profile.reconstructionSettings["resolution"]?.toIntOrNull() ?: 128
                        shots.firstOrNull()?.let { loadScreenshot(it) }
                        tab = RefTab.ANALYZE
                        navigator.notify("Loaded '${profile.name}'")
                    }
                }
            }
        }

        if (tab == RefTab.BLUEPRINT) {
            item {
                ForgeCard(accent = true) {
                    Text("World Blueprint Mode", color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Blueprints are separate from resource packs. They record a block palette, item list and reference images to guide world construction.",
                        color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = blueprintName, onValueChange = { blueprintName = it },
                        label = { Text("Blueprint name") }, modifier = Modifier.fillMaxWidth(),
                        colors = forgeFieldColors())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = blueprintBlocks, onValueChange = { blueprintBlocks = it },
                        label = { Text("Block palette (comma separated, e.g. stone, oak_planks, glass)") },
                        modifier = Modifier.fillMaxWidth(), colors = forgeFieldColors())
                    Spacer(Modifier.height(8.dp))
                    ForgeButton("Create & Save Blueprint", icon = Icons.Default.Add,
                        enabled = blueprintName.isNotBlank()) {
                        val palette = blueprintBlocks.split(',').map { it.trim() }.filter { it.isNotBlank() }
                            .ifEmpty { detected.filter { it.category == AssetCategory.BLOCK }.map { it.label } }
                        val items = detected.filter { it.category == AssetCategory.ITEM }.map { it.label }
                        val bp = WorldBlueprint(
                            id = UUID.randomUUID().toString(),
                            name = blueprintName.trim(),
                            referenceProfileId = "",
                            blockPalette = palette,
                            itemList = items,
                            referenceImages = shots,
                            estimatedMaterials = palette.associateWith { 64 },
                            buildSteps = listOf(
                                "Gather ${palette.size} block types",
                                "Lay out the primary silhouette using the reference screenshots",
                                "Apply detailing and lighting; verify against reference palette"
                            )
                        )
                        vm.container.references.saveBlueprint(bp)
                        blueprints = vm.container.references.blueprints()
                        blueprintName = ""
                        navigator.notify("Saved blueprint '${bp.name}' (resource packs do not place blocks)")
                    }
                }
            }
            item { SectionHeader("Saved Blueprints", "${blueprints.size}") }
            items(blueprints, key = { it.id }) { bp ->
                ForgeCard {
                    Text(bp.name, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Blocks: ${bp.blockPalette.joinToString(", ").take(140)}",
                        color = ForgeColors.Muted, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ForgeButton("Export JSON", primary = false) {
                            val json = com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(bp)
                            vm.container.exporter.exportAsset("${bp.name.replace(' ', '_')}.json",
                                json.toByteArray(Charsets.UTF_8), "${bp.name.replace(' ', '_')}.json")
                            navigator.notify("Blueprint JSON saved to Downloads")
                        }
                        ForgeButton("Delete", primary = false) {
                            vm.container.references.deleteBlueprint(bp.id)
                            blueprints = vm.container.references.blueprints()
                        }
                    }
                }
            }
        }
    }

    if (busy != null) ForgeProgress(busy!!)
    deleteProfile?.let { p ->
        ConfirmDialog("Delete profile?", "Remove '${p.name}' from saved references?",
            "Delete", true, onConfirm = {
                vm.container.references.deleteProfile(p.id)
                profiles = vm.container.references.profiles()
                deleteProfile = null
            }, onDismiss = { deleteProfile = null })
    }
}

