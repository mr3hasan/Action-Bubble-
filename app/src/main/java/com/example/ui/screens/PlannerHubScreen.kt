package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.StudioModuleCard
import com.example.ui.components.StudioTopBar
import com.example.ui.navigation.Routes
import com.example.ui.theme.*

@Composable
fun PlannerHubScreen(
    routines: List<RoutineItemEntity>,
    notes: List<KnowledgeNoteEntity>,
    workflows: List<MiniWorkflowEntity>,
    remindersCapsules: List<ReminderCapsuleEntity>,
    clipboardPins: List<ClipboardPinEntity> = emptyList(),
    onNavigate: (String) -> Unit
) {
    val pinnedClipsCount = remember(clipboardPins) { clipboardPins.count { it.isPinned } }
    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Planner",
            subtitle = "Clips, habits, notes & reminders"
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StudioModuleCard(
                    title = "Clipboard Pinboard",
                    subtitle = "Pinned clips, URLs & snippets",
                    icon = Icons.Default.ContentPaste,
                    accentColor = SkyBlue,
                    badgeText = "$pinnedClipsCount pinned",
                    tagName = "planner_clipboard",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_CLIPBOARD_PINBOARD) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Routine Analyzer",
                    subtitle = "Habits, timer & stats",
                    icon = Icons.Default.Analytics,
                    accentColor = EmeraldMint,
                    badgeText = "${routines.size} active",
                    tagName = "planner_routine",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_ROUTINE_ANALYZER) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Knowledge Base",
                    subtitle = "Notes, folders & [[links]]",
                    icon = Icons.Default.MenuBook,
                    accentColor = SkyBlue,
                    badgeText = "${notes.size} notes",
                    tagName = "planner_pkb",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_KNOWLEDGE_BASE) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Mini Workflows",
                    subtitle = "1-tap tool shortcuts",
                    icon = Icons.Default.Bolt,
                    accentColor = CyanTeal,
                    badgeText = "${workflows.size} flows",
                    tagName = "planner_workflows",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_MINI_WORKFLOW) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Time Capsule",
                    subtitle = "Reminders & sealed notes",
                    icon = Icons.Default.HourglassBottom,
                    accentColor = WarmAmber,
                    badgeText = "${remindersCapsules.size} items",
                    tagName = "planner_capsule",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_TIME_CAPSULE) }
                )
            }
        }
    }
}
