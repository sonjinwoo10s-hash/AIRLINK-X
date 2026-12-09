package com.example.airlinkx.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.airlinkx.core.domain.HandTrackingFrame
import com.example.airlinkx.pointer.AirPointerState
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy850
import com.example.ui.theme.Navy900
import com.example.ui.theme.NavyBorder
import com.example.ui.theme.Rose400
import com.example.ui.theme.Sky400

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accentBorder: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (accentBorder) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    activeColor: Color = Emerald400,
    inactiveColor: Color = Rose400,
    modifier: Modifier = Modifier
) {
    val tint = if (active) activeColor else inactiveColor
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(tint, CircleShape)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector? = null,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            Brush.linearGradient(listOf(Cyan400.copy(0.22f), Sky400.copy(0.12f))),
                            RoundedCornerShape(10.dp)
                        )
                        .border(1.dp, Cyan400.copy(0.35f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Cyan400, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

private val HAND_CONNECTIONS = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4,
    0 to 5, 5 to 6, 6 to 7, 7 to 8,
    5 to 9, 9 to 10, 10 to 11, 11 to 12,
    9 to 13, 13 to 14, 14 to 15, 15 to 16,
    13 to 17, 0 to 17, 17 to 18, 18 to 19, 19 to 20
)
private val TIP_RING_STROKE = Stroke(width = 2f)
private val POINTER_RING_STROKE = Stroke(width = 3.5f)

@Composable
fun HandLandmarkOverlay(
    frame: HandTrackingFrame?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val pts = frame?.landmarks ?: return@Canvas
        if (pts.size < 21) return@Canvas
        val w = size.width
        val h = size.height

        HAND_CONNECTIONS.forEach { (a, b) ->
            val p1 = pts[a]
            val p2 = pts[b]
            drawLine(
                color = Cyan400.copy(alpha = 0.85f),
                start = Offset(p1.x * w, p1.y * h),
                end = Offset(p2.x * w, p2.y * h),
                strokeWidth = 4f
            )
        }
        pts.forEach { pt ->
            val isTip = when (pt.index) {
                4, 8, 12, 16, 20 -> true
                else -> false
            }
            val cx = pt.x * w
            val cy = pt.y * h
            drawCircle(
                color = if (isTip) Color.White else Sky400,
                radius = if (isTip) 8f else 5.5f,
                center = Offset(cx, cy)
            )
            if (isTip) {
                drawCircle(
                    color = Cyan400,
                    radius = 12f,
                    center = Offset(cx, cy),
                    style = TIP_RING_STROKE
                )
            }
        }
    }
}

@Composable
fun AirPointerOverlay(
    pointer: AirPointerState,
    modifier: Modifier = Modifier
) {
    if (!pointer.visible) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = pointer.x * size.width
        val cy = pointer.y * size.height
        val outerColor = if (pointer.isPinching) Emerald400 else Cyan400
        drawCircle(
            color = outerColor.copy(alpha = 0.22f),
            radius = if (pointer.isDragging) 36f else 28f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = outerColor,
            radius = if (pointer.isPinching) 12f else 15f,
            center = Offset(cx, cy),
            style = POINTER_RING_STROKE
        )
        drawCircle(
            color = Color.White,
            radius = 5f,
            center = Offset(cx, cy)
        )
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> "%.2f GB".format(gb)
        mb >= 1.0 -> "%.2f MB".format(mb)
        kb >= 1.0 -> "%.1f KB".format(kb)
        else -> "$bytes B"
    }
}
