package com.bedrockforge.studio.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch

val ForgeSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessMedium
)

val ForgeSnappySpring = spring<Float>(
    dampingRatio = 0.72f,
    stiffness = 380f
)

@Composable
fun rememberReducedMotion(): Boolean = LocalForgeTheme.current.reducedMotion

@Composable
fun Modifier.springPress(
    enabled: Boolean = true,
    scaleDown: Float = 0.965f,
    onClick: (() -> Unit)? = null
): Modifier {
    val reduced = rememberReducedMotion()
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    return this
        .graphicsLayer {
            if (enabled && !reduced) {
                scaleX = scale.value
                scaleY = scale.value
            }
        }
        .pointerInput(enabled, onClick) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = {
                    if (!reduced) scope.launch { scale.animateTo(scaleDown, ForgeSnappySpring) }
                    val consumed = tryAwaitRelease()
                    if (!reduced) scope.launch { scale.animateTo(1f, ForgeSpring) }
                    if (consumed && onClick != null) onClick()
                }
            )
        }
}

@Composable
fun Modifier.glowOverlay(color: Color, radius: Float = 0.35f): Modifier =
    this.drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to color.copy(alpha = 0.18f * radius),
                0.5f to Color.Transparent
            )
        )
    }

@Composable
fun AnimatedForgeBackground(content: @Composable () -> Unit) {
    val accent = LocalForgeTheme.current.accent
    val reduced = rememberReducedMotion()
    val infinite = rememberInfiniteTransition(label = "forgeBg")
    val shift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween<Float>(if (reduced) 1 else 11000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bgShift"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ForgeColors.Base)
            .drawWithContent {
                drawContent()
                val ox = size.width * (0.1f + 0.45f * shift)
                val oy = size.height * (0.05f + 0.18f * (1 - shift))
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.primary.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(ox, oy),
                        radius = size.maxDimension * 0.7f
                    ),
                    center = Offset(ox, oy),
                    radius = size.maxDimension * 0.7f
                )
                val ox2 = size.width * (0.85f - 0.3f * shift)
                val oy2 = size.height * (0.75f - 0.2f * shift)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.secondary.copy(alpha = 0.12f), Color.Transparent),
                        center = Offset(ox2, oy2),
                        radius = size.maxDimension * 0.6f
                    ),
                    center = Offset(ox2, oy2),
                    radius = size.maxDimension * 0.6f
                )
            }
    ) {
        content()
    }
}

@Composable
fun AccentBrush() = Brush.linearGradient(
    listOf(
        LocalForgeTheme.current.accent.primary,
        LocalForgeTheme.current.accent.secondary
    )
)

fun cardShape() = RoundedCornerShape(20)
