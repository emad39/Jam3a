package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Brightness3
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ChoiceBronze
import com.example.ui.theme.ChoiceEmerald
import com.example.ui.theme.ChoiceTeal
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.ErrorTerracotta
import com.example.ui.theme.GoldAntique
import com.example.ui.theme.GoldSoft
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

data class MajlisAvatar(
    val id: Int,
    val labelAr: String,
    val icon: ImageVector,
    val bgColor: Color,
    val fgColor: Color
)

val MajlisAvatars: List<MajlisAvatar> = listOf(
    MajlisAvatar(0, "هلال", Icons.Filled.Brightness3, EmeraldDeep, GoldSoft),
    MajlisAvatar(1, "مسجد", Icons.Filled.Mosque, ChoiceBronze, Color.White),
    MajlisAvatar(2, "كتاب", Icons.Filled.AutoStories, ChoiceTeal, Color.White),
    MajlisAvatar(3, "نجمة", Icons.Filled.AutoAwesome, GoldAntique, EmeraldDeep),
    MajlisAvatar(4, "زهرة", Icons.Filled.LocalFlorist, Color(0xFF7B4B3A), GoldSoft),
    MajlisAvatar(5, "شمس", Icons.Filled.WbSunny, Color(0xFFB3781F), Color.White),
    MajlisAvatar(6, "غصن", Icons.Filled.Spa, ChoiceEmerald, GoldSoft),
    MajlisAvatar(7, "كأس", Icons.Filled.EmojiEvents, Color(0xFF3E4C6E), GoldSoft),
    MajlisAvatar(8, "درع", Icons.Filled.Shield, Color(0xFF2E5C4E), Color.White),
    MajlisAvatar(9, "قلب", Icons.Filled.Favorite, Color(0xFF8C3B3B), GoldSoft)
)

fun avatarById(id: Int): MajlisAvatar = MajlisAvatars[id.mod(MajlisAvatars.size)]

/**
 * Draws a subtle geometric 8-pointed Islamic star pattern watermark across the screen background.
 */
@Composable
fun GeometricPatternBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val patternColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .drawBehind {
                val cell = 96.dp.toPx()
                val cols = (size.width / cell).toInt() + 2
                val rows = (size.height / cell).toInt() + 2
                for (r in 0..rows) {
                    for (c in 0..cols) {
                        val cx = c * cell + if (r % 2 == 1) cell / 2f else 0f
                        val cy = r * cell
                        drawEightPointStar(
                            center = Offset(cx, cy),
                            outerRadius = cell * 0.24f,
                            innerRadius = cell * 0.11f,
                            color = patternColor
                        )
                    }
                }
            }
    ) {
        content()
    }
}

private fun DrawScope.drawEightPointStar(
    center: Offset,
    outerRadius: Float,
    innerRadius: Float,
    color: Color
) {
    val path = Path()
    val points = 16
    for (i in 0 until points) {
        val angle = (i * 2.0 * PI / points) - PI / 2.0
        val radius = if (i % 2 == 0) outerRadius else innerRadius
        val x = center.x + (radius * cos(angle)).toFloat()
        val y = center.y + (radius * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color, style = Stroke(width = 1.4.dp.toPx()))
}

@Composable
fun AvatarBadge(
    avatarId: Int,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val avatar = avatarById(avatarId)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(avatar.bgColor)
            .then(
                if (highlighted) {
                    Modifier.border(2.5.dp, GoldAntique, CircleShape)
                } else {
                    Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = avatar.icon,
            contentDescription = avatar.labelAr,
            tint = avatar.fgColor,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}

@Composable
fun AvatarPickerRow(
    selectedAvatarId: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        itemsIndexed(MajlisAvatars) { _, avatar ->
            val selected = avatar.id == selectedAvatarId
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(avatar.id) }
                    .background(
                        if (selected) MaterialTheme.colorScheme.secondaryContainer
                        else Color.Transparent
                    )
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .testTag("avatar_option_${avatar.id}")
            ) {
                AvatarBadge(
                    avatarId = avatar.id,
                    size = 44.dp,
                    highlighted = selected
                )
                Text(
                    text = avatar.labelAr,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
fun TimerRing(
    remainingMillis: Long,
    totalMillis: Long,
    modifier: Modifier = Modifier
) {
    val progress = (remainingMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
    val secondsLeft = ceil(remainingMillis / 1000.0).toInt().coerceAtLeast(0)
    val ringColor by animateColorAsState(
        targetValue = when {
            secondsLeft <= 3 -> ErrorTerracotta
            secondsLeft <= 6 -> WarningAmber
            else -> SuccessGreen
        },
        label = "timer_color"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = modifier
            .size(72.dp)
            .semantics { contentDescription = "الوقت المتبقي $secondsLeft ثانية" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 7.dp.toPx()
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Text(
            text = secondsLeft.toString(),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = ringColor
        )
    }
}

@Composable
fun GoldAccentPill(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
