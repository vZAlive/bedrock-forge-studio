package com.bedrockforge.studio.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.model.PackType
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.Screen
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.SectionHeader
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.projects.CreatePackSheet
import com.bedrockforge.studio.ui.theme.AccentBrush
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.ForgeSpring
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import com.bedrockforge.studio.ui.theme.cardShape
import com.bedrockforge.studio.ui.theme.springPress
import kotlinx.coroutines.delay
import java.io.File

/** Lives as long as the process, so returning to Home does not replay the splash. */
private var splashShown = false

@Composable
fun DashboardScreen(vm: ForgeViewModel, navigator: AppNavigator) {
    var splash by remember { mutableStateOf(!splashShown) }
    var showCreate by remember { mutableStateOf(false) }
    var pendingStudio by remember { mutableStateOf<((String) -> Screen)?>(null) }
    var chooseFor by remember { mutableStateOf<((String) -> Screen)?>(null) }

    LaunchedEffect(Unit) {
        if (splash) {
            delay(if (vm.settings.value.reducedMotion) 200 else 950)
            splashShown = true
            splash = false
        }
    }

    AnimatedVisibility(
        visible = splash,
        exit = fadeOut() + scaleOut(targetScale = 1.08f, animationSpec = tween(420))
    ) {
        SplashScreen()
    }

    if (!splash) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentBrush()),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Layers, null, tint = ForgeColors.Base, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("BEDROCK FORGE", color = ForgeColors.Text, fontWeight = FontWeight.Black,
                            fontSize = 16.sp, letterSpacing = 1.2.sp)
                        Text("STUDIO", color = LocalForgeTheme.current.accent.primary,
                            fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 3.sp)
                    }
                    IconButton(onClick = { navigator.push(Screen.Settings) }) {
                        Icon(Icons.Default.Settings, "Settings", tint = ForgeColors.Muted)
                    }
                }
            }

            item {
                HeroCard(
                    projectCount = vm.projects.value.size,
                    assetCount = vm.assetCountByProject.value.values.sum(),
                    onCreate = { showCreate = true },
                    onOpen = { navigator.push(Screen.Projects) }
                )
            }

            item {
                ForgeCard(onClick = { navigator.push(Screen.Shot) }, accent = true) {
                    Column {
                        Text("Screenshot to Pack", color = ForgeColors.Text, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        Text("Pick blocks, swords and items out of a picture", color = ForgeColors.Muted, fontSize = 12.sp)
                    }
                }
            }

            item {
                SectionHeader("Recent Projects", "Your local forge workspace")
            }

            item {
                val recent = vm.projects.value.take(6)
                if (recent.isEmpty()) {
                    ForgeCard(onClick = { showCreate = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).clip(CircleShape)
                                    .background(LocalForgeTheme.current.accent.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, null, tint = LocalForgeTheme.current.accent.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Start your first pack", color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Create a project to begin composing assets", color = ForgeColors.Muted, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        recent.forEach { p ->
                            ProjectCard(
                                name = p.displayName,
                                type = p.packType.name,
                                version = p.targetVersion.semver,
                                assetCount = vm.assetCountByProject.value[p.id] ?: 0,
                                iconFile = File(vm.container.projects.projectDir(p.id), "pack_icon.png"),
                                status = p.exportStatus.name
                            ) { navigator.push(Screen.ProjectDetail(p.id)) }
                        }
                    }
                }
            }

            item { SectionHeader("Creative Studios", "Import, edit and compose real assets") }

            item {
                val studios = listOf(
                    StudioTile("Sky Studio", "Cubemaps & 360°", Icons.Default.ViewInAr, Color(0xFF38BDF8)) { id -> Screen.SkyStudio(id) },
                    StudioTile("Item Studio", "Icons & atlas", Icons.Default.AutoAwesome, Color(0xFFC084FC)) { id -> Screen.ItemStudio(id) },
                    StudioTile("Block Studio", "Faces & terrain", Icons.Default.Widgets, Color(0xFF34D399)) { id -> Screen.BlockStudio(id) },
                    StudioTile("Texture Editor", "Pixel art tools", Icons.Default.Palette, Color(0xFFFBBF24)) { id -> Screen.TextureEditor(id, null) },
                    StudioTile("UI & HUD", "Interface assets", Icons.Default.Layers, Color(0xFF60A5FA)) { id -> Screen.UiStudio(id) },
                    StudioTile("Sound Studio", "OGG & WAV", Icons.Default.MusicNote, Color(0xFFFB7185)) { id -> Screen.SoundStudio(id) },
                    StudioTile("Reference AI", "Screenshot → pack", Icons.Default.Image, Color(0xFFF472B6), null),
                    StudioTile("Validator", "Structure checks", Icons.Default.Shield, Color(0xFF2DD4BF)) { id -> Screen.Validation(id) }
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    studios.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { tile ->
                                Box(Modifier.weight(1f)) {
                                    StudioCard(tile) {
                                        if (tile.target != null) {
                                            if (vm.projects.value.size == 1) {
                                                navigator.push(tile.target(vm.projects.value.first().id))
                                            } else if (vm.projects.value.size > 1) {
                                                chooseFor = tile.target
                                            } else {
                                                pendingStudio = tile.target
                                                showCreate = true
                                            }
                                        } else navigator.push(Screen.ReferenceStudio)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Workspace", "Manage, import and export") }

            item {
                val actions = listOf(
                    "Asset Library" to Icons.Default.Layers,
                    "Import Pack" to Icons.Default.FolderOpen,
                    "All Projects" to Icons.Default.Widgets
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ForgeButton("Library", icon = Icons.Default.Layers, primary = false,
                        modifier = Modifier.weight(1f)) { navigator.push(Screen.AssetLibrary) }
                    ForgeButton("Projects", icon = Icons.Default.FolderOpen, primary = false,
                        modifier = Modifier.weight(1f)) { navigator.push(Screen.Projects) }
                }
            }
        }
    }

    chooseFor?.let { target ->
        AlertDialog(
            onDismissRequest = { chooseFor = null },
            title = { Text("Which project?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    vm.projects.value.forEach { project ->
                        TextButton(onClick = { chooseFor = null; navigator.push(target(project.id)) },
                            modifier = Modifier.fillMaxWidth()) { Text(project.displayName) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { chooseFor = null }) { Text("Cancel") } }
        )
    }

    if (showCreate) {
        CreatePackSheet(
            vm = vm,
            onDismiss = { showCreate = false; pendingStudio = null },
            onCreated = { project ->
                showCreate = false
                val target = pendingStudio?.invoke(project.id)
                pendingStudio = null
                if (target != null) navigator.push(target)
                else navigator.push(Screen.ProjectDetail(project.id))
            }
        )
    }
}

@Composable
private fun SplashScreen() {
    val infinite = rememberInfiniteTransition(label = "splash")
    val rotation by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "rot")
    val scale by animateFloatAsState(1f, ForgeSpring, label = "scale")
    Box(
        Modifier
            .fillMaxSize()
            .background(ForgeColors.Base),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(96.dp)
                    .graphicsLayer(scaleX = scale, scaleY = scale, rotationZ = rotation * 0.15f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(AccentBrush()),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Layers, null, tint = ForgeColors.Base, modifier = Modifier.size(52.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text("BEDROCK FORGE", color = ForgeColors.Text, fontWeight = FontWeight.Black,
                fontSize = 20.sp, letterSpacing = 2.sp)
            Text("STUDIO", color = LocalForgeTheme.current.accent.primary,
                fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 5.sp)
        }
    }
}

@Composable
private fun HeroCard(projectCount: Int, assetCount: Int, onCreate: () -> Unit, onOpen: () -> Unit) {
    val accent = LocalForgeTheme.current.accent
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape())
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF171D2B),
                        accent.primary.copy(alpha = 0.18f),
                        accent.secondary.copy(alpha = 0.14f)
                    )
                )
            )
            .border(1.dp, accent.primary.copy(alpha = 0.36f), cardShape())
            .drawWithContent {
                drawContent()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.primary.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.9f, 0f),
                        radius = size.width * 0.7f
                    ),
                    center = Offset(size.width * 0.9f, 0f),
                    radius = size.width * 0.7f
                )
            }
            .padding(18.dp)
    ) {
        Column {
            StatusPill("OFFLINE CREATIVE SUITE", accent.primary)
            Spacer(Modifier.height(10.dp))
            Text("Forge your own\nBedrock packs.", color = ForgeColors.Text,
                fontWeight = FontWeight.Black, fontSize = 23.sp, lineHeight = 28.sp)
            Spacer(Modifier.height(6.dp))
            Text("Import assets, edit pixel art, compose manifests and export .mcpack.",
                color = ForgeColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ForgeButton("Create New Pack", icon = Icons.Default.Add, modifier = Modifier.weight(1f), onClick = onCreate)
                ForgeButton("Open", icon = Icons.Default.FolderOpen, primary = false, onClick = onOpen)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("$projectCount projects", color = ForgeColors.Muted, fontSize = 11.sp)
                Text("$assetCount assets", color = ForgeColors.Muted, fontSize = 11.sp)
                Text("v1.21 ready", color = accent.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ProjectCard(
    name: String, type: String, version: String, assetCount: Int,
    iconFile: File, status: String, onClick: () -> Unit
) {
    val accent = LocalForgeTheme.current.accent
    ForgeCard(modifier = Modifier.width(176.dp), onClick = onClick, accent = true) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val bmp = remember(iconFile.absolutePath, iconFile.lastModified()) {
                    runCatching { ImageCodec.toBitmap(ImageCodec.decode(iconFile.readBytes(), 128)) }.getOrNull()
                }
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                        .background(ForgeColors.Base)
                        .border(1.dp, accent.primary.copy(alpha = 0.3f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) Image(bmp.asImageBitmap(), null, modifier = Modifier.size(40.dp))
                    else Icon(Icons.Default.Layers, null, tint = accent.primary)
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(status, if (status == "EXPORTED") ForgeColors.Success else accent.primary)
            }
            Spacer(Modifier.height(10.dp))
            Text(name, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text("$type · MC $version", color = ForgeColors.Muted, fontSize = 11.sp)
            Text("$assetCount assets", color = accent.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private data class StudioTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val target: ((String) -> Screen)?
)

@Composable
private fun StudioCard(tile: StudioTile, onClick: () -> Unit) {
    ForgeCard(onClick = onClick) {
        Column {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                    .background(tile.tint.copy(alpha = 0.16f))
                    .border(1.dp, tile.tint.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(tile.icon, null, tint = tile.tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(tile.title, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tile.subtitle, color = ForgeColors.Muted, fontSize = 10.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
