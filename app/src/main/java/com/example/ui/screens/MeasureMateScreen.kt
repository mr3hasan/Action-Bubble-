package com.example.ui.screens

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.StudioTopBar
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.WarmAmber
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun MeasureMateScreen(onBack: () -> Unit) {
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Ruler", "Level", "Compass", "Protractor", "Units & BPM")

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Measure Mate",
            subtitle = "Ruler, Bubble Level, Compass & Protractor",
            onBack = onBack
        )

        ScrollableTabRow(selectedTabIndex = activeTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { index, label ->
                Tab(
                    selected = activeTab == index,
                    onClick = { activeTab = index },
                    text = { Text(label) }
                )
            }
        }

        when (activeTab) {
            0 -> CalibratedRulerPane(modifier = Modifier.fillMaxSize())
            1 -> BubbleLevelPane(modifier = Modifier.fillMaxSize())
            2 -> CompassPane(modifier = Modifier.fillMaxSize())
            3 -> ProtractorPane(modifier = Modifier.fillMaxSize())
            else -> UnitsAndBpmPane(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BubbleLevelPane(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var pitchDeg by remember { mutableFloatStateOf(0f) }
    var rollDeg by remember { mutableFloatStateOf(0f) }
    var hasAccelerometer by remember { mutableStateOf(true) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accel == null) {
            hasAccelerometer = false
            onDispose { }
        } else {
            val smoothed = FloatArray(3)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val alpha = 0.18f
                    smoothed[0] += alpha * (event.values[0] - smoothed[0])
                    smoothed[1] += alpha * (event.values[1] - smoothed[1])
                    smoothed[2] += alpha * (event.values[2] - smoothed[2])
                    val gx = smoothed[0]
                    val gy = smoothed[1]
                    val gz = smoothed[2]
                    val norm = sqrt((gx * gx + gy * gy + gz * gz).toDouble()).toFloat().coerceAtLeast(0.01f)
                    rollDeg = Math.toDegrees(atan2((-gx).toDouble(), gz.toDouble())).toFloat().coerceIn(-90f, 90f)
                    pitchDeg = Math.toDegrees(atan2(gy.toDouble(), sqrt((gx * gx + gz * gz).toDouble()))).toFloat().coerceIn(-90f, 90f)
                    if (norm < 0.1f) {
                        rollDeg = 0f
                        pitchDeg = 0f
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
            onDispose { sensorManager.unregisterListener(listener) }
        }
    }

    val isLevel = abs(pitchDeg) < 1.2f && abs(rollDeg) < 1.2f

    Column(
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (isLevel) EmeraldMint.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .border(
                        1.dp,
                        if (isLevel) EmeraldMint else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                        RoundedCornerShape(20.dp)
                    )
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isLevel) "PERFECTLY LEVEL" else "BUBBLE LEVEL",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLevel) EmeraldMint else CyanTeal
                    )
                    Text(
                        text = "X: ${String.format("%.1f", rollDeg)}°   Y: ${String.format("%.1f", pitchDeg)}°",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.testTag("bubble_level_readout")
                    )
                }
                if (!hasAccelerometer) {
                    Text("No Sensor", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // 2D Circular Spirit Level Canvas
        val activeColor = if (isLevel) EmeraldMint else CyanTeal
        val ringColor = MaterialTheme.colorScheme.onSurface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                val r = minOf(size.width, size.height) * 0.44f
                val cx = size.width / 2f
                val cy = size.height / 2f

                // Outer spirit ring + inner target bullseye
                drawCircle(color = ringColor.copy(alpha = 0.16f), radius = r, center = Offset(cx, cy), style = Stroke(4f))
                drawCircle(color = ringColor.copy(alpha = 0.12f), radius = r * 0.6f, center = Offset(cx, cy), style = Stroke(2f))
                drawCircle(color = activeColor.copy(alpha = 0.65f), radius = r * 0.18f, center = Offset(cx, cy), style = Stroke(3f))

                // Crosshair
                drawLine(ringColor.copy(alpha = 0.2f), Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = 2f)
                drawLine(ringColor.copy(alpha = 0.2f), Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = 2f)

                // Bubble position mapped from tilt
                val maxTravel = r * 0.78f
                val bx = cx + (rollDeg / 45f).coerceIn(-1f, 1f) * maxTravel
                val by = cy - (pitchDeg / 45f).coerceIn(-1f, 1f) * maxTravel

                drawCircle(
                    color = activeColor.copy(alpha = 0.28f),
                    radius = r * 0.17f,
                    center = Offset(bx, by)
                )
                drawCircle(
                    color = activeColor,
                    radius = r * 0.11f,
                    center = Offset(bx, by)
                )
            }
        }
    }
}

@Composable
private fun CompassPane(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var azimuthDeg by remember { mutableFloatStateOf(0f) }
    var sensorAvailable by remember { mutableStateOf(true) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnet = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        if (rotSensor == null && (accel == null || magnet == null)) {
            sensorAvailable = false
            onDispose { }
        } else {
            val gravity = FloatArray(3)
            val geomagnetic = FloatArray(3)
            val rotMatrix = FloatArray(9)
            val orientation = FloatArray(3)
            var hasG = false
            var hasM = false

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        SensorManager.getOrientation(rotMatrix, orientation)
                        val deg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
                        azimuthDeg = deg
                    } else {
                        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                            System.arraycopy(event.values, 0, gravity, 0, 3)
                            hasG = true
                        }
                        if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
                            System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                            hasM = true
                        }
                        if (hasG && hasM && SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomagnetic)) {
                            SensorManager.getOrientation(rotMatrix, orientation)
                            val deg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
                            azimuthDeg = deg
                        }
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            if (rotSensor != null) {
                sensorManager.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
            } else {
                sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
                sensorManager.registerListener(listener, magnet, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose { sensorManager.unregisterListener(listener) }
        }
    }

    val cardinal = remember(azimuthDeg) {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((azimuthDeg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
        dirs[idx]
    }

    Column(
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("MAGNETIC COMPASS", style = MaterialTheme.typography.labelSmall, color = CyanTeal)
                    Text(
                        text = "${azimuthDeg.toInt()}° $cardinal",
                        style = MaterialTheme.typography.displayLarge,
                        modifier = Modifier.testTag("compass_heading_readout")
                    )
                }
                if (!sensorAvailable) {
                    Text(
                        "Magnetometer unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        val dialColor = MaterialTheme.colorScheme.onSurface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = minOf(size.width, size.height) * 0.43f

                // Static top lubber marker
                drawLine(
                    color = WarmAmber,
                    start = Offset(cx, cy - r - 18f),
                    end = Offset(cx, cy - r + 8f),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )

                rotate(degrees = -azimuthDeg, pivot = Offset(cx, cy)) {
                    drawCircle(color = dialColor.copy(alpha = 0.2f), radius = r, center = Offset(cx, cy), style = Stroke(4f))

                    for (deg in 0 until 360 step 10) {
                        val rad = (deg * PI / 180.0).toFloat()
                        val inner = if (deg % 90 == 0) r * 0.78f else if (deg % 30 == 0) r * 0.85f else r * 0.92f
                        val c = if (deg == 0) Color(0xFFFF5C77) else dialColor.copy(alpha = if (deg % 30 == 0) 0.85f else 0.4f)
                        drawLine(
                            color = c,
                            start = Offset(cx + sin(rad) * inner, cy - cos(rad) * inner),
                            end = Offset(cx + sin(rad) * r, cy - cos(rad) * r),
                            strokeWidth = if (deg % 90 == 0) 5f else 2f
                        )
                    }

                    // North red needle
                    val northPath = Path().apply {
                        moveTo(cx, cy - r * 0.65f)
                        lineTo(cx - 16f, cy)
                        lineTo(cx + 16f, cy)
                        close()
                    }
                    drawPath(northPath, color = Color(0xFFFF5C77))

                    // South cyan needle
                    val southPath = Path().apply {
                        moveTo(cx, cy + r * 0.65f)
                        lineTo(cx - 16f, cy)
                        lineTo(cx + 16f, cy)
                        close()
                    }
                    drawPath(southPath, color = CyanTeal.copy(alpha = 0.75f))

                    drawCircle(color = Color.White, radius = 10f, center = Offset(cx, cy))
                }
            }
        }
    }
}

@Composable
fun CalibratedRulerPane(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val ydpi = remember(context) { context.resources.displayMetrics.ydpi.coerceAtLeast(160f) }
    val pxPerMm = remember(ydpi) { ydpi / 25.4f }
    val pxPerInch = ydpi

    var caliper1Y by remember { mutableFloatStateOf(120f) }
    var caliper2Y by remember { mutableFloatStateOf(120f + pxPerMm * 40f) }
    var useMetric by remember { mutableStateOf(true) }

    val deltaPx = abs(caliper2Y - caliper1Y)
    val deltaMm = deltaPx / pxPerMm
    val deltaIn = deltaPx / pxPerInch
    val deltaDp = with(density) { deltaPx.toDp().value }

    Column(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Caliper Distance", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (useMetric) {
                            "${String.format("%.1f", deltaMm)} mm (${String.format("%.2f", deltaMm / 10f)} cm)"
                        } else {
                            "${String.format("%.2f", deltaIn)} in"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.testTag("measure_ruler_readout")
                    )
                    Text(
                        text = "${deltaDp.toInt()} dp • ${deltaPx.toInt()} px",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilterChip(
                    selected = useMetric,
                    onClick = { useMetric = !useMetric },
                    label = { Text(if (useMetric) "mm / cm" else "inches") }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(bottom = 84.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
        ) {
            val tickColor = MaterialTheme.colorScheme.onSurface
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val y = change.position.y
                            if (abs(y - caliper1Y) < abs(y - caliper2Y)) {
                                caliper1Y = (caliper1Y + dragAmount.y).coerceIn(20f, size.height - 20f)
                            } else {
                                caliper2Y = (caliper2Y + dragAmount.y).coerceIn(20f, size.height - 20f)
                            }
                        }
                    }
            ) {
                var mm = 0
                while (mm * pxPerMm < size.height) {
                    val y = mm * pxPerMm
                    val tickW = when {
                        mm % 10 == 0 -> 44.dp.toPx()
                        mm % 5 == 0 -> 28.dp.toPx()
                        else -> 16.dp.toPx()
                    }
                    drawLine(
                        color = tickColor.copy(alpha = if (mm % 10 == 0) 0.9f else 0.45f),
                        start = Offset(0f, y),
                        end = Offset(tickW, y),
                        strokeWidth = if (mm % 10 == 0) 3f else 1.5f
                    )
                    mm++
                }

                val eighthInch = pxPerInch / 8f
                var step = 0
                while (step * eighthInch < size.height) {
                    val y = step * eighthInch
                    val tickW = when {
                        step % 8 == 0 -> 44.dp.toPx()
                        step % 4 == 0 -> 30.dp.toPx()
                        else -> 16.dp.toPx()
                    }
                    drawLine(
                        color = WarmAmber.copy(alpha = if (step % 8 == 0) 0.9f else 0.5f),
                        start = Offset(size.width - tickW, y),
                        end = Offset(size.width, y),
                        strokeWidth = if (step % 8 == 0) 3f else 1.5f
                    )
                    step++
                }

                val topY = minOf(caliper1Y, caliper2Y)
                val botY = maxOf(caliper1Y, caliper2Y)
                drawRect(
                    color = CyanTeal.copy(alpha = 0.14f),
                    topLeft = Offset(0f, topY),
                    size = androidx.compose.ui.geometry.Size(size.width, (botY - topY).coerceAtLeast(1f))
                )

                listOf(caliper1Y to CyanTeal, caliper2Y to ElectricIndigo).forEach { (cy, c) ->
                    drawLine(
                        color = c,
                        start = Offset(0f, cy),
                        end = Offset(size.width, cy),
                        strokeWidth = 4f
                    )
                    drawCircle(
                        color = c,
                        radius = 14.dp.toPx(),
                        center = Offset(size.width / 2f, cy)
                    )
                }
            }

            Text(
                text = "Drag either line to measure physical objects on screen",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(10.dp)
            )
        }
    }
}

@Composable
private fun ProtractorPane(modifier: Modifier = Modifier) {
    var angleDeg by remember { mutableFloatStateOf(45f) }

    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Measured Angle", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text("${String.format("%.1f", angleDeg)}°", style = MaterialTheme.typography.displayLarge)
                }
                Text(
                    text = "Complement: ${String.format("%.1f", 180f - angleDeg)}°",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(bottom = 84.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
        ) {
            val tickColor = MaterialTheme.colorScheme.onSurface
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val cx = size.width / 2f
                            val cy = size.height * 0.78f
                            val dx = change.position.x - cx
                            val dy = cy - change.position.y
                            val rad = atan2(dy, dx)
                            val deg = Math.toDegrees(rad.toDouble()).toFloat()
                            angleDeg = deg.coerceIn(0f, 180f)
                        }
                    }
            ) {
                val cx = size.width / 2f
                val cy = size.height * 0.78f
                val radius = minOf(size.width * 0.42f, size.height * 0.62f)

                drawArc(
                    color = tickColor.copy(alpha = 0.25f),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
                    style = Stroke(width = 4f)
                )

                for (d in 0..180 step 5) {
                    val rad = (d * PI / 180.0).toFloat()
                    val inner = if (d % 30 == 0) radius * 0.80f else if (d % 10 == 0) radius * 0.88f else radius * 0.94f
                    drawLine(
                        color = tickColor.copy(alpha = if (d % 30 == 0) 0.85f else 0.45f),
                        start = Offset(cx + cos(rad) * inner, cy - sin(rad) * inner),
                        end = Offset(cx + cos(rad) * radius, cy - sin(rad) * radius),
                        strokeWidth = if (d % 30 == 0) 3f else 1.5f
                    )
                }

                drawLine(
                    color = tickColor.copy(alpha = 0.6f),
                    start = Offset(cx - radius, cy),
                    end = Offset(cx + radius, cy),
                    strokeWidth = 3f
                )

                drawArc(
                    color = CyanTeal.copy(alpha = 0.22f),
                    startAngle = 0f,
                    sweepAngle = -angleDeg,
                    useCenter = true,
                    topLeft = Offset(cx - radius * 0.55f, cy - radius * 0.55f),
                    size = androidx.compose.ui.geometry.Size(radius * 1.1f, radius * 1.1f)
                )

                val activeRad = (angleDeg * PI / 180.0).toFloat()
                val endX = cx + cos(activeRad) * radius
                val endY = cy - sin(activeRad) * radius
                drawLine(
                    color = CyanTeal,
                    start = Offset(cx, cy),
                    end = Offset(endX, endY),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = CyanTeal, radius = 14.dp.toPx(), center = Offset(endX, endY))
                drawCircle(color = WarmAmber, radius = 8.dp.toPx(), center = Offset(cx, cy))
            }
        }
    }
}

@Composable
private fun UnitsAndBpmPane(modifier: Modifier = Modifier) {
    var inputStr by remember { mutableStateOf("100") }
    var category by remember { mutableStateOf("Length (cm → in)") }
    var tapCount by remember { mutableIntStateOf(0) }
    var lastTapTimes by remember { mutableStateOf<List<Long>>(emptyList()) }

    val inputVal = inputStr.toDoubleOrNull() ?: 0.0
    val converted = remember(inputVal, category) {
        when (category) {
            "Length (cm → in)" -> "${String.format("%.3f", inputVal / 2.54)} inches"
            "Length (m → ft)" -> "${String.format("%.3f", inputVal * 3.28084)} feet"
            "Weight (kg → lb)" -> "${String.format("%.3f", inputVal * 2.20462)} lbs"
            "Temp (°C → °F)" -> "${String.format("%.2f", inputVal * 9.0 / 5.0 + 32.0)} °F"
            else -> "${String.format("%.2f", inputVal * 1024.0)} KB"
        }
    }

    val bpm = remember(lastTapTimes) {
        if (lastTapTimes.size < 2) 0
        else {
            val intervals = lastTapTimes.zipWithNext { a, b -> b - a }.filter { it > 0 }
            if (intervals.isEmpty()) 0 else (60_000.0 / intervals.average()).toInt()
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Quick Offline Unit Converter", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = inputStr,
                        onValueChange = { inputStr = it },
                        label = { Text("Input Value") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "Length (cm → in)",
                            "Length (m → ft)",
                            "Weight (kg → lb)",
                            "Temp (°C → °F)",
                            "Storage (MB → KB)"
                        ).forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                    Text(
                        text = "= $converted",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Tally Counter & Tap BPM", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Count: $tapCount", style = MaterialTheme.typography.headlineMedium)
                            Text("Tempo: $bpm BPM", style = MaterialTheme.typography.labelLarge, color = WarmAmber)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                tapCount = 0
                                lastTapTimes = emptyList()
                            }) { Text("Reset") }
                            Button(onClick = {
                                tapCount++
                                val now = System.currentTimeMillis()
                                lastTapTimes = (lastTapTimes + now).takeLast(8)
                            }) {
                                Text("TAP")
                            }
                        }
                    }
                }
            }
        }
    }
}
