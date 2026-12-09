package com.example.recorder

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class ScreenRecordPermissionActivity : ComponentActivity() {

    private var captureMode: String = MODE_RECORD
    private var withVoice: Boolean = true
    private var cropRegion: ScreenRecordCropRegion = ScreenRecordCropRegion.FULL_SCREEN

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val data = res.data
        if (res.resultCode == RESULT_OK && data != null) {
            if (captureMode == MODE_SCREENSHOT) {
                ScreenRecorderService.captureScreenshot(
                    context = applicationContext,
                    resultCode = res.resultCode,
                    resultData = data,
                    cropRegion = cropRegion
                )
            } else {
                ScreenRecorderService.startRecording(
                    context = applicationContext,
                    resultCode = res.resultCode,
                    resultData = data,
                    withVoice = withVoice,
                    cropRegion = cropRegion
                )
            }
        } else {
            val cancelMsg = if (captureMode == MODE_SCREENSHOT) {
                "Screenshot cancelled"
            } else {
                "Screen recording cancelled"
            }
            ScreenRecordStore.setStatusMessage(cancelMsg)
            Toast.makeText(this, cancelMsg, Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (captureMode == MODE_RECORD && withVoice) {
            val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (!micGranted) {
                withVoice = false
                Toast.makeText(this, "Microphone denied — recording without voice", Toast.LENGTH_SHORT).show()
            }
        }
        requestProjection()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureMode = intent.getStringExtra(EXTRA_CAPTURE_MODE) ?: MODE_RECORD
        withVoice = if (captureMode == MODE_SCREENSHOT) {
            false
        } else {
            intent.getBooleanExtra(ScreenRecorderService.EXTRA_WITH_VOICE, true)
        }
        cropRegion = ScreenRecordCropRegion(
            leftFrac = intent.getFloatExtra(ScreenRecorderService.EXTRA_CROP_LEFT, 0f),
            topFrac = intent.getFloatExtra(ScreenRecorderService.EXTRA_CROP_TOP, 0f),
            rightFrac = intent.getFloatExtra(ScreenRecorderService.EXTRA_CROP_RIGHT, 1f),
            bottomFrac = intent.getFloatExtra(ScreenRecorderService.EXTRA_CROP_BOTTOM, 1f)
        ).clamped()

        val needed = mutableListOf<String>()
        if (captureMode == MODE_RECORD &&
            withVoice &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        } else {
            requestProjection()
        }
    }

    private fun requestProjection() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    companion object {
        private const val EXTRA_CAPTURE_MODE = "extra_capture_mode"
        private const val MODE_RECORD = "RECORD"
        private const val MODE_SCREENSHOT = "SCREENSHOT"

        fun launch(
            context: Context,
            withVoice: Boolean,
            cropRegion: ScreenRecordCropRegion
        ) {
            val clamped = cropRegion.clamped()
            val intent = Intent(context, ScreenRecordPermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_CAPTURE_MODE, MODE_RECORD)
                putExtra(ScreenRecorderService.EXTRA_WITH_VOICE, withVoice)
                putExtra(ScreenRecorderService.EXTRA_CROP_LEFT, clamped.leftFrac)
                putExtra(ScreenRecorderService.EXTRA_CROP_TOP, clamped.topFrac)
                putExtra(ScreenRecorderService.EXTRA_CROP_RIGHT, clamped.rightFrac)
                putExtra(ScreenRecorderService.EXTRA_CROP_BOTTOM, clamped.bottomFrac)
            }
            context.startActivity(intent)
        }

        fun launchScreenshot(
            context: Context,
            cropRegion: ScreenRecordCropRegion
        ) {
            val clamped = cropRegion.clamped()
            val intent = Intent(context, ScreenRecordPermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_CAPTURE_MODE, MODE_SCREENSHOT)
                putExtra(ScreenRecorderService.EXTRA_WITH_VOICE, false)
                putExtra(ScreenRecorderService.EXTRA_CROP_LEFT, clamped.leftFrac)
                putExtra(ScreenRecorderService.EXTRA_CROP_TOP, clamped.topFrac)
                putExtra(ScreenRecorderService.EXTRA_CROP_RIGHT, clamped.rightFrac)
                putExtra(ScreenRecorderService.EXTRA_CROP_BOTTOM, clamped.bottomFrac)
            }
            context.startActivity(intent)
        }
    }
}
