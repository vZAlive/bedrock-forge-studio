package forge.studio

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

enum class Accent(val label: String, val primary: Color, val secondary: Color, val third: Color) {
    NEBULA("Nebula", Color(0xFF35D6E8), Color(0xFF9B6CFF), Color(0xFF4C7DFF)),
    AURORA("Aurora", Color(0xFF4DF0B0), Color(0xFF35B8FF), Color(0xFF8A7CFF)),
    EMBER("Ember", Color(0xFFFFB454), Color(0xFFFF5D8F), Color(0xFFB066FF))
}

/** Appearance settings, kept on the device. */
class UiSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val systemOff = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    var accent by mutableStateOf(Accent.values().firstOrNull { it.name == prefs.getString("accent", null) } ?: Accent.NEBULA)
        private set
    var reduceSetting by mutableStateOf(prefs.getBoolean("reduce", false))
        private set
    val reduceMotion get() = reduceSetting || systemOff

    fun choose(a: Accent) { accent = a; prefs.edit().putString("accent", a.name).apply() }
    fun reduce(on: Boolean) { reduceSetting = on; prefs.edit().putBoolean("reduce", on).apply() }
}

val LocalUi = staticCompositionLocalOf<UiSettings> { error("UiSettings not provided") }

@Composable
fun ForgeTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val ui = remember { UiSettings(context.applicationContext) }
    CompositionLocalProvider(LocalUi provides ui) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = ui.accent.primary, onPrimary = Color(0xFF07151A),
                secondary = ui.accent.secondary, onSecondary = Color.White,
                tertiary = ui.accent.third,
                secondaryContainer = ui.accent.secondary.copy(alpha = 0.3f), onSecondaryContainer = Color.White,
                background = Color(0xFF101116), surface = Color(0xFF101116),
                surfaceVariant = Color(0xFF23252D), surfaceContainer = Color(0xFF181A21),
                surfaceContainerHigh = Color(0xFF21232B), surfaceContainerHighest = Color(0xFF282B34)
            ),
            shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)),
            content = content
        )
    }
}

/** Slowly drifting colour glows behind a screen. Still when motion is reduced. */
@Composable
fun GlowBackground(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val accent = LocalUi.current.accent
    val phase = if (LocalUi.current.reduceMotion) 0.5f else {
        val t = rememberInfiniteTransition(label = "glow")
        val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "phase")
        p
    }
    Box(modifier.drawBehind {
        fun glow(color: Color, x: Float, y: Float) {
            val centre = Offset(size.width * x, size.height * y)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent), centre, size.width), size.width, centre)
        }
        glow(accent.primary, phase, 0.05f)
        glow(accent.secondary, 1f - phase, 0.55f)
    }, content = content)
}

/** A surface that compresses with a spring while pressed and ticks when tapped. */
@Composable
fun Springy(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: List<Color>? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalUi.current.reduceMotion
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        if (pressed && !reduce) 0.95f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow), label = "press"
    )
    val brush = Brush.linearGradient(colors ?: listOf(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.surfaceContainer))
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.5f }
            .clip(MaterialTheme.shapes.medium)
            .background(brush)
            .clickable(source, ripple(), enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(14.dp),
        content = content
    )
}

/** Short intro drawn over the app: an isometric block assembling. Tap to skip. */
@Composable
fun Intro(onDone: () -> Unit) {
    val accent = LocalUi.current.accent
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 120f))
        delay(150)
        onDone()
    }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF101116)).clickable(onClick = onDone),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(Modifier.size(140.dp)) {
            val w = size.width
            fun face(color: Color, drop: Float, vararg points: Pair<Float, Float>) {
                val path = Path()
                points.forEachIndexed { i, (x, y) ->
                    val px = x * w; val py = y * w + (1f - t.value) * drop * w
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                drawPath(path, color.copy(alpha = t.value.coerceIn(0f, 1f)))
            }
            face(accent.primary, -0.5f, 0.5f to 0.05f, 0.92f to 0.28f, 0.5f to 0.51f, 0.08f to 0.28f)
            face(accent.secondary, 0.5f, 0.08f to 0.33f, 0.47f to 0.55f, 0.47f to 0.98f, 0.08f to 0.76f)
            face(accent.third, 0.7f, 0.92f to 0.33f, 0.53f to 0.55f, 0.53f to 0.98f, 0.92f to 0.76f)
        }
        Text("BEDROCK FORGE", Modifier.padding(top = 24.dp).graphicsLayer { alpha = t.value.coerceIn(0f, 1f) },
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Color.White)
    }
}

/** Ring and tick drawn on successful export. */
@Composable
fun SuccessBurst(onDone: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        t.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 180f))
        delay(600)
        onDone()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(150.dp).graphicsLayer { scaleX = t.value; scaleY = t.value }) {
            drawCircle(Color(0xF0181A21))
            drawCircle(color, style = Stroke(8.dp.toPx()), radius = size.width * 0.42f)
            val tick = Path().apply {
                moveTo(size.width * 0.3f, size.height * 0.52f)
                lineTo(size.width * 0.45f, size.height * 0.66f)
                lineTo(size.width * 0.72f, size.height * 0.36f)
            }
            drawPath(tick, color, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}
