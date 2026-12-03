package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        VisualMemoryEntity::class,
        VoiceMemoEntity::class,
        RoutineItemEntity::class,
        RoutineLogEntity::class,
        PatternPresetEntity::class,
        KnowledgeNoteEntity::class,
        MiniWorkflowEntity::class,
        ReminderCapsuleEntity::class,
        ColorFontPresetEntity::class,
        ClipboardPinEntity::class,
        PdfDocumentEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun visualMemoryDao(): VisualMemoryDao
    abstract fun voiceMemoDao(): VoiceMemoDao
    abstract fun routineDao(): RoutineDao
    abstract fun patternPresetDao(): PatternPresetDao
    abstract fun knowledgeNoteDao(): KnowledgeNoteDao
    abstract fun miniWorkflowDao(): MiniWorkflowDao
    abstract fun reminderCapsuleDao(): ReminderCapsuleDao
    abstract fun colorFontPresetDao(): ColorFontPresetDao
    abstract fun clipboardPinDao(): ClipboardPinDao
    abstract fun pdfDocumentDao(): PdfDocumentDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS clipboard_pins (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        label TEXT NOT NULL,
                        content TEXT NOT NULL,
                        category TEXT NOT NULL,
                        isPinned INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS exported_pdfs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        filePath TEXT NOT NULL,
                        pageCount INTEGER NOT NULL,
                        fileSizeBytes INTEGER NOT NULL,
                        qualityLabel TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE visual_memories ADD COLUMN extractedText TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "action_bubble_offline.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                INSTANCE?.let { seedStarterTemplates(it) }
                            }
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }

        private suspend fun seedStarterTemplates(db: AppDatabase) {
            val routineDao = db.routineDao()
            routineDao.insertRoutine(
                RoutineItemEntity(
                    title = "Morning Deep Focus",
                    category = "Focus",
                    targetMinutes = 45,
                    scheduledHour = 7,
                    scheduledMinute = 30,
                    colorHex = "#00E5C3"
                )
            )
            routineDao.insertRoutine(
                RoutineItemEntity(
                    title = "Creative Sketch & Pattern",
                    category = "Creative",
                    targetMinutes = 30,
                    scheduledHour = 14,
                    scheduledMinute = 0,
                    colorHex = "#7C6BFF"
                )
            )
            routineDao.insertRoutine(
                RoutineItemEntity(
                    title = "Evening Knowledge Review",
                    category = "Learning",
                    targetMinutes = 20,
                    scheduledHour = 21,
                    scheduledMinute = 0,
                    colorHex = "#FFB347"
                )
            )

            db.miniWorkflowDao().insert(
                MiniWorkflowEntity(
                    name = "Quick Capture Flow",
                    description = "Snap or annotate an image, then jot a linked Knowledge Note.",
                    iconKey = "camera",
                    accentHex = "#00E5C3",
                    stepsCsv = "OPEN_VISUAL_MEMORY|OPEN_KNOWLEDGE_BASE",
                    isPinnedToBubble = true
                )
            )
            db.miniWorkflowDao().insert(
                MiniWorkflowEntity(
                    name = "Deep Focus Sprint",
                    description = "Log routine session and launch split workspace with notes.",
                    iconKey = "timer",
                    accentHex = "#7C6BFF",
                    stepsCsv = "LOG_FOCUS_ROUTINE|OPEN_SCREEN_SPLIT",
                    isPinnedToBubble = true
                )
            )
            db.miniWorkflowDao().insert(
                MiniWorkflowEntity(
                    name = "Design Studio Prep",
                    description = "Open Color & Font Lab and jump into Pattern Lab canvas.",
                    iconKey = "palette",
                    accentHex = "#FFB347",
                    stepsCsv = "OPEN_COLOR_FONT_LAB|OPEN_PATTERN_LAB",
                    isPinnedToBubble = false
                )
            )

            db.patternPresetDao().insert(
                PatternPresetEntity(
                    name = "Cyber Lattice",
                    patternType = "DIAMOND",
                    primaryHex = "#00E5C3",
                    secondaryHex = "#7C6BFF",
                    backgroundHex = "#0D1017",
                    density = 8f,
                    rotationDeg = 15f,
                    strokeWidthDp = 2.5f,
                    cornerRadiusDp = 6f,
                    isFavorite = true
                )
            )
            db.patternPresetDao().insert(
                PatternPresetEntity(
                    name = "Amber Ripples",
                    patternType = "WAVES",
                    primaryHex = "#FFB347",
                    secondaryHex = "#FF5C77",
                    backgroundHex = "#151A24",
                    density = 7f,
                    rotationDeg = 0f,
                    strokeWidthDp = 3f,
                    cornerRadiusDp = 12f
                )
            )

            db.knowledgeNoteDao().insert(
                KnowledgeNoteEntity(
                    title = "Action Bubble Offline Guide",
                    content = "Welcome to your 100% offline workbench!\n\n• Drag the floating Action Bubble anywhere on screen and tap to launch quick tools.\n• Use [[Visual Memory]] to import & search screenshots by tags or dominant color.\n• Use [[Screen Split]] for dual-pane multitasking.\n• Seal future thoughts inside [[Time Capsule]].",
                    folder = "Guides",
                    tagsCsv = "offline,guide,workflow",
                    isPinned = true
                )
            )

            db.colorFontPresetDao().insert(
                ColorFontPresetEntity(
                    name = "Darkroom Cyan",
                    primaryHex = "#00E5C3",
                    secondaryHex = "#7C6BFF",
                    backgroundHex = "#0D1017",
                    surfaceHex = "#151A24",
                    displayFontKey = "space_grotesk",
                    bodyFontKey = "plus_jakarta"
                )
            )
            db.colorFontPresetDao().insert(
                ColorFontPresetEntity(
                    name = "Amber Editorial",
                    primaryHex = "#FFB347",
                    secondaryHex = "#FF5C77",
                    backgroundHex = "#14110F",
                    surfaceHex = "#211C18",
                    displayFontKey = "playfair",
                    bodyFontKey = "plus_jakarta"
                )
            )
        }
    }
}
