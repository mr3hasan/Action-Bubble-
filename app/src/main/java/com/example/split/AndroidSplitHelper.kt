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
import android.view.WindowManager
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

    fun Context.findActivity(): Activity? {
        var ctx: Context? = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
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
                SplitLaunchResult.LaunchedAdjacent("Opened $appLabel in adjacent split pane")
            } else {
                SplitLaunchResult.RequiresSystemSplitHint(
                    "Launched $appLabel with Split Adjacent flag. On phones, open Recents → tap app icon → Split screen first for dual-window pairing."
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
                SplitLaunchResult.LaunchedAdjacent("Split launched: $primaryLabel + $secondaryLabel")
            } else {
                SplitLaunchResult.RequiresSystemSplitHint(
                    "Sent split launch for $primaryLabel & $secondaryLabel. Put Action Bubble in Android Split Screen from Recents for instant 2-app side-by-side."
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

            val (wFrac, hFrac) = when (sizePreset) {
                "SMALL" -> 0.68f to 0.48f
                "TALL" -> 0.84f to 0.74f
                else -> 0.78f to 0.58f
            }
            val winW = (screenRect.width() * wFrac).toInt().coerceAtLeast(360)
            val winH = (screenRect.height() * hFrac).toInt().coerceAtLeast(420)
            val left = ((screenRect.width() - winW) / 2).coerceAtLeast(24)
            val top = ((screenRect.height() - winH) / 2).coerceAtLeast(60)
            val bounds = Rect(left, top, left + winW, top + winH)

            val options = ActivityOptions.makeBasic().apply {
                setLaunchBounds(bounds)
                // Attempt Android freeform windowing mode (WINDOWING_MODE_FREEFORM = 5)
                runCatching {
                    val method = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    method.invoke(this, 5)
                }
            }

            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                    Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
            )
            context.startActivity(launchIntent, options.toBundle())

            val hasFreeformFeature = context.packageManager.hasSystemFeature(
                PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT
            )
            if (hasFreeformFeature || Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                FloatingLaunchResult.LaunchedFloating("Opened $appLabel in Floating Window")
            } else {
                FloatingLaunchResult.RequiresFreeformHint(
                    "Sent Floating Window request for $appLabel. If full-screen, enable Freeform/Pop-up view in Developer Options or OEM Multi-window settings."
                )
            }
        }.getOrElse {
            FloatingLaunchResult.Error("Unable to open $appLabel as floating window")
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
