package com.example.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.ClipboardPinEntity
import com.example.widget.ActionBubbleWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ClipboardSyncResult {
    SYNCED,
    UNCHANGED,
    BLOCKED_OR_EMPTY
}

object ClipboardAutoSync {

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    @Volatile
    private var lastAppWrittenText: String? = null

    @Volatile
    private var lastAppWrittenAtMillis: Long = 0L

    @Volatile
    private var lastSyncedText: String? = null

    fun setPrimaryClip(context: Context, text: String, label: String = "Action Bubble Clip") {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        lastAppWrittenText = text
        lastAppWrittenAtMillis = System.currentTimeMillis()
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun wasRecentlyWrittenByApp(windowMs: Long = 1_200L): Boolean {
        val writtenAt = lastAppWrittenAtMillis
        if (writtenAt <= 0L) return false
        return (System.currentTimeMillis() - writtenAt) < windowMs
    }

    fun syncAsync(context: Context, onSynced: ((Boolean) -> Unit)? = null) {
        val appContext = context.applicationContext
        syncScope.launch {
            val changed = syncFromSystemClipboard(appContext)
            onSynced?.invoke(changed)
        }
    }

    suspend fun syncFromSystemClipboard(context: Context): Boolean {
        return syncFromSystemClipboardDetailed(context) == ClipboardSyncResult.SYNCED
    }

    suspend fun syncFromSystemClipboardDetailed(context: Context): ClipboardSyncResult {
        val appContext = context.applicationContext
        val rawText = runCatching {
            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm?.hasPrimaryClip() != true) return@runCatching null
            val clip = cm.primaryClip ?: return@runCatching null
            if (clip.itemCount <= 0) return@runCatching null
            clip.getItemAt(0)?.coerceToText(appContext)?.toString()
        }.getOrNull()?.trim()

        if (rawText.isNullOrBlank()) return ClipboardSyncResult.BLOCKED_OR_EMPTY

        val now = System.currentTimeMillis()
        if (rawText == lastAppWrittenText && (now - lastAppWrittenAtMillis) < 3_500L) {
            return ClipboardSyncResult.UNCHANGED
        }

        val updated = mutex.withLock {
            val dao = AppDatabase.getInstance(appContext).clipboardPinDao()
            val latest = dao.getLatest()
            if (latest != null && latest.content == rawText && latest.isPinned) {
                lastSyncedText = rawText
                return@withLock false
            }

            val existing = dao.findByContent(rawText)
            if (existing != null) {
                dao.update(
                    existing.copy(
                        isPinned = true,
                        createdAt = now
                    )
                )
            } else {
                dao.insert(
                    ClipboardPinEntity(
                        label = inferLabel(rawText),
                        content = rawText,
                        category = inferCategory(rawText),
                        isPinned = true,
                        createdAt = now
                    )
                )
            }
            lastSyncedText = rawText
            true
        }
        if (updated) {
            ActionBubbleWidgetProvider.refreshAll(appContext)
            return ClipboardSyncResult.SYNCED
        }
        return ClipboardSyncResult.UNCHANGED
    }

    fun inferCategory(content: String): String {
        val trimmed = content.trim()
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> "Link"
            trimmed.contains("@") && trimmed.contains(".") && !trimmed.contains(" ") -> "Contact"
            trimmed.matches(Regex("^\\+?[0-9][0-9\\s\\-()]{6,}$")) -> "Contact"
            trimmed.contains("{") || trimmed.contains(";") || trimmed.contains("=") -> "Snippet"
            else -> "Text"
        }
    }

    fun inferLabel(content: String): String {
        val firstLine = content.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (firstLine.isBlank()) "Clipped Item" else firstLine.take(32)
    }
}
