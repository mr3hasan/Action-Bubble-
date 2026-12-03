package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.StudioModuleCard
import com.example.ui.components.StudioTopBar
import com.example.ui.navigation.Routes
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.SkyBlue
import com.example.ui.theme.WarmAmber

@Composable
fun PlannerHubScreen(
    routines: List<RoutineItemEntity>,
    notes: List<KnowledgeNoteEntity>,
    workflows: List<MiniWorkflowEntity>,
    remindersCapsules: List<ReminderCapsuleEntity>,
    clipboardPins: List<ClipboardPinEntity> = emptyList(),
    onNavigate: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Knowledge & Routine Planner",
            subtitle = "Analyze daily habits, clipboards, workflows & capsules"
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StudioModuleCard(
                    title = "Clipboard Pinboard",
                    subtitle = "Save, search, pin & 1-tap copy frequently used addresses, links, and snippets completely offline.",
                    icon = Icons.Default.ContentPaste,
                    accentColor = SkyBlue,
                    badgeText = "${clipboardPins.count { it.isPinned }} pinned",
                    tagName = "planner_clipboard",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_CLIPBOARD_PINBOARD) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Daily Routine Analyzer",
                    subtitle = "Track daily habits, run focus sessions, and inspect 7-day consistency & category charts.",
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
                    title = "Personal Knowledge Base",
                    subtitle = "Organize offline notes into folders, link concepts with [[backlinks]] & attach visual assets.",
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
                    title = "Mini Workflow Builder",
                    subtitle = "Automate multi-step offline actions and pin 1-tap workflows right onto your dashboard.",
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
                    title = "Reminder & Time Capsule",
                    subtitle = "Schedule local offline reminders or lock Time Capsule letters to unlock in the future.",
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
