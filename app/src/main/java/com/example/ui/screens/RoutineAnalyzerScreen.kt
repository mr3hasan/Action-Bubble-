package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.RoutineItemEntity
import com.example.data.local.RoutineLogEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import com.example.ui.components.hexToColor
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val RoutineCategories = listOf(
    "Focus" to "#00E5C3",
    "Creative" to "#7C6BFF",
    "Learning" to "#FFB347",
    "Wellness" to "#22C55E",
    "Break" to "#38BDF8"
)

@Composable
fun RoutineAnalyzerScreen(
    routines: List<RoutineItemEntity>,
    logs: List<RoutineLogEntity>,
    todayEpochDay: Long,
    onAddRoutine: (String, String, Int, Int, Int, String) -> Unit,
    onLogSession: (RoutineItemEntity, Int) -> Unit,
    onDeleteRoutine: (RoutineItemEntity) -> Unit,
    onBack: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var activeTimerRoutine by remember { mutableStateOf<RoutineItemEntity?>(null) }
    var elapsedSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeTimerRoutine) {
        if (activeTimerRoutine != null) {
            elapsedSec = 0
            while (activeTimerRoutine != null) {
                delay(1000L)
                elapsedSec++
            }
        }
    }

    val todayLogs = remember(logs, todayEpochDay) {
        logs.filter { it.dayEpoch == todayEpochDay }
    }
    val todayMinutes = remember(todayLogs) { todayLogs.sumOf { it.minutesSpent } }
    val completedRoutineIdsToday = remember(todayLogs) { todayLogs.map { it.routineId }.toSet() }
    val completionRate = remember(routines, completedRoutineIdsToday) {
        if (routines.isEmpty()) 0 else ((completedRoutineIdsToday.size.toFloat() / routines.size) * 100).toInt().coerceIn(0, 100)
    }

    val last7Days = remember(logs, todayEpochDay) {
        (6 downTo 0).map { offset ->
            val day = todayEpochDay - offset
            val mins = logs.filter { it.dayEpoch == day }.sumOf { it.minutesSpent }
            val label = SimpleDateFormat("EEE", Locale.getDefault()).format(Date(TimeUnit.DAYS.toMillis(day)))
            label to mins
        }
    }

    val categoryTotals = remember(logs) {
        logs.groupBy { it.category }.mapValues { (_, list) -> list.sumOf { it.minutesSpent } }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Daily Routine Analyzer",
            subtitle = "$completionRate% today • ${todayMinutes}m logged",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("add_routine_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Routine")
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active Session Timer Banner
            activeTimerRoutine?.let { running ->
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("LIVE ROUTINE TIMER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(running.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    OfflineMediaHelper.formatDuration(elapsedSec * 1000L),
                                    style = MaterialTheme.typography.headlineMedium
                                )
                            }
                            Button(onClick = {
                                val mins = (elapsedSec / 60).coerceAtLeast(1)
                                onLogSession(running, mins)
                                activeTimerRoutine = null
                            }) {
                                Text("Finish & Log")
                            }
                        }
                    }
                }
            }

            // Weekly Consistency Bar Chart + Summary
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("7-DAY CONSISTENCY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text("${logs.sumOf { it.minutesSpent }} total mins", style = MaterialTheme.typography.titleLarge)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Today Score", style = MaterialTheme.typography.labelSmall)
                                Text("$completionRate%", style = MaterialTheme.typography.titleLarge, color = EmeraldMint)
                            }
                        }

                        val maxMins = (last7Days.maxOfOrNull { it.second } ?: 60).coerceAtLeast(30)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        ) {
                            val slotW = size.width / 7f
                            val barW = slotW * 0.48f
                            last7Days.forEachIndexed { idx, (_, mins) ->
                                val ratio = mins.toFloat() / maxMins.toFloat()
                                val barH = (ratio * (size.height - 16f)).coerceAtLeast(8f)
                                val x = idx * slotW + (slotW - barW) / 2f
                                val y = size.height - barH
                                drawRoundRect(
                                    color = if (idx == 6) CyanTeal else ElectricIndigo.copy(alpha = 0.7f),
                                    topLeft = Offset(x, y),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(10f, 10f)
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            last7Days.forEach { (dayLabel, _) ->
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Category Distribution Donut
            if (categoryTotals.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            val totalAll = categoryTotals.values.sum().coerceAtLeast(1)
                            Canvas(modifier = Modifier.size(92.dp)) {
                                var startAngle = -90f
                                categoryTotals.forEach { (cat, mins) ->
                                    val sweep = (mins.toFloat() / totalAll) * 360f
                                    val hex = RoutineCategories.firstOrNull { it.first == cat }?.second ?: "#00E5C3"
                                    drawArc(
                                        color = hexToColor(hex),
                                        startAngle = startAngle,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Butt)
                                    )
                                    startAngle += sweep
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Category Breakdown", style = MaterialTheme.typography.titleMedium)
                                categoryTotals.forEach { (cat, mins) ->
                                    val hex = RoutineCategories.firstOrNull { it.first == cat }?.second ?: "#00E5C3"
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(hexToColor(hex))
                                        )
                                        Text("$cat: ${mins}m", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Daily Routine Blocks", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showAddDialog = true }) { Text("+ New Habit") }
                }
            }

            if (routines.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = Icons.Default.EventRepeat,
                        title = "No routines yet",
                        tip = "Add your morning focus, study, or creative blocks to analyze your daily consistency."
                    )
                }
            } else {
                items(routines, key = { it.id }) { routine ->
                    val doneToday = completedRoutineIdsToday.contains(routine.id)
                    val accent = hexToColor(routine.colorHex)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (doneToday) accent.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    RoundedCornerShape(18.dp)
                                )
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (doneToday) Icons.Default.CheckCircle else Icons.Default.Schedule,
                                    contentDescription = routine.title,
                                    tint = accent
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(routine.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${routine.category} • ${String.format("%02d:%02d", routine.scheduledHour, routine.scheduledMinute)} • ${routine.targetMinutes}m target",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { activeTimerRoutine = routine }) {
                                Icon(Icons.Default.Timer, contentDescription = "Start Timer")
                            }
                            FilledTonalButton(
                                onClick = { onLogSession(routine, routine.targetMinutes) },
                                modifier = Modifier.testTag("log_routine_${routine.id}")
                            ) {
                                Text(if (doneToday) "+Log" else "Done")
                            }
                            IconButton(onClick = { onDeleteRoutine(routine) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var selectedCat by remember { mutableStateOf(RoutineCategories.first()) }
        var targetMin by remember { mutableFloatStateOf(30f) }
        var hour by remember { mutableFloatStateOf(9f) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Daily Routine") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Routine Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(RoutineCategories) { pair ->
                            FilterChip(
                                selected = selectedCat.first == pair.first,
                                onClick = { selectedCat = pair },
                                label = { Text(pair.first) }
                            )
                        }
                    }
                    Text("Target Duration: ${targetMin.toInt()} mins", style = MaterialTheme.typography.labelLarge)
                    Slider(value = targetMin, onValueChange = { targetMin = it }, valueRange = 10f..120f)
                    Text("Scheduled Hour: ${hour.toInt()}:00", style = MaterialTheme.typography.labelLarge)
                    Slider(value = hour, onValueChange = { hour = it }, valueRange = 5f..23f)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddRoutine(title, selectedCat.first, targetMin.toInt(), hour.toInt(), 0, selectedCat.second)
                        showAddDialog = false
                    },
                    enabled = title.isNotBlank()
                ) {
                    Text("Save Routine")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}
