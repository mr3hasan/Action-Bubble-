package com.example.ui.screens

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.MiniWorkflowEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import com.example.ui.components.hexToColor
import com.example.ui.components.stepDisplayName

private val AvailableWorkflowSteps = listOf(
    "OPEN_VISUAL_MEMORY",
    "OPEN_VOICE_RECORDER",
    "OPEN_SCREEN_SPLIT",
    "OPEN_MEASURE_MATE",
    "OPEN_PATTERN_LAB",
    "OPEN_KNOWLEDGE_BASE",
    "OPEN_COLOR_FONT_LAB",
    "OPEN_TIME_CAPSULE",
    "LOG_FOCUS_ROUTINE"
)

@Composable
fun MiniWorkflowScreen(
    workflows: List<MiniWorkflowEntity>,
    onRunWorkflow: (MiniWorkflowEntity) -> Unit,
    onCreateWorkflow: (String, String, String, String, List<String>, Boolean) -> Unit,
    onDeleteWorkflow: (MiniWorkflowEntity) -> Unit,
    onBack: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Mini Workflow Builder",
            subtitle = "Chain offline tools into 1-tap actions",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("create_workflow_button")
                ) {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = "Create Mini Workflow")
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (workflows.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = Icons.Default.Bolt,
                        title = "No Mini Workflows",
                        tip = "Combine steps like Visual Memory + Knowledge Note + Focus Timer into a single tap.",
                        actionLabel = "Build Workflow",
                        onAction = { showCreateDialog = true }
                    )
                }
            } else {
                items(workflows, key = { it.id }) { flow ->
                    val accent = hexToColor(flow.accentHex)
                    val steps = flow.stepsCsv.split("|").filter { it.isNotBlank() }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Bolt, contentDescription = null, tint = accent)
                                    }
                                    Column {
                                        Text(flow.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${steps.size} steps • Ran ${flow.runCount} times",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onRunWorkflow(flow) },
                                    modifier = Modifier.testTag("run_workflow_${flow.id}")
                                ) {
                                    Text("Run")
                                }
                                IconButton(onClick = { onDeleteWorkflow(flow) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            Text(flow.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            steps.forEachIndexed { idx, s ->
                                Text(
                                    text = "${idx + 1}. ${stepDisplayName(s)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var selectedAccent by remember { mutableStateOf("#00E5C3") }
        val chosenSteps = remember { mutableStateListOf("OPEN_VISUAL_MEMORY", "OPEN_KNOWLEDGE_BASE") }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Mini Workflow") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Workflow Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = desc,
                            onValueChange = { desc = it },
                            label = { Text("Description") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        Text("Accent Color", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("#00E5C3", "#7C6BFF", "#FFB347", "#FF5C77", "#38BDF8")) { hex ->
                                FilterChip(
                                    selected = selectedAccent == hex,
                                    onClick = { selectedAccent = hex },
                                    label = { Text(hex) }
                                )
                            }
                        }
                    }
                    item {
                        Text("Select Action Steps (${chosenSteps.size} selected)", style = MaterialTheme.typography.labelLarge)
                    }
                    items(AvailableWorkflowSteps) { step ->
                        val checked = chosenSteps.contains(step)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (checked) chosenSteps.remove(step) else chosenSteps.add(step)
                                }
                            )
                            Text(stepDisplayName(step), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateWorkflow(name, desc, "bolt", selectedAccent, chosenSteps.toList(), true)
                        showCreateDialog = false
                    },
                    enabled = name.isNotBlank() && chosenSteps.isNotEmpty()
                ) {
                    Text("Save Workflow")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}
