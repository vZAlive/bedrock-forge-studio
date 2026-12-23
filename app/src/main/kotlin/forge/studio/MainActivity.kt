package forge.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment

class MainActivity : ComponentActivity() {
    private val model: ForgeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ForgeTheme {
                var intro by rememberSaveable { mutableStateOf(true) }
                val reduce = LocalUi.current.reduceMotion
                Box(Modifier.fillMaxSize()) {
                    App(model)
                    AnimatedVisibility(intro && !reduce, enter = EnterTransition.None, exit = fadeOut()) { Intro { intro = false } }
                }
            }
        }
    }
}

@Composable
fun App(model: ForgeViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openProject by rememberSaveable { mutableLongStateOf(0L) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(model.message) {
        model.message?.let { snackbar.showSnackbar(it, withDismissAction = true); model.message = null }
    }
    BackHandler(openProject != 0L) { openProject = 0L }
    val reduce = LocalUi.current.reduceMotion
    model.editing?.let { asset ->
        Box(Modifier.fillMaxSize()) {
            Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding()) { EditorScreen(model, asset) { model.editing = null } } }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (openProject == 0L) NavigationBar {
                listOf("Home" to "▦", "Shot" to "✦", "Library" to "◈", "Sky" to "◐", "Reference" to "◎").forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(icon) }, label = { Text(label) })
                }
            }
        }
    ) { padding ->
        GlowBackground(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                AnimatedContent(
                    targetState = openProject to tab,
                    transitionSpec = {
                        if (reduce) EnterTransition.None togetherWith ExitTransition.None
                        else (fadeIn() + scaleIn(spring(stiffness = Spring.StiffnessMediumLow), 0.94f)) togetherWith fadeOut()
                    },
                    label = "screen"
                ) { (project, page) ->
                    when {
                        project != 0L -> ProjectScreen(model, project) { openProject = 0L }
                        page == 0 -> Dashboard(model) { openProject = it }
                        page == 1 -> ShotScreen(model) { openProject = it }
                        page == 2 -> LibraryScreen(model)
                        page == 3 -> SkyScreen(model)
                        else -> ReferenceScreen(model)
                    }
                }
            }
            if (model.celebrate) SuccessBurst { model.celebrate = false }
        }
    }
}
