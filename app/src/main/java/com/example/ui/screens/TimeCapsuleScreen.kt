package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.ReminderCapsuleEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.delay

@Composable
fun TimeCapsuleScreen(
    items: List<ReminderCapsuleEntity>,
    onCreateItem: (String, String, String, Long, Boolean, String) -> Unit,
    onToggleComplete: (ReminderCapsuleEntity) -> Unit,
    onUnlockCapsule: (ReminderCapsuleEntity) -> Unit,
    onDeleteItem: (ReminderCapsuleEntity) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(5000L)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        showCreateDialog = true
    }

    fun requestNotificationThenCreate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            showCreateDialog = true
        }
    }

    val reminders = remember(items) { items.filter { it.type == "REMINDER" } }
    val capsules = remember(items) { items.filter { it.type == "CAPSULE" } }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Reminder & Time Capsule",
            subtitle = "Offline alerts & locked future messages",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { requestNotificationThenCreate() },
                    modifier = Modifier.testTag("add_reminder_capsule_button")
                ) {
                    Icon(Icons.Default.AddAlarm, contentDescription = "Create Reminder or Capsule")
                }
            }
        )

        TabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                text = { Text("Reminders (${reminders.size})") }
            )
            Tab(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                text = { Text("Time Capsules (${capsules.size})") }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (activeTab == 0) {
                if (reminders.isEmpty()) {
                    item {
                        EmptyStudioState(
                            icon = Icons.Default.NotificationsActive,
                            title = "No offline reminders",
                            tip = "Schedule local reminders for routines, breaks, or project deadlines without internet.",
                            actionLabel = "New Reminder",
                            onAction = { requestNotificationThenCreate() }
                        )
                    }
                } else {
                    items(reminders, key = { it.id }) { rem ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Checkbox(
                                    checked = rem.isCompleted,
                                    onCheckedChange = { onToggleComplete(rem) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rem.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${rem.tag} • ${OfflineMediaHelper.formatDateTime(rem.triggerAtMillis)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (rem.body.isNotBlank() && rem.body != rem.title) {
                                        Text(rem.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                IconButton(onClick = { onDeleteItem(rem) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(145.dp)
                            .clip(RoundedCornerShape(22.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_time_capsule),
                            contentDescription = "Sealed Time Capsule",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0x550D1017), Color(0xDD0D1017))
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "Digital Time Capsule",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = "Write a letter to your future self — sealed offline until unlock date.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = WarmAmber
                            )
                        }
                    }
                }

                if (capsules.isEmpty()) {
                    item {
                        EmptyStudioState(
                            icon = Icons.Default.LockClock,
                            title = "No sealed capsules yet",
                            tip = "Seal a reflection, goal, or secret note for 1 minute, 1 week, or 1 year from now.",
                            actionLabel = "Seal Time Capsule",
                            onAction = { requestNotificationThenCreate() }
                        )
                    }
                } else {
                    items(capsules, key = { it.id }) { cap ->
                        val readyToUnlock = nowMillis >= cap.triggerAtMillis
                        val remainingMs = (cap.triggerAtMillis - nowMillis).coerceAtLeast(0L)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (cap.isUnlocked) CyanTeal.copy(alpha = 0.55f)
                                        else WarmAmber.copy(alpha = 0.5f),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (cap.isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = if (cap.isUnlocked) CyanTeal else WarmAmber
                                        )
                                        Text(cap.title, style = MaterialTheme.typography.titleMedium)
                                    }
                                    IconButton(onClick = { onDeleteItem(cap) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }

                                if (cap.isUnlocked) {
                                    Text(
                                        text = cap.body,
                                        fontFamily = PlayfairDisplayFontFamily,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = "Unlocked • Sealed ${OfflineMediaHelper.formatDateTime(cap.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanTeal
                                    )
                                } else {
                                    Text(
                                        text = if (readyToUnlock) {
                                            "Capsule timer complete! Tap below to break the seal."
                                        } else {
                                            "Sealed • Unlocks at ${OfflineMediaHelper.formatDateTime(cap.triggerAtMillis)} (${formatCountdown(remainingMs)} left)"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { onUnlockCapsule(cap) },
                                        enabled = readyToUnlock,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (readyToUnlock) "Break Seal & Unlock" else "Locked Until Schedule")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        val defaultType = if (activeTab == 1) "CAPSULE" else "REMINDER"
        var type by remember { mutableStateOf(defaultType) }
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var delayMins by remember { mutableLongStateOf(15L) }
        var tag by remember { mutableStateOf("Personal") }

        val delayPresets = listOf(
            "1m" to 1L,
            "15m" to 15L,
            "1h" to 60L,
            "1 day" to 1440L,
            "30 days" to 43200L,
            "1 year" to 525600L
        )

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(if (type == "CAPSULE") "Seal Time Capsule" else "Schedule Offline Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "REMINDER", onClick = { type = "REMINDER" }, label = { Text("Reminder") })
                        FilterChip(selected = type == "CAPSULE", onClick = { type = "CAPSULE" }, label = { Text("Time Capsule") })
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text(if (type == "CAPSULE") "Message to your future self..." else "Reminder details") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Trigger / Unlock Delay", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(delayPresets) { (label, mins) ->
                            FilterChip(
                                selected = delayMins == mins,
                                onClick = { delayMins = mins },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateItem(title, body, type, delayMins, false, tag)
                        showCreateDialog = false
                    },
                    enabled = title.isNotBlank()
                ) {
                    Text(if (type == "CAPSULE") "Seal Capsule" else "Set Reminder")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun formatCountdown(ms: Long): String {
    val mins = ms / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        days > 0 -> "${days}d ${hours % 24}h"
        hours > 0 -> "${hours}h ${mins % 60}m"
        else -> "${mins.coerceAtLeast(1)}m"
    }
}
