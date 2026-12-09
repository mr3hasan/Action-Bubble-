package com.example.split

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import com.example.overlay.EdgeOverlayStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val iconBitmap: Bitmap? = null
)

data class SplitAppPair(
    val id: String,
    val name: String,
    val primaryPackage: String,
    val primaryLabel: String,
    val secondaryPackage: String,
    val secondaryLabel: String
)

data class FloatingAppItem(
    val packageName: String,
    val label: String,
    val sizePreset: String = "MEDIUM" // SMALL, MEDIUM, TALL
)

sealed class SplitLaunchResult {
    data class LaunchedAdjacent(val message: String) : SplitLaunchResult()
    data class RequiresSystemSplitHint(val message: String) : SplitLaunchResult()
    data class Error(val message: String) : SplitLaunchResult()
}

sealed class FloatingLaunchResult {
    data class LaunchedFloating(val message: String) : FloatingLaunchResult()
    data class RequiresFreeformHint(val message: String) : FloatingLaunchResult()
    data class Error(val message: String) : FloatingLaunchResult()
}

object AndroidSplitHelper {

    private const val WINDOWING_MODE_FREEFORM = 5

    fun Context.findActivity(): Activity? {
        var ctx: Context? = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    fun isFreeformSupported(context: Context): Boolean {
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)) {
            return true
        }
        val devFreeform = runCatching {
            Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1
        }.getOrDefault(false)
        val systemFreeform = runCatching {
            Settings.Global.getInt(context.contentResolver, "freeform_window_management", 0) == 1
        }.getOrDefault(false)
        return devFreeform || systemFreeform
    }

    fun openFreeformDeveloperSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val started = runCatching { context.startActivity(intent) }.isSuccess
            if (started) return true
        }
        return false
    }

    suspend fun loadLaunchableApps(context: Context): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val seenPackages = mutableSetOf<String>()
        resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (!seenPackages.add(pkg)) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: pkg
            val iconBmp = runCatching { drawableToBitmap(info.loadIcon(pm)) }.getOrNull()
            InstalledAppInfo(
                packageName = pkg,
                label = label,
                iconBitmap = iconBmp
            )
        }.sortedBy { it.label.lowercase() }
    }

    fun launchSingleAppAdjacent(context: Context, packageName: String, appLabel: String): SplitLaunchResult {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: return SplitLaunchResult.Error("Cannot launch $appLabel")

        val activity = context.findActivity()
        val inMultiWindow = activity?.isInMultiWindowMode == true

        return runCatching {
            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            )
            context.startActivity(launchIntent)
            if (inMultiWindow) {
                EdgeOverlayStatus.notifyFloatingWindowCue(
                    packageName = "split:$packageName",
                    label = appLabel,
                    bounds = null,
                    isSplitScreen = true
                )
                SplitLaunchResult.LaunchedAdjacent("Opened $appLabel in split view")
            } else {
                SplitLaunchResult.RequiresSystemSplitHint(
                    "Split-screen required for $appLabel"
                )
            }
        }.getOrElse {
            SplitLaunchResult.Error("Unable to open $appLabel")
        }
    }

    fun launchTwoAppsInSplit(
        context: Context,
        primaryPackage: String,
        primaryLabel: String,
        secondaryPackage: String,
        secondaryLabel: String
    ): SplitLaunchResult {
        val pm = context.packageManager
        val intent1 = pm.getLaunchIntentForPackage(primaryPackage)
            ?: return SplitLaunchResult.Error("Cannot launch $primaryLabel")
        val intent2 = pm.getLaunchIntentForPackage(secondaryPackage)
            ?: return SplitLaunchResult.Error("Cannot launch $secondaryLabel")

        val activity = context.findActivity()
        val inMultiWindow = activity?.isInMultiWindowMode == true

        return runCatching {
            intent1.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent2.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            )

            if (primaryPackage == context.packageName) {
                context.startActivity(intent2)
            } else if (inMultiWindow) {
                context.startActivity(intent1)
                context.startActivity(intent2)
            } else {
                context.startActivities(arrayOf(intent1, intent2))
            }

            if (inMultiWindow) {
                EdgeOverlayStatus.notifyFloatingWindowCue(
                    packageName = "split:$primaryPackage+$secondaryPackage",
                    label = "$primaryLabel + $secondaryLabel",
                    bounds = null,
                    isSplitScreen = true
                )
                SplitLaunchResult.LaunchedAdjacent("Split: $primaryLabel + $secondaryLabel")
            } else {
                SplitLaunchResult.RequiresSystemSplitHint(
                    "Open in Android Split-Screen"
                )
            }
        }.getOrElse {
            SplitLaunchResult.Error("Could not start split pair")
        }
    }

    fun launchAppFloating(
        context: Context,
        packageName: String,
        appLabel: String,
        sizePreset: String = "MEDIUM"
    ): FloatingLaunchResult {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: return FloatingLaunchResult.Error("Cannot launch $appLabel")

        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val screenRect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wm.currentWindowMetrics.bounds
            } else {
                val dm = context.resources.displayMetrics
                Rect(0, 0, dm.widthPixels, dm.heightPixels)
            }

            val (wFrac, hFrac) = parseFloatingSizeFractions(sizePreset)
            val winW = (screenRect.width() * wFrac).toInt().coerceAtLeast(360)
            val winH = (screenRect.height() * hFrac).toInt().coerceAtLeast(420)
            val left = ((screenRect.width() - winW) / 2).coerceAtLeast(24)
            val top = ((screenRect.height() - winH) / 2).coerceAtLeast(72)
            val bounds = Rect(left, top, left + winW, top + winH)

            var freeformSetViaMethod = false
            val options = ActivityOptions.makeBasic().apply {
                setLaunchBounds(bounds)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setLaunchDisplayId(Display.DEFAULT_DISPLAY)
                }
                // Request Android freeform windowing mode (WINDOWING_MODE_FREEFORM = 5)
                freeformSetViaMethod = runCatching {
                    val method = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    method.invoke(this, WINDOWING_MODE_FREEFORM)
                    true
                }.getOrDefault(false)
            }
            val bundle = options.toBundle() ?: Bundle()
            if (!freeformSetViaMethod) {
                bundle.putInt("android.activity.windowingMode", WINDOWING_MODE_FREEFORM)
            }

            // IMPORTANT: Do NOT add FLAG_ACTIVITY_LAUNCH_ADJACENT here — that flag triggers Split Screen!
            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            )
            context.startActivity(launchIntent, bundle)
            EdgeOverlayStatus.notifyFloatingWindowCue(packageName, appLabel, bounds)

            if (isFreeformSupported(context)) {
                FloatingLaunchResult.LaunchedFloating("Opened $appLabel")
            } else {
                FloatingLaunchResult.RequiresFreeformHint(
                    "Freeform mode disabled"
                )
            }
        }.getOrElse {
            FloatingLaunchResult.Error("Unable to open $appLabel as floating window")
        }
    }

    fun launchTwoAppsFreeformSplit(
        context: Context,
        primaryPackage: String,
        primaryLabel: String,
        secondaryPackage: String,
        secondaryLabel: String,
        topRatio: Float = 0.5f
    ): FloatingLaunchResult {
        val pm = context.packageManager
        val intent1 = pm.getLaunchIntentForPackage(primaryPackage)
            ?: return FloatingLaunchResult.Error("Cannot launch $primaryLabel")
        val intent2 = pm.getLaunchIntentForPackage(secondaryPackage)
            ?: return FloatingLaunchResult.Error("Cannot launch $secondaryLabel")

        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val screenRect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wm.currentWindowMetrics.bounds
            } else {
                val dm = context.resources.displayMetrics
                Rect(0, 0, dm.widthPixels, dm.heightPixels)
            }

            val ratio = topRatio.coerceIn(0.15f, 0.85f)
            val padX = 12
            val topPad = 72
            val bottomPad = 36
            val gap = 12
            val usableH = (screenRect.height() - topPad - bottomPad - gap).coerceAtLeast(320)
            val topH = (usableH * ratio).toInt().coerceAtLeast(160)
            val topRect = Rect(
                padX,
                topPad,
                (screenRect.width() - padX).coerceAtLeast(padX + 240),
                topPad + topH
            )
            val bottomRect = Rect(
                padX,
                topRect.bottom + gap,
                (screenRect.width() - padX).coerceAtLeast(padX + 240),
                (screenRect.height() - bottomPad).coerceAtLeast(topRect.bottom + gap + 160)
            )

            fun buildFreeformBundle(bounds: Rect): Bundle {
                var freeformSet = false
                val options = ActivityOptions.makeBasic().apply {
                    setLaunchBounds(bounds)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setLaunchDisplayId(Display.DEFAULT_DISPLAY)
                    }
                    freeformSet = runCatching {
                        val method = ActivityOptions::class.java.getMethod(
                            "setLaunchWindowingMode",
                            Int::class.javaPrimitiveType
                        )
                        method.invoke(this, WINDOWING_MODE_FREEFORM)
                        true
                    }.getOrDefault(false)
                }
                return (options.toBundle() ?: Bundle()).apply {
                    if (!freeformSet) {
                        putInt("android.activity.windowingMode", WINDOWING_MODE_FREEFORM)
                    }
                }
            }

            intent1.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            intent2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            context.startActivity(intent1, buildFreeformBundle(topRect))
            context.startActivity(intent2, buildFreeformBundle(bottomRect))

            val dividerRect = Rect(
                padX,
                topRect.bottom,
                (screenRect.width() - padX).coerceAtLeast(padX + 240),
                bottomRect.top.coerceAtLeast(topRect.bottom + gap)
            )
            EdgeOverlayStatus.notifyFloatingWindowCue(
                packageName = "split:$primaryPackage+$secondaryPackage",
                label = "$primaryLabel + $secondaryLabel",
                bounds = dividerRect,
                isSplitScreen = true,
                primaryBounds = topRect,
                secondaryBounds = bottomRect,
                isHorizontalSplit = true
            )

            if (isFreeformSupported(context)) {
                FloatingLaunchResult.LaunchedFloating(
                    "Freeform split (${(ratio * 100).toInt()}% / ${(100 - (ratio * 100).toInt())}%)"
                )
            } else {
                FloatingLaunchResult.RequiresFreeformHint("Enable Freeform in Developer Options for custom ratio")
            }
        }.getOrElse {
            FloatingLaunchResult.Error("Unable to launch freeform split")
        }
    }

    fun parseFloatingSizeFractions(sizePreset: String): Pair<Float, Float> {
        if (sizePreset.startsWith("CUSTOM:")) {
            val parts = sizePreset.removePrefix("CUSTOM:").split("x", ":")
            val wPct = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(45, 92) ?: 78
            val hPct = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(35, 86) ?: 58
            return (wPct / 100f) to (hPct / 100f)
        }
        return when (sizePreset) {
            "SMALL" -> 0.68f to 0.46f
            "TALL" -> 0.84f to 0.72f
            else -> 0.78f to 0.56f
        }
    }

    fun formatSizePresetLabel(sizePreset: String): String {
        return if (sizePreset.startsWith("CUSTOM:")) {
            val (w, h) = parseFloatingSizeFractions(sizePreset)
            "${(w * 100).toInt()}% × ${(h * 100).toInt()}% window"
        } else {
            "$sizePreset window"
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }
}
