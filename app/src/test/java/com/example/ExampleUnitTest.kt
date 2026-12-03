package com.example

import com.example.data.local.OfflineMediaHelper
import com.example.ui.components.routeForStep
import com.example.ui.components.stepDisplayName
import com.example.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals("Launch Screen Split Workspace", stepDisplayName("OPEN_SCREEN_SPLIT"))
        assertEquals("Open Clipboard Pinboard", stepDisplayName("OPEN_CLIPBOARD"))
        assertEquals("Open Image to PDF", stepDisplayName("OPEN_IMAGE_PDF"))
    }
}
