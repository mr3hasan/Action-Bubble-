package com.example.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.core.content.ContextCompat

object VaultAuthHelper {
    fun canAuthenticateWithDevice(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isDeviceSecure == true) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java)
            val status = bm?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            if (status == BiometricManager.BIOMETRIC_SUCCESS) return true
        }
        return false
    }

    fun openDeviceSecuritySettings(context: Context) {
        val intent = Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    @Suppress("DEPRECATION")
    fun authenticateVault(
        context: Context,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onFallbackConfirmIntent: (Intent) -> Unit,
        onError: (String) -> Unit
    ) {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (!canAuthenticateWithDevice(context)) {
            onError("No fingerprint or screen lock configured on this device.")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val builder = BiometricPrompt.Builder(context)
                .setTitle(title)
                .setSubtitle(subtitle)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                builder.setDeviceCredentialAllowed(true)
            }

            val prompt = builder.build()
            val cancellationSignal = CancellationSignal()
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    val shouldFallbackToKeyguard = errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                        errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                        errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE
                    if (shouldFallbackToKeyguard && km?.isDeviceSecure == true) {
                        val confirmIntent = km.createConfirmDeviceCredentialIntent(title, subtitle)
                        if (confirmIntent != null) {
                            onFallbackConfirmIntent(confirmIntent)
                            return
                        }
                    }
                    if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    ) {
                        onError(errString?.toString().orEmpty().ifBlank { "Authentication failed" })
                    }
                }
            }
            runCatching {
                prompt.authenticate(cancellationSignal, ContextCompat.getMainExecutor(context), callback)
            }.onFailure {
                val confirmIntent = km?.createConfirmDeviceCredentialIntent(title, subtitle)
                if (confirmIntent != null) {
                    onFallbackConfirmIntent(confirmIntent)
                } else {
                    onError(it.message ?: "Unable to start authentication")
                }
            }
        } else {
            val confirmIntent = km?.createConfirmDeviceCredentialIntent(title, subtitle)
            if (confirmIntent != null) {
                onFallbackConfirmIntent(confirmIntent)
            } else {
                onError("Device PIN/pattern unavailable")
            }
        }
    }

    tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
