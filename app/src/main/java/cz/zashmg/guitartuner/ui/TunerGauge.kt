package cz.zashmg.guitartuner.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cz.zashmg.guitartuner.Reading
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The dial spans half a semitone to each side; a needle further away rests at the end. */
private const val RANGE_CENTS = 50f
private const val HALF_SWEEP_DEGREES = 60f

fun deviationColor(cents: Double): Color = when {
    abs(cents) <= Reading.IN_TUNE_CENTS -> InTuneColor
    abs(cents) <= 20 -> CloseColor
    else -> OffColor
}

/** Dial with a needle showing how far the sound is from the string's note; [cents] null = no sound. */
@Composable
fun TunerGauge(cents: Double?, modifier: Modifier = Modifier) {
    val position by animateFloatAsState(
        targetValue = cents?.toFloat()?.coerceIn(-RANGE_CENTS, RANGE_CENTS) ?: 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "needle",
    )
    val needleColor = cents?.let(::deviationColor) ?: MaterialTheme.colorScheme.outline
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = tickColor, textDirection = TextDirection.Ltr)
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier.fillMaxWidth().aspectRatio(1.75f)) {
        val center = Offset(size.width / 2, size.height * 0.94f)
        val radius = minOf(size.height * 0.88f, size.width * 0.5f)
        val stroke = 12.dp.toPx()

        fun drawBand(from: Float, to: Float, color: Color, cap: StrokeCap) = drawArc(
            color = color,
            startAngle = angleOf(from) - 90f,
            sweepAngle = angleOf(to) - angleOf(from),
            useCenter = false,
            topLeft = center - Offset(radius, radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(stroke, cap = cap),
        )

        drawBand(-RANGE_CENTS, RANGE_CENTS, trackColor, StrokeCap.Round)
        val inTune = Reading.IN_TUNE_CENTS.toFloat()
        drawBand(-inTune, inTune, InTuneColor, StrokeCap.Butt)
        if (cents != null && abs(position) > inTune) {
            val from = if (position < 0) position else inTune
            val to = if (position < 0) -inTune else position
            drawBand(from, to, needleColor.copy(alpha = 0.45f), StrokeCap.Butt)
        }

        for (tick in -50..50 step 10) {
            val major = tick % 50 == 0
            val outer = radius - stroke
            val length = if (major) 16.dp.toPx() else 8.dp.toPx()
            drawLine(
                color = tickColor,
                start = pointAt(center, outer, tick.toFloat()),
                end = pointAt(center, outer - length, tick.toFloat()),
                strokeWidth = if (major) 3.dp.toPx() else 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
            if (major) {
                val text = textMeasurer.measure(if (tick > 0) "+$tick" else "$tick", labelStyle)
                val at = pointAt(center, outer - length - 14.dp.toPx(), tick.toFloat())
                drawText(text, topLeft = at - Offset(text.size.width / 2f, text.size.height / 2f))
            }
        }

        drawLine(
            color = needleColor,
            start = center,
            end = pointAt(center, radius - stroke, position),
            strokeWidth = 5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(needleColor, radius = 9.dp.toPx(), center = center)
    }
}

/** Degrees clockwise from straight up. */
private fun angleOf(cents: Float) = cents / RANGE_CENTS * HALF_SWEEP_DEGREES

private fun pointAt(center: Offset, radius: Float, cents: Float): Offset {
    val radians = angleOf(cents) * PI.toFloat() / 180f
    return center + Offset(sin(radians) * radius, -cos(radians) * radius)
}
