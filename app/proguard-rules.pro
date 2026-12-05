# Keep Android components declared in AndroidManifest.xml
-keep public class com.example.MainActivity
-keep public class com.example.overlay.EdgePanelOverlayService
-keep public class com.example.overlay.ActionBubbleAccessibilityService
-keep public class com.example.tile.ActionBubbleTileService
-keep public class com.example.notifications.ReminderReceiver
-keep public class com.example.notifications.BootCompletedReceiver
-keep public class com.example.widget.ActionBubbleWidgetProvider

# Keep Room Database & Entity/DAO models
-keep class * extends androidx.room.RoomDatabase
-keep class com.example.data.local.AppDatabase* { *; }
-keep @androidx.room.Entity class com.example.data.local.** { *; }
-keep @androidx.room.Dao interface com.example.data.local.** { *; }
-keep @androidx.annotation.Keep class * { *; }

# Keep Google ML Kit OCR classes cleanly under R8
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
