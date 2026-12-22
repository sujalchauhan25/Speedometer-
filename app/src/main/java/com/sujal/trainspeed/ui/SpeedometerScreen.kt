package com.sujal.trainspeed.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sujal.trainspeed.ConstellationCount
import com.sujal.trainspeed.SpeedService
import com.sujal.trainspeed.SpeedState
import com.sujal.trainspeed.TripRepository
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun SpeedometerScreen() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val context = LocalContext.current
        val state by TripRepository.state.collectAsStateWithLifecycle()
        var analog by rememberSaveable { mutableStateOf(true) }
        var permissionProblem by remember { mutableStateOf<String?>(null) }

        val permissions = remember {
            buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.toTypedArray()
        }
        val launcher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->
            if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
                permissionProblem = null
                SpeedService.start(context)
            } else {
                permissionProblem = "Precise location permission not granted"
            }
        }

        // 1-second clock for trip time + fix-lost detection
        LaunchedEffect(Unit) {
            while (true) {
                TripRepository.tick()
                delay(1000)
            }
        }

        fun onStartStop() {
            if (state.tracking) {
                SpeedService.stop(context)
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
            ) {
                SpeedService.start(context)
            } else {
                launcher.launch(permissions)
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .background(Palette.Bg)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Header(analog) { analog = it }

            if (analog) {
                AnalogGauge(state.speedKmh, state.maxKmh, state.hasFix, Modifier.fillMaxWidth())
            } else {
                DigitalDisplay(state.speedKmh, state.hasFix)
            }

            StatusLine(state, permissionProblem)
            StatsGrid(state)
            SatellitePanel(state)
            Controls(
                tracking = state.tracking,
                onStartStop = { onStartStop() },
                onReset = { TripRepository.reset() },
            )
        }
    }
}

@Composable
private fun Header(analog: Boolean, onModeChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "TRAIN SPEEDOMETER",
            color = Palette.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
        )
        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Palette.Card)
                .padding(3.dp)
        ) {
            listOf(true to "ANALOG", false to "DIGITAL").forEach { (value, label) ->
                val selected = value == analog
                Text(
                    label,
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) Palette.Cyan else Color.Transparent)
                        .clickable { onModeChange(value) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    color = if (selected) Palette.Bg else Palette.Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun StatusLine(state: SpeedState, permissionProblem: String?) {
    val (text, color) = when {
        permissionProblem != null -> permissionProblem to Palette.Amber
        !state.tracking -> (if (state.elapsedMs > 0) "Paused" else "Ready") to Palette.Muted
        state.locationOff -> "Location is turned off" to Palette.Amber
        !state.hasFix -> "Searching for satellites…" to Palette.Amber
        else -> buildString {
            append("GPS fix  ·  ${state.satUsed} satellites")
            state.speedAccuracyKmh?.let { append(String.format(Locale.US, "  ·  ±%.1f km/h", it)) }
        } to Palette.Green
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontSize = 13.sp)
    }
}

@Composable
private fun StatsGrid(state: SpeedState) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("DISTANCE", formatDistance(state.distanceM), Modifier.weight(1f))
            StatCard("TRIP TIME", formatDuration(state.elapsedMs), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("AVG SPEED", String.format(Locale.US, "%.1f km/h", state.avgKmh), Modifier.weight(1f))
            StatCard(
                "MAX SPEED", String.format(Locale.US, "%.1f km/h", state.maxKmh), Modifier.weight(1f),
                valueColor = Palette.Red,
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Palette.Text) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.Card)
            .padding(14.dp)
    ) {
        Text(label, color = Palette.Muted, fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(value, color = valueColor, fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun SatellitePanel(state: SpeedState) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Card)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SATELLITES", color = Palette.Muted, fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                "${state.satUsed}", color = Palette.Green, fontSize = 20.sp,
                fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
            )
            Text(" used / ${state.satVisible} in view", color = Palette.Muted, fontSize = 13.sp)
        }

        if (state.constellations.isEmpty()) {
            Text(
                if (state.tracking) "Waiting for satellite data…" else "Not tracking",
                color = Palette.Muted, fontSize = 13.sp,
            )
        } else {
            val maxVisible = state.constellations.maxOf { it.visible }.coerceAtLeast(1)
            state.constellations.forEach { ConstellationRow(it, maxVisible) }
        }

        if (state.tracking) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag("Full tracking ${if (state.fullTracking) "ON" else "OFF"}", if (state.fullTracking) Palette.Green else Palette.Muted)
                Tag("L5 signals: ${state.l5Used}", if (state.l5Used > 0) Palette.Cyan else Palette.Muted)
            }
        }
    }
}

@Composable
private fun ConstellationRow(c: ConstellationCount, maxVisible: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(c.name, Modifier.width(76.dp), color = Palette.Text, fontSize = 14.sp)
        Box(
            Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Palette.Track)
        ) {
            Box(                                   // in view
                Modifier
                    .fillMaxWidth(c.visible.toFloat() / maxVisible)
                    .fillMaxHeight()
                    .background(Palette.Muted.copy(alpha = 0.45f))
            )
            Box(                                   // used in fix
                Modifier
                    .fillMaxWidth(c.used.toFloat() / maxVisible)
                    .fillMaxHeight()
                    .background(Palette.Green)
            )
        }
        Text(
            "${c.used}/${c.visible}",
            Modifier.width(56.dp),
            color = Palette.Text,
            fontSize = 14.sp,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun Controls(tracking: Boolean, onStartStop: () -> Unit, onReset: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onStartStop,
            modifier = Modifier
                .weight(2f)
                .height(56.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (tracking) Palette.Red else Palette.Green,
                contentColor = Palette.Bg,
            ),
        ) {
            Text(if (tracking) "STOP" else "START", fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        }
        OutlinedButton(
            onClick = onReset,
            modifier = Modifier
                .weight(1f)
                .height(56.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Text),
        ) {
            Text("RESET", fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
    }
}

private fun formatDistance(m: Double): String =
    if (m < 1000) String.format(Locale.US, "%.0f m", m)
    else String.format(Locale.US, "%.2f km", m / 1000.0)

private fun formatDuration(ms: Long): String {
    val t = ms / 1000
    return String.format(Locale.US, "%d:%02d:%02d", t / 3600, (t % 3600) / 60, t % 60)
}
