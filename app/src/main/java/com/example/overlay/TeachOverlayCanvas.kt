package com.example.overlay

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.PlannedToolStep
import com.example.ui.theme.AmberTeach
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.SlateCanvas
import com.example.ui.theme.TextPrimary
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun TeachOverlayCanvas(
    step: PlannedToolStep,
    modifier: Modifier = Modifier,
) {
    val pulseTransition = rememberInfiniteTransition(label = "teach_pulse")
    val pulseScale by
        pulseTransition.animateFloat(
            initialValue = 0.9f,
            targetValue = 1.28f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 900),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "ring_scale",
        )

    BoxWithConstraints(modifier = modifier.fillMaxSize().testTag("teach_overlay_canvas")) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx().roundToInt() }.coerceAtLeast(1)
        val heightPx = with(density) { maxHeight.toPx().roundToInt() }.coerceAtLeast(1)
        val spec = TeachOverlayGeometry.computeHighlight(step, widthPx, heightPx)

        if (spec != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(spec.centerX, spec.centerY)

                drawCircle(
                    color = AmberTeach.copy(alpha = 0.22f),
                    radius = (42.dp.toPx()) * pulseScale,
                    center = center,
                )
                drawCircle(
                    color = AmberTeach,
                    radius = 28.dp.toPx(),
                    center = center,
                    style = Stroke(width = 3.5.dp.toPx()),
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.dp.toPx(),
                    center = center,
                )

                val ex = spec.endX
                val ey = spec.endY
                if (ex != null && ey != null) {
                    val end = Offset(ex, ey)
                    drawLine(
                        color = CyanElectric,
                        start = center,
                        end = end,
                        strokeWidth = 4.dp.toPx(),
                    )
                    val angle = atan2(end.y - center.y, end.x - center.x)
                    val headLen = 18.dp.toPx()
                    val headPath =
                        Path().apply {
                            moveTo(end.x, end.y)
                            lineTo(
                                end.x - headLen * cos(angle - 0.5f),
                                end.y - headLen * sin(angle - 0.5f),
                            )
                            moveTo(end.x, end.y)
                            lineTo(
                                end.x - headLen * cos(angle + 0.5f),
                                end.y - headLen * sin(angle + 0.5f),
                            )
                        }
                    drawPath(headPath, color = CyanElectric, style = Stroke(width = 4.dp.toPx()))
                }
            }

            val boxWidthPx = with(density) { 290.dp.toPx() }
            val desiredX =
                (spec.centerX - boxWidthPx / 2f).coerceIn(16f, (widthPx - boxWidthPx - 16f).coerceAtLeast(16f))
            val desiredY =
                if (spec.placeLabelAbove) {
                    (spec.centerY - with(density) { 150.dp.toPx() }).coerceAtLeast(32f)
                } else {
                    (spec.centerY + with(density) { 52.dp.toPx() }).coerceAtMost(
                        (heightPx - with(density) { 140.dp.toPx() }).coerceAtLeast(32f)
                    )
                }

            Box(
                modifier =
                    Modifier.offset { IntOffset(desiredX.roundToInt(), desiredY.roundToInt()) }
            ) {
                Surface(
                    color = SlateCanvas.copy(alpha = 0.94f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.5.dp, AmberTeach),
                    shadowElevation = 8.dp,
                    modifier = Modifier.widthIn(max = 290.dp).testTag("teach_callout_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = AmberTeach,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = spec.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = AmberTeach,
                            )
                        }
                        Text(
                            text = spec.hint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                    }
                }
            }
        }
    }
}
