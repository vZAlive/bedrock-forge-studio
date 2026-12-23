package com.bedrockforge.studio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.studio.core.ImageCodec
import com.bedrockforge.studio.ui.theme.AccentBrush
import com.bedrockforge.studio.ui.theme.ForgeColors
import com.bedrockforge.studio.ui.theme.ForgeSpring
import com.bedrockforge.studio.ui.theme.LocalForgeTheme
import com.bedrockforge.studio.ui.theme.cardShape
import com.bedrockforge.studio.ui.theme.springPress
import java.io.File

@Composable
fun ForgeCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accent: Boolean = false,
    content: @Composable () -> Unit
) {
    val theme = LocalForgeTheme.current
    Box(
        modifier = modifier
            .clip(cardShape())
            .background(
                if (accent) Brush.linearGradient(
                    listOf(
                        ForgeColors.Card,
                        theme.accent.primary.copy(alpha = 0.10f)
                    )
                ) else Brush.linearGradient(
                    listOf(ForgeColors.Card, ForgeColors.Surface)
                )
            )
            .border(
                1.dp,
                if (accent) theme.accent.primary.copy(alpha = 0.42f) else ForgeColors.Border.copy(alpha = 0.7f),
                cardShape()
            )
            .then(if (onClick != null) Modifier.springPress(onClick = onClick) else Modifier)
            .padding(16.dp)
    ) {
        content()
    }
}

@Composable
fun ForgeButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val theme = LocalForgeTheme.current
    val bg = if (primary) AccentBrush() else Brush.linearGradient(
        listOf(ForgeColors.CardHover, ForgeColors.Card)
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) bg else Brush.linearGradient(listOf(ForgeColors.Border, ForgeColors.Border)))
            .border(1.dp, if (primary) Color.Transparent else ForgeColors.Border, RoundedCornerShape(14.dp))
            .springPress(enabled = enabled, onClick = if (enabled) onClick else null)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(18.dp),
                tint = if (primary) ForgeColors.Base else theme.accent.primary)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            color = if (primary) ForgeColors.Base else ForgeColors.Text,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ForgeChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalForgeTheme.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) theme.accent.primary.copy(alpha = 0.18f) else ForgeColors.Card)
            .border(1.dp, if (selected) theme.accent.primary.copy(alpha = 0.6f) else ForgeColors.Border, RoundedCornerShape(12.dp))
            .springPress(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) theme.accent.primary else ForgeColors.Muted)
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(title, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = ForgeColors.Muted, fontSize = 12.sp)
            }
        }
        action?.invoke()
    }
}

@Composable
fun ForgeTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    actions: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ForgeColors.Surface.copy(alpha = 0.88f))
            .border(0.5.dp, ForgeColors.Border)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = ForgeColors.Text)
        }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = ForgeColors.Muted, fontSize = 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions?.invoke()
    }
}

@Composable
fun EmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String,
    action: (@Composable () -> Unit)? = null
) {
    val theme = LocalForgeTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(theme.accent.primary.copy(alpha = 0.12f))
                .border(1.dp, theme.accent.primary.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = theme.accent.primary, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(6.dp))
        Text(message, color = ForgeColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            action()
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ForgeProgress(text: String, progress: Float? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(
            progress = { progress ?: 0f },
            color = LocalForgeTheme.current.accent.primary,
            modifier = Modifier.size(34.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(text, color = ForgeColors.Muted, fontSize = 12.sp)
    }
}

@Composable
fun AssetThumb(
    file: File?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit
) {
    val bitmapState = produceState<android.graphics.Bitmap?>(null, file?.absolutePath, file?.lastModified()) {
        value = runCatching {
            file?.takeIf { it.isFile }?.inputStream()?.use { input ->
                val bytes = input.readBytes()
                val img = ImageCodec.decode(bytes, 512)
                ImageCodec.toBitmap(img)
            }
        }.getOrNull()
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ForgeColors.Base)
            .border(1.dp, ForgeColors.Border.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmapState.value
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, contentScale = contentScale, modifier = Modifier.fillMaxWidth())
        } else {
            Text("—", color = ForgeColors.Subtle, fontSize = 18.sp)
        }
    }
}

@Composable
fun ExpandablePanel(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val theme = LocalForgeTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ForgeColors.Card)
            .border(1.dp, ForgeColors.Border, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .springPress(onClick = onToggle)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = ForgeColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.weight(1f))
            val rot by animateFloatAsState(if (expanded) 180f else 0f, ForgeSpring, label = "panelRot")
            Text("▾", color = theme.accent.primary, fontSize = 18.sp,
                modifier = Modifier.graphicsLayer(rotationZ = rot))
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { content() }
        }
    }
}

@Composable
fun ForgeDivider() {
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(ForgeColors.Border.copy(alpha = 0.6f))
    )
}

@Composable
fun AnimatedCheck(visible: Boolean) {
    val scale by animateFloatAsState(if (visible) 1f else 0.7f, ForgeSpring, label = "check")
    AnimatedVisibility(visible, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(ForgeColors.Success.copy(alpha = 0.18f))
                .graphicsLayer(scaleX = scale, scaleY = scale),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Check, "Done",
                tint = ForgeColors.Success,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
