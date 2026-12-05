package com.example.ui.components

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.security.VaultAuthHelper
import com.example.ui.theme.AppIcons

@Composable
fun VaultLockGate(
    isLocked: Boolean,
    sectionName: String,
    showBackButton: Boolean = true,
    onUnlocked: () -> Unit,
    onBack: () -> Unit = {},
    content: @Composable () -> Unit
) {
    if (!isLocked) {
        content()
        return
    }

    val context = LocalContext.current
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val canAuth = remember(isLocked, sectionName) { VaultAuthHelper.canAuthenticateWithDevice(context) }

    val fallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onUnlocked()
        } else {
            errorMsg = "Verification canceled"
        }
    }

    fun triggerAuth() {
        errorMsg = null
            VaultAuthHelper.authenticateVault(
            context = context,
            title = "Unlock $sectionName",
            subtitle = "Verify identity",
            onSuccess = onUnlocked,
            onFallbackConfirmIntent = { intent -> fallbackLauncher.launch(intent) },
            onError = { msg -> errorMsg = msg }
        )
    }

    LaunchedEffect(sectionName, isLocked) {
        if (isLocked && canAuth) {
            triggerAuth()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .glassPanelStyle(
                    cornerRadius = 26.dp,
                    accentTint = MaterialTheme.colorScheme.primary
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (canAuth) AppIcons.Fingerprint else Icons.Default.Lock,
                        contentDescription = "Locked vault",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = "$sectionName Locked",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = if (canAuth) {
                        "Verify identity to unlock"
                    } else {
                        "No screen lock configured"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }

                if (canAuth) {
                    Button(
                        onClick = ::triggerAuth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("unlock_vault_button")
                    ) {
                        Icon(AppIcons.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock")
                    }
                } else {
                    Button(
                        onClick = {
                            Toast.makeText(context, "Screen lock not configured", Toast.LENGTH_SHORT).show()
                            VaultAuthHelper.openDeviceSecuritySettings(context)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Security Settings")
                    }
                    OutlinedButton(
                        onClick = onUnlocked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unlock_vault_button")
                    ) {
                        Text("Continue to $sectionName")
                    }
                }

                if (showBackButton) {
                    TextButton(onClick = onBack) {
                        Text("Go Back")
                    }
                }
            }
        }
    }
}
