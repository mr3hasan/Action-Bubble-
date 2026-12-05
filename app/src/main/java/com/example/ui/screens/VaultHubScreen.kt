package com.example.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PdfDocumentEntity
import com.example.data.local.VisualMemoryEntity
import com.example.data.local.VoiceMemoEntity
import com.example.security.VaultAuthHelper
import com.example.ui.components.StudioModuleCard
import com.example.ui.components.StudioTopBar
import com.example.ui.components.glassPanelStyle
import com.example.ui.navigation.Routes
import com.example.ui.theme.*

@Composable
fun VaultHubScreen(
    visualMemories: List<VisualMemoryEntity>,
    voiceMemos: List<VoiceMemoEntity>,
    exportedPdfs: List<PdfDocumentEntity> = emptyList(),
    vaultLockEnabled: Boolean = false,
    onToggleVaultLock: (Boolean) -> Unit = {},
    onLockNow: () -> Unit = {},
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val totalVisualBytes = remember(visualMemories) { visualMemories.sumOf { it.fileSizeBytes } }

    val confirmToDisableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onToggleVaultLock(false)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Memory & Asset Vault",
            subtitle = "${visualMemories.size} screenshots • ${voiceMemos.size} voice • ${exportedPdfs.size} PDFs",
            actions = {
                if (vaultLockEnabled) {
                    IconButton(
                        onClick = onLockNow,
                        modifier = Modifier.testTag("vault_lock_now_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Lock Vault Now",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanelStyle(
                            cornerRadius = 20.dp,
                            accentTint = if (vaultLockEnabled) MaterialTheme.colorScheme.primary else null
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (vaultLockEnabled) AppIcons.VerifiedUser else AppIcons.Fingerprint,
                                contentDescription = null,
                                tint = if (vaultLockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text("Private Vault Lock", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (vaultLockEnabled) {
                                        "Auto-locks on exit"
                                    } else {
                                        "Biometric or PIN lock"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = vaultLockEnabled,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    if (!VaultAuthHelper.canAuthenticateWithDevice(context)) {
                                        Toast.makeText(
                                            context,
                                            "Screen lock not configured",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        VaultAuthHelper.openDeviceSecuritySettings(context)
                                    } else {
                                        onToggleVaultLock(true)
                                    }
                                } else {
                                    if (VaultAuthHelper.canAuthenticateWithDevice(context)) {
                                        VaultAuthHelper.authenticateVault(
                                            context = context,
                                            title = "Disable Vault Lock",
                                            subtitle = "Verify identity",
                                            onSuccess = { onToggleVaultLock(false) },
                                            onFallbackConfirmIntent = { confirmToDisableLauncher.launch(it) },
                                            onError = { msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    } else {
                                        onToggleVaultLock(false)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("switch_vault_lock")
                        )
                    }
                }
            }
            item {
                Text(
                    text = "Storage: ${OfflineMediaHelper.formatFileSize(totalVisualBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            item {
                StudioModuleCard(
                    title = "Visual Memory",
                    subtitle = "Screenshots, OCR & color search",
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
                    title = "Image to PDF",
                    subtitle = "Merge & compress A4 PDFs",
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
                    title = "Voice Recorder",
                    subtitle = "AAC audio & waveforms",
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
                    title = "Asset Manager",
                    subtitle = "Browse, backup & share files",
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
