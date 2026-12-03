package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PdfDocumentEntity
import com.example.data.local.VisualMemoryEntity
import com.example.data.local.VoiceMemoEntity
import com.example.ui.components.StudioModuleCard
import com.example.ui.components.StudioTopBar
import com.example.ui.navigation.Routes
import com.example.ui.theme.CoralRose
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.EmeraldMint

@Composable
fun VaultHubScreen(
    visualMemories: List<VisualMemoryEntity>,
    voiceMemos: List<VoiceMemoEntity>,
    exportedPdfs: List<PdfDocumentEntity> = emptyList(),
    onNavigate: (String) -> Unit
) {
    val totalVisualBytes = visualMemories.sumOf { it.fileSizeBytes }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Memory & Asset Vault",
            subtitle = "${visualMemories.size} screenshots • ${voiceMemos.size} voice • ${exportedPdfs.size} PDFs"
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Offline Storage: ${OfflineMediaHelper.formatFileSize(totalVisualBytes)} in Visual Memory",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            item {
                StudioModuleCard(
                    title = "Visual Memory & Smart Search",
                    subtitle = "Import screenshots via Photo Picker, annotate, extract palettes, and search by color family or tags.",
                    icon = Icons.Default.ImageSearch,
                    accentColor = CyanTeal,
                    badgeText = "${visualMemories.size} items",
                    tagName = "vault_visual_memory",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_VISUAL_MEMORY) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Image to PDF Creator",
                    subtitle = "Select gallery photos or Visual Memory shots, choose compression quality, and build clean A4 PDFs offline.",
                    icon = Icons.Default.PictureAsPdf,
                    accentColor = EmeraldMint,
                    badgeText = "${exportedPdfs.size} PDFs",
                    tagName = "vault_image_to_pdf",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_IMAGE_TO_PDF) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Voice Recorder Studio",
                    subtitle = "Capture high-quality offline AAC voice memos with live waveform visualization & instant playback.",
                    icon = Icons.Default.Mic,
                    accentColor = CoralRose,
                    badgeText = "${voiceMemos.size} clips",
                    tagName = "vault_voice_recorder",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_VOICE_RECORDER) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Digital Asset Manager",
                    subtitle = "Browse, inspect resolution/metadata, rename, filter & share screenshots, patterns, and audio files.",
                    icon = Icons.Default.FolderSpecial,
                    accentColor = ElectricIndigo,
                    badgeText = "${visualMemories.size + voiceMemos.size} assets",
                    tagName = "vault_asset_manager",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_ASSET_MANAGER) }
                )
            }
        }
    }
}
