package com.sujal.trainspeed.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

object Palette {
    val Bg = Color(0xFF0B0F14)
    val Card = Color(0xFF151B23)
    val Track = Color(0xFF232B36)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF7D8590)
    val Cyan = Color(0xFF22D3EE)
    val Green = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFF87171)
    val Needle = Color(0xFFFF6B4A)
    val Ghost = Color(0xFF1C242E)
}

/** Cyan → amber → red as the speed goes up the scale. */
fun speedColor(fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return if (f < 0.5f) lerp(Palette.Cyan, Palette.Amber, f * 2f)
    else lerp(Palette.Amber, Palette.Red, (f - 0.5f) * 2f)
}

/** Needle speedometer, 0–[scaleMax] km/h over a 270° arc, with digital readout inside. */
@Composable
fun AnalogGauge(
    speedKmh: Float,
    maxKmh: Float,
    hasFix: Boolean,
    modifier: Modifier = Modifier,
    scaleMax: Int = 200,
) {
    val target = if (hasFix) speedKmh.coerceIn(0f, scaleMax.toFloat()) else 0f
    val needle by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "needle",
    )
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val w = maxWidth

        Canvas(Modifier.fillMaxSize()) {
            val startAngle = 135f
            val sweep = 270f
            val ring = size.minDimension * 0.04f
            val radius = size.minDimension / 2f - ring
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            fun dirAt(kmh: Float): Offset {
                val a = Math.toRadians((startAngle + sweep * kmh / scaleMax).toDouble())
                return Offset(cos(a).toFloat(), sin(a).toFloat())
            }

            // Background ring + coloured progress ring
            drawArc(Palette.Track, startAngle, sweep, false, arcTopLeft, arcSize,
                style = Stroke(ring, cap = StrokeCap.Round))
            val frac = needle / scaleMax
            if (frac > 0.003f) {
                drawArc(speedColor(frac), startAngle, sweep * frac, false, arcTopLeft, arcSize,
                    style = Stroke(ring, cap = StrokeCap.Round))
            }

            // Ticks every 5, labels every 20
            val labelStyle = TextStyle(
                color = Palette.Text,
                fontSize = (size.minDimension * 0.048f).toSp(),
                fontWeight = FontWeight.Medium,
            )
            val outer = radius - ring * 1.3f
            for (v in 0..scaleMax step 5) {
                val d = dirAt(v.toFloat())
                val major = v % 20 == 0
                val mid = v % 10 == 0
                val len = when {
                    major -> ring * 2.0f
                    mid -> ring * 1.3f
                    else -> ring * 0.7f
                }
                drawLine(
                    color = if (major) Palette.Text else Palette.Muted,
                    start = center + d * outer,
                    end = center + d * (outer - len),
                    strokeWidth = if (major) ring * 0.22f else ring * 0.12f,
                    cap = StrokeCap.Round,
                )
                if (major) {
                    val layout = measurer.measure(v.toString(), labelStyle)
                    val p = center + d * (outer - ring * 3.8f)
                    drawText(layout, topLeft = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height / 2f))
                }
            }

            // Max-speed marker on the ring
            if (maxKmh > 0f) {
                val d = dirAt(maxKmh.coerceAtMost(scaleMax.toFloat()))
                drawCircle(Palette.Red, radius = ring * 0.55f, center = center + d * radius)
            }

            // Needle + hub
            val nd = dirAt(needle)
            drawLine(Palette.Needle, center - nd * (radius * 0.12f), center + nd * (radius * 0.78f),
                strokeWidth = ring * 0.4f, cap = StrokeCap.Round)
            drawCircle(Palette.Card, radius = ring * 1.3f, center = center)
            drawCircle(Palette.Needle, radius = ring * 0.65f, center = center)
        }

        // Digital readout in the open bottom part of the dial
        Column(
            Modifier.align(Alignment.Center).offset(y = w * 0.29f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (hasFix) String.format(Locale.US, "%.0f", speedKmh) else "--",
                color = Palette.Text,
                fontSize = (w.value * 0.16f).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Text("km/h", color = Palette.Muted, fontSize = (w.value * 0.042f).sp)
        }
    }
}

/** LCD-style digital speedometer with a speed bar. */
@Composable
fun DigitalDisplay(
    speedKmh: Float,
    hasFix: Boolean,
    modifier: Modifier = Modifier,
    scaleMax: Int = 200,
) {
    val digitStyle = TextStyle(
        fontSize = 84.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
    )
    val fraction = if (hasFix) (speedKmh / scaleMax).coerceIn(0f, 1f) else 0f

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Card)
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.CenterEnd) {
            Text("888.8", style = digitStyle.copy(color = Palette.Ghost))      // unlit segments
            Text(
                text = if (hasFix) String.format(Locale.US, "%5.1f", speedKmh) else " --.-",
                style = digitStyle.copy(color = if (hasFix) speedColor(fraction) else Palette.Muted),
            )
        }
        Text("KM/H", color = Palette.Muted, fontSize = 14.sp, letterSpacing = 4.sp)
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Palette.Track)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(5.dp))
                    .background(speedColor(fraction))
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (v in 0..scaleMax step 50) Text("$v", color = Palette.Muted, fontSize = 11.sp)
        }
    }
}
