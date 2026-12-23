package com.bedrockforge.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedrockforge.studio.core.DocumentPicker
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.Screen
import com.bedrockforge.studio.ui.dashboard.DashboardScreen
import com.bedrockforge.studio.ui.library.AssetLibraryScreen
import com.bedrockforge.studio.ui.projects.ProjectDetailScreen
import com.bedrockforge.studio.ui.projects.ProjectsScreen
import com.bedrockforge.studio.ui.settings.SettingsScreen
import com.bedrockforge.studio.ui.studios.BlockStudioScreen
import com.bedrockforge.studio.ui.studios.ItemStudioScreen
import com.bedrockforge.studio.ui.studios.ReferenceStudioScreen
import com.bedrockforge.studio.ui.studios.ShotScreen
import com.bedrockforge.studio.ui.studios.SkyStudioScreen
import com.bedrockforge.studio.ui.studios.SoundStudioScreen
import com.bedrockforge.studio.ui.studios.TextureEditorScreen
import com.bedrockforge.studio.ui.studios.UiStudioScreen
import com.bedrockforge.studio.ui.theme.AnimatedForgeBackground
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.ForgeSpring
import com.bedrockforge.studio.ui.theme.ForgeTheme
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import com.bedrockforge.studio.ui.theme.springPress
import com.bedrockforge.studio.ui.validation.ValidationScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private lateinit var picker: DocumentPicker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Activity-result launchers must be registered before the activity reaches STARTED,
        // so create the picker here rather than inside Compose composition.
        picker = DocumentPicker(this)
        setContent {
            val vm: ForgeViewModel = viewModel()
            val navigator = remember { AppNavigator() }
            val haptics = remember { vm.container.haptics(this) }
            val settings = vm.settings.value

            LaunchedEffect(navigator.toast.value) {
                if (navigator.toast.value != null) {
                    delay(2800)
                    navigator.clearToast()
                }
            }

            BackHandler(enabled = navigator.stack.size > 1) {
                navigator.pop()
                haptics.tick()
            }

            ForgeTheme(accentKey = settings.accentTheme, reducedMotion = settings.reducedMotion) {
                AnimatedForgeBackground {
                    Box(Modifier.fillMaxSize()) {
                        AnimatedContent(
                            targetState = navigator.current,
                            transitionSpec = {
                                if (settings.reducedMotion) {
                                    fadeIn() togetherWith fadeOut()
                                } else {
                                    (fadeIn() + slideInVertically { it / 12 }) togetherWith fadeOut()
                                }
                            },
                            label = "forgeNav"
                        ) { screen ->
                            when (screen) {
                                Screen.Dashboard -> DashboardScreen(vm, navigator)
                                Screen.Projects -> ProjectsScreen(vm, navigator)
                                is Screen.ProjectDetail -> ProjectDetailScreen(vm, navigator, screen.projectId, picker)
                                Screen.AssetLibrary -> AssetLibraryScreen(vm, navigator, picker)
                                is Screen.SkyStudio -> SkyStudioScreen(vm, navigator, screen.projectId, picker)
                                is Screen.ItemStudio -> ItemStudioScreen(vm, navigator, screen.projectId, picker)
                                is Screen.BlockStudio -> BlockStudioScreen(vm, navigator, screen.projectId, picker)
                                is Screen.TextureEditor -> TextureEditorScreen(vm, navigator, screen.projectId, screen.relativePath, picker)
                                is Screen.UiStudio -> UiStudioScreen(vm, navigator, screen.projectId, picker)
                                is Screen.SoundStudio -> SoundStudioScreen(vm, navigator, screen.projectId, picker)
                                Screen.ReferenceStudio -> ReferenceStudioScreen(vm, navigator, picker)
                                is Screen.Validation -> ValidationScreen(vm, navigator, screen.projectId)
                                Screen.Settings -> SettingsScreen(vm, navigator)
                                Screen.Shot -> ShotScreen(vm, navigator, picker)
                            }
                        }

                        val showBar = navigator.current in setOf(
                            Screen.Dashboard, Screen.Projects, Screen.AssetLibrary,
                            Screen.ReferenceStudio, Screen.Settings, Screen.Shot
                        )
                        AnimatedVisibility(
                            visible = showBar,
                            modifier = Modifier.align(Alignment.BottomCenter),
                            enter = fadeIn() + slideInVertically { it },
                            exit = fadeOut() + slideOutVertically { it }
                        ) {
                            ForgeBottomBar(
                                current = navigator.current,
                                onSelect = {
                                    haptics.tick()
                                    navigator.goRoot(it)
                                }
                            )
                        }

                        navigator.toast.value?.let { message ->
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = if (showBar) 92.dp else 28.dp, start = 20.dp, end = 20.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ForgeColors.CardHover)
                                    .border(1.dp, LocalForgeTheme.current.accent.primary.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 16.dp, vertical = 11.dp)
                            ) {
                                Text(message, color = ForgeColors.Text, fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val BOTTOM_ITEMS = listOf(
    Triple(Screen.Dashboard, Icons.Default.Home, "Home"),
    Triple(Screen.Projects, Icons.Default.FolderOpen, "Projects"),
    Triple(Screen.AssetLibrary, Icons.Default.Layers, "Library"),
    Triple(Screen.Shot, Icons.Default.AutoAwesome, "Shot"),
    Triple(Screen.Settings, Icons.Default.Settings, "Settings")
)

@Composable
private fun ForgeBottomBar(current: Screen, onSelect: (Screen) -> Unit) {
    val accent = LocalForgeTheme.current.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ForgeColors.Surface.copy(alpha = 0.96f))
            .border(0.5.dp, ForgeColors.Border)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BOTTOM_ITEMS.forEach { (screen, icon, label) ->
            val selected = current == screen
            val pillWidth by androidx.compose.animation.core.animateDpAsState(
                if (selected) 68.dp else 44.dp, label = "pill"
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(pillWidth)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) accent.primary.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
                    .springPress(onClick = { onSelect(screen) })
                    .padding(vertical = 6.dp)
            ) {
                Icon(icon, label,
                    tint = if (selected) accent.primary else ForgeColors.Subtle,
                    modifier = Modifier.size(20.dp))
                Spacer(Modifier.height(2.dp))
                Text(label, color = if (selected) accent.primary else ForgeColors.Subtle,
                    fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1)
            }
        }
    }
}
