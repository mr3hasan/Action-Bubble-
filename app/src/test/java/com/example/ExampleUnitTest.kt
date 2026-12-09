package com.example

import com.example.capture.QuickScreenshotHelper
import com.example.data.local.OfflineMediaHelper
import com.example.overlay.MiniPadCalculatorEngine
import com.example.recorder.ScreenRecordCropRegion
import com.example.split.AndroidSplitHelper
import com.example.ui.components.routeForStep
import com.example.ui.components.stepDisplayName
import com.example.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun offlineMediaFormatting_isAccurate() {
        assertEquals("512 B", OfflineMediaHelper.formatFileSize(512))
        assertEquals("2.0 KB", OfflineMediaHelper.formatFileSize(2048))
        assertEquals("01:05", OfflineMediaHelper.formatDuration(65_000L))
    }

    @Test
    fun workflowStepMapping_resolvesRoutesCorrectly() {
        assertEquals(Routes.ROUTE_SCREEN_SPLIT, routeForStep("OPEN_SCREEN_SPLIT"))
        assertEquals(Routes.ROUTE_PATTERN_LAB, routeForStep("OPEN_PATTERN_LAB"))
        assertEquals(Routes.ROUTE_CLIPBOARD_PINBOARD, routeForStep("OPEN_CLIPBOARD"))
        assertEquals(Routes.ROUTE_IMAGE_TO_PDF, routeForStep("OPEN_IMAGE_PDF"))
        assertNull(routeForStep("LOG_FOCUS_ROUTINE"))
        assertEquals("Screen Split", stepDisplayName("OPEN_SCREEN_SPLIT"))
        assertEquals("Clipboard Pinboard", stepDisplayName("OPEN_CLIPBOARD"))
        assertEquals("Image to PDF", stepDisplayName("OPEN_IMAGE_PDF"))
    }

    @Test
    fun miniPadCalculator_evaluatesExpressionsAndPrecedence() {
        assertEquals("24", MiniPadCalculatorEngine.evaluateExpression("12+3*4"))
        assertEquals("25", MiniPadCalculatorEngine.evaluateExpression("100÷4"))
        assertEquals("3.75", MiniPadCalculatorEngine.evaluateExpression("15×0.25"))
        assertEquals("1.5", MiniPadCalculatorEngine.evaluateExpression("150%"))
        assertEquals("Error", MiniPadCalculatorEngine.evaluateExpression("10/0"))
        assertEquals("25:00", MiniPadCalculatorEngine.formatCountdown(1500))
        assertEquals("01:05", MiniPadCalculatorEngine.formatCountdown(65))
    }

    @Test
    fun miniPadCalculator_tokenAppendingPreventsInvalidInput() {
        assertEquals("12+", MiniPadCalculatorEngine.appendToken("12*", "+"))
        assertEquals("0.", MiniPadCalculatorEngine.appendToken("", "."))
        assertEquals("12.34", MiniPadCalculatorEngine.appendToken("12.34", "."))
        assertEquals("12", MiniPadCalculatorEngine.appendToken("123", "⌫"))
        assertEquals("", MiniPadCalculatorEngine.appendToken("123", "C"))
    }

    @Test
    fun floatingSizePresetParsing_clampsCustomAndFormatsLabels() {
        val (cw, ch) = AndroidSplitHelper.parseFloatingSizeFractions("CUSTOM:82x64")
        assertEquals(0.82f, cw, 0.001f)
        assertEquals(0.64f, ch, 0.001f)

        val (clampedW, clampedH) = AndroidSplitHelper.parseFloatingSizeFractions("CUSTOM:120x10")
        assertEquals(0.92f, clampedW, 0.001f)
        assertEquals(0.35f, clampedH, 0.001f)

        assertEquals("82% × 64% window", AndroidSplitHelper.formatSizePresetLabel("CUSTOM:82x64"))
        assertEquals("MEDIUM window", AndroidSplitHelper.formatSizePresetLabel("MEDIUM"))
    }

    @Test
    fun screenRecordCropRegion_computesAlignedDimensions() {
        assertTrue(ScreenRecordCropRegion.FULL_SCREEN.isFullScreen())
        val halfTop = ScreenRecordCropRegion(0f, 0f, 1f, 0.5f)
        assertFalse(halfTop.isFullScreen())

        val (w, h) = halfTop.computeOutputSize(1080, 2400, maxLongSide = 1280)
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
        assertTrue(w in 128..1280)
        assertTrue(h in 128..1280)
        assertEquals(1088, w)
        assertEquals(1200, h)

        val clamped = ScreenRecordCropRegion(-0.2f, 0.5f, -0.1f, 0.51f).clamped()
        assertTrue(clamped.leftFrac >= 0f)
        assertTrue(clamped.widthFrac >= 0.12f - 0.0001f)
        assertTrue(clamped.heightFrac >= 0.12f - 0.0001f)
    }

    @Test
    fun quickScreenshot_cropRectAndPureBlackDetection_areAccurate() {
        val region = ScreenRecordCropRegion(0.25f, 0.10f, 0.75f, 0.60f)
        val rect = QuickScreenshotHelper.computePixelCropRect(1080, 2400, region)
        assertEquals(270, rect.left)
        assertEquals(240, rect.top)
        assertEquals(540, rect.width)
        assertEquals(1200, rect.height)

        assertTrue(QuickScreenshotHelper.isUniformPureBlackSample(intArrayOf(0xFF000000.toInt(), 0x00000000)))
        assertFalse(QuickScreenshotHelper.isUniformPureBlackSample(intArrayOf(0xFF000000.toInt(), 0xFF010000.toInt())))
        assertFalse(QuickScreenshotHelper.isUniformPureBlackSample(intArrayOf()))
    }
}
