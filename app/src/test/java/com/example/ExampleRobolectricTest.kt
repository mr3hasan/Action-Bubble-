package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.OfflineMediaHelper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Action Bubble", appName)
    }

    @Test
    fun `color family classifier categorizes hex accurately`() {
        assertEquals("Cyan", OfflineMediaHelper.classifyColorFamily("#00E5C3"))
        assertEquals("Red", OfflineMediaHelper.classifyColorFamily("#FF2233"))
        assertEquals("Dark", OfflineMediaHelper.classifyColorFamily("#0D1017"))
    }
}
