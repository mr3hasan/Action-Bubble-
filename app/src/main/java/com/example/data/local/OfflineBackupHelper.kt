package com.example.data.local

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupExportResult(
    val filePath: String,
    val recordCount: Int,
    val fileSizeBytes: Long
)

object OfflineBackupHelper {

    suspend fun exportToZipUri(
        context: Context,
        targetUri: Uri?,
        db: AppDatabase
    ): BackupExportResult? = withContext(Dispatchers.IO) {
        runCatching {
            val notes = db.knowledgeNoteDao().observeAll().first()
            val clips = db.clipboardPinDao().observeAll().first()
            val routines = db.routineDao().observeRoutines().first()
            val patterns = db.patternPresetDao().observeAll().first()
            val reminders = db.reminderCapsuleDao().observeAll().first()
            val workflows = db.miniWorkflowDao().observeAll().first()
            val colorPresets = db.colorFontPresetDao().observeAll().first()

            val root = JSONObject().apply {
                put("version", 1)
                put("exportedAt", System.currentTimeMillis())

                put("notes", JSONArray().apply {
                    notes.forEach { n ->
                        put(JSONObject().apply {
                            put("title", n.title)
                            put("content", n.content)
                            put("folder", n.folder)
                            put("tagsCsv", n.tagsCsv)
                            put("linkedAssetName", n.linkedAssetName)
                            put("linkedHex", n.linkedHex)
                            put("isPinned", n.isPinned)
                            put("createdAt", n.createdAt)
                            put("updatedAt", n.updatedAt)
                        })
                    }
                })

                put("clipboardPins", JSONArray().apply {
                    clips.forEach { c ->
                        put(JSONObject().apply {
                            put("label", c.label)
                            put("content", c.content)
                            put("category", c.category)
                            put("isPinned", c.isPinned)
                            put("createdAt", c.createdAt)
                        })
                    }
                })

                put("routines", JSONArray().apply {
                    routines.forEach { r ->
                        put(JSONObject().apply {
                            put("title", r.title)
                            put("category", r.category)
                            put("targetMinutes", r.targetMinutes)
                            put("scheduledHour", r.scheduledHour)
                            put("scheduledMinute", r.scheduledMinute)
                            put("colorHex", r.colorHex)
                        })
                    }
                })

                put("patterns", JSONArray().apply {
                    patterns.forEach { p ->
                        put(JSONObject().apply {
                            put("name", p.name)
                            put("patternType", p.patternType)
                            put("primaryHex", p.primaryHex)
                            put("secondaryHex", p.secondaryHex)
                            put("backgroundHex", p.backgroundHex)
                            put("density", p.density.toDouble())
                            put("rotationDeg", p.rotationDeg.toDouble())
                            put("strokeWidthDp", p.strokeWidthDp.toDouble())
                            put("cornerRadiusDp", p.cornerRadiusDp.toDouble())
                            put("isFavorite", p.isFavorite)
                        })
                    }
                })

                put("reminders", JSONArray().apply {
                    reminders.forEach { rem ->
                        put(JSONObject().apply {
                            put("title", rem.title)
                            put("body", rem.body)
                            put("type", rem.type)
                            put("triggerAtMillis", rem.triggerAtMillis)
                            put("isCompleted", rem.isCompleted)
                            put("isUnlocked", rem.isUnlocked)
                            put("repeatDaily", rem.repeatDaily)
                            put("tag", rem.tag)
                        })
                    }
                })

                put("workflows", JSONArray().apply {
                    workflows.forEach { w ->
                        put(JSONObject().apply {
                            put("name", w.name)
                            put("description", w.description)
                            put("iconKey", w.iconKey)
                            put("accentHex", w.accentHex)
                            put("stepsCsv", w.stepsCsv)
                            put("isPinnedToBubble", w.isPinnedToBubble)
                        })
                    }
                })

                put("colorPresets", JSONArray().apply {
                    colorPresets.forEach { cp ->
                        put(JSONObject().apply {
                            put("name", cp.name)
                            put("primaryHex", cp.primaryHex)
                            put("secondaryHex", cp.secondaryHex)
                            put("backgroundHex", cp.backgroundHex)
                            put("surfaceHex", cp.surfaceHex)
                            put("displayFontKey", cp.displayFontKey)
                            put("bodyFontKey", cp.bodyFontKey)
                            put("sampleText", cp.sampleText)
                        })
                    }
                })
            }

            val payloadBytes = root.toString(2).toByteArray(Charsets.UTF_8)
            val totalRecords = notes.size + clips.size + routines.size +
                patterns.size + reminders.size + workflows.size + colorPresets.size

            val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
            val localFile = File(backupDir, "action_bubble_backup_${System.currentTimeMillis()}.zip")

            ZipOutputStream(BufferedOutputStream(FileOutputStream(localFile))).use { zos ->
                zos.putNextEntry(ZipEntry("action_bubble_data.json"))
                zos.write(payloadBytes)
                zos.closeEntry()
            }

            if (targetUri != null) {
                context.contentResolver.openOutputStream(targetUri)?.use { os ->
                    localFile.inputStream().use { input -> input.copyTo(os) }
                }
            }

            BackupExportResult(
                filePath = localFile.absolutePath,
                recordCount = totalRecords,
                fileSizeBytes = localFile.length()
            )
        }.getOrNull()
    }

    suspend fun restoreFromZipUri(
        context: Context,
        sourceUri: Uri,
        db: AppDatabase
    ): Int = withContext(Dispatchers.IO) {
        runCatching {
            var jsonString: String? = null
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                ZipInputStream(BufferedInputStream(stream)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "action_bubble_data.json" || entry.name.endsWith(".json")) {
                            val buffer = ByteArrayOutputStream()
                            val data = ByteArray(4096)
                            var read = zis.read(data)
                            while (read != -1) {
                                buffer.write(data, 0, read)
                                read = zis.read(data)
                            }
                            jsonString = buffer.toString(Charsets.UTF_8.name())
                            break
                        }
                        entry = zis.nextEntry
                    }
                }
            }

            val raw = jsonString ?: return@withContext 0
            val root = JSONObject(raw)
            var restoredCount = 0

            val existingNotes = db.knowledgeNoteDao().observeAll().first().map { it.title to it.content }.toSet()
            root.optJSONArray("notes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val title = o.optString("title")
                    val content = o.optString("content")
                    if ((title to content) !in existingNotes) {
                        db.knowledgeNoteDao().insert(
                            KnowledgeNoteEntity(
                                title = title,
                                content = content,
                                folder = o.optString("folder", "Ideas"),
                                tagsCsv = o.optString("tagsCsv", ""),
                                linkedAssetName = o.optString("linkedAssetName", ""),
                                linkedHex = o.optString("linkedHex", ""),
                                isPinned = o.optBoolean("isPinned", false),
                                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                        restoredCount++
                    }
                }
            }

            val existingClips = db.clipboardPinDao().observeAll().first().map { it.content }.toSet()
            root.optJSONArray("clipboardPins")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val content = o.optString("content")
                    if (content.isNotBlank() && content !in existingClips) {
                        db.clipboardPinDao().insert(
                            ClipboardPinEntity(
                                label = o.optString("label", "Clip"),
                                content = content,
                                category = o.optString("category", "Text"),
                                isPinned = o.optBoolean("isPinned", true),
                                createdAt = o.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                        restoredCount++
                    }
                }
            }

            val existingRoutines = db.routineDao().observeRoutines().first().map { it.title }.toSet()
            root.optJSONArray("routines")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val title = o.optString("title")
                    if (title.isNotBlank() && title !in existingRoutines) {
                        db.routineDao().insertRoutine(
                            RoutineItemEntity(
                                title = title,
                                category = o.optString("category", "Focus"),
                                targetMinutes = o.optInt("targetMinutes", 25),
                                scheduledHour = o.optInt("scheduledHour", 8),
                                scheduledMinute = o.optInt("scheduledMinute", 0),
                                colorHex = o.optString("colorHex", "#00E5C3")
                            )
                        )
                        restoredCount++
                    }
                }
            }

            val existingPatterns = db.patternPresetDao().observeAll().first().map { it.name }.toSet()
            root.optJSONArray("patterns")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.optString("name")
                    if (name.isNotBlank() && name !in existingPatterns) {
                        db.patternPresetDao().insert(
                            PatternPresetEntity(
                                name = name,
                                patternType = o.optString("patternType", "DIAMOND"),
                                primaryHex = o.optString("primaryHex", "#00E5C3"),
                                secondaryHex = o.optString("secondaryHex", "#7C6BFF"),
                                backgroundHex = o.optString("backgroundHex", "#0D1017"),
                                density = o.optDouble("density", 8.0).toFloat(),
                                rotationDeg = o.optDouble("rotationDeg", 0.0).toFloat(),
                                strokeWidthDp = o.optDouble("strokeWidthDp", 2.5).toFloat(),
                                cornerRadiusDp = o.optDouble("cornerRadiusDp", 6.0).toFloat(),
                                isFavorite = o.optBoolean("isFavorite", false)
                            )
                        )
                        restoredCount++
                    }
                }
            }

            restoredCount
        }.getOrDefault(0)
    }
}
