package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.split.FloatingAppItem
import com.example.split.SplitAppPair
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.studioDataStore by preferencesDataStore(name = "action_bubble_prefs")

data class StudioSettings(
    val bubbleEnabled: Boolean = true,
    val globalOverlayEnabled: Boolean = false,
    val notificationFreeEdgeMode: Boolean = true,
    val vaultLockEnabled: Boolean = false,
    val bubbleActions: List<String> = listOf(
        "SCREENSHOT",
        "SCREEN_RECORD",
        "VOICE_MEMO",
        "SCREEN_SPLIT",
        "CLIPBOARD",
        "IMAGE_PDF",
        "MEASURE_MATE",
        "QUICK_NOTE"
    ),
    val edgeSide: String = "LEFT", // LEFT or RIGHT
    val edgeYFraction: Float = 0.42f,
    val edgePanelOpacity: Float = 0.90f, // 0.10f..1.0f
    val edgeHandleWidthDp: Float = 5f, // 3f..10f
    val edgeHandleHeightDp: Float = 56f, // 36f..96f
    val edgeHandleColorHex: String = "AURORA", // AURORA or #RRGGBB
    val edgePanelDisplayMode: String = "FULL", // FULL, COMPACT, ICON_ONLY
    val themeMode: String = "DARK", // DARK, LIGHT, SYSTEM
    val accentHex: String = "#00E5C3",
    val displayFontKey: String = "space_grotesk",
    val splitPairs: List<SplitAppPair> = emptyList(),
    val floatingApps: List<FloatingAppItem> = emptyList()
)

class StudioPreferences(private val context: Context) {
    private object Keys {
        val BUBBLE_ENABLED = booleanPreferencesKey("bubble_enabled")
        val GLOBAL_OVERLAY_ENABLED = booleanPreferencesKey("global_overlay_enabled")
        val NOTIFICATION_FREE_EDGE_MODE = booleanPreferencesKey("notification_free_edge_mode")
        val VAULT_LOCK_ENABLED = booleanPreferencesKey("vault_lock_enabled")
        val BUBBLE_ACTIONS = stringPreferencesKey("bubble_actions")
        val EDGE_SIDE = stringPreferencesKey("edge_side")
        val EDGE_Y_FRACTION = floatPreferencesKey("edge_y_fraction")
        val EDGE_PANEL_OPACITY = floatPreferencesKey("edge_panel_opacity")
        val EDGE_HANDLE_WIDTH_DP = floatPreferencesKey("edge_handle_width_dp")
        val EDGE_HANDLE_HEIGHT_DP = floatPreferencesKey("edge_handle_height_dp")
        val EDGE_HANDLE_COLOR_HEX = stringPreferencesKey("edge_handle_color_hex")
        val EDGE_PANEL_DISPLAY_MODE = stringPreferencesKey("edge_panel_display_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_HEX = stringPreferencesKey("accent_hex")
        val DISPLAY_FONT_KEY = stringPreferencesKey("display_font_key")
        val SPLIT_PAIRS = stringPreferencesKey("split_pairs")
        val FLOATING_APPS = stringPreferencesKey("floating_apps")
    }

    private fun normalizeDisplayMode(raw: String?): String = when (raw) {
        "COMPACT" -> "COMPACT"
        "ICON_ONLY" -> "ICON_ONLY"
        else -> "FULL"
    }

    val settingsFlow: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        val defaultActions = "SCREENSHOT,SCREEN_RECORD,VOICE_MEMO,SCREEN_SPLIT,CLIPBOARD,IMAGE_PDF,MEASURE_MATE,QUICK_NOTE"
        val actionsRaw = prefs[Keys.BUBBLE_ACTIONS] ?: defaultActions
        val splitPairsRaw = prefs[Keys.SPLIT_PAIRS] ?: ""
        val floatingAppsRaw = prefs[Keys.FLOATING_APPS] ?: ""
        StudioSettings(
            bubbleEnabled = prefs[Keys.BUBBLE_ENABLED] ?: true,
            globalOverlayEnabled = prefs[Keys.GLOBAL_OVERLAY_ENABLED] ?: false,
            notificationFreeEdgeMode = prefs[Keys.NOTIFICATION_FREE_EDGE_MODE] ?: true,
            vaultLockEnabled = prefs[Keys.VAULT_LOCK_ENABLED] ?: false,
            bubbleActions = actionsRaw.split(",").filter { it.isNotBlank() },
            edgeSide = prefs[Keys.EDGE_SIDE] ?: "LEFT",
            edgeYFraction = (prefs[Keys.EDGE_Y_FRACTION] ?: 0.42f).coerceIn(0.12f, 0.82f),
            edgePanelOpacity = (prefs[Keys.EDGE_PANEL_OPACITY] ?: 0.90f).coerceIn(0.10f, 1.0f),
            edgeHandleWidthDp = (prefs[Keys.EDGE_HANDLE_WIDTH_DP] ?: 5f).coerceIn(3f, 10f),
            edgeHandleHeightDp = (prefs[Keys.EDGE_HANDLE_HEIGHT_DP] ?: 56f).coerceIn(36f, 96f),
            edgeHandleColorHex = prefs[Keys.EDGE_HANDLE_COLOR_HEX] ?: "AURORA",
            edgePanelDisplayMode = normalizeDisplayMode(prefs[Keys.EDGE_PANEL_DISPLAY_MODE]),
            themeMode = prefs[Keys.THEME_MODE] ?: "DARK",
            accentHex = prefs[Keys.ACCENT_HEX] ?: "#00E5C3",
            displayFontKey = prefs[Keys.DISPLAY_FONT_KEY] ?: "space_grotesk",
            splitPairs = decodeSplitPairs(splitPairsRaw),
            floatingApps = decodeFloatingApps(floatingAppsRaw)
        )
    }

    suspend fun setBubbleEnabled(enabled: Boolean) {
        withContext(NonCancellable) {
            context.studioDataStore.edit { it[Keys.BUBBLE_ENABLED] = enabled }
        }
    }

    suspend fun setGlobalOverlayEnabled(enabled: Boolean) {
        withContext(NonCancellable) {
            context.studioDataStore.edit { it[Keys.GLOBAL_OVERLAY_ENABLED] = enabled }
        }
    }

    suspend fun setNotificationFreeEdgeMode(enabled: Boolean) {
        withContext(NonCancellable) {
            context.studioDataStore.edit { it[Keys.NOTIFICATION_FREE_EDGE_MODE] = enabled }
        }
    }

    suspend fun setVaultLockEnabled(enabled: Boolean) {
        withContext(NonCancellable) {
            context.studioDataStore.edit { it[Keys.VAULT_LOCK_ENABLED] = enabled }
        }
    }

    suspend fun setBubbleActions(actions: List<String>) {
        withContext(NonCancellable) {
            context.studioDataStore.edit {
                it[Keys.BUBBLE_ACTIONS] = actions.joinToString(",")
            }
        }
    }

    suspend fun setEdgePosition(side: String, yFraction: Float) {
        withContext(NonCancellable) {
            context.studioDataStore.edit {
                it[Keys.EDGE_SIDE] = side
                it[Keys.EDGE_Y_FRACTION] = yFraction.coerceIn(0.12f, 0.82f)
            }
        }
    }

    suspend fun setEdgePanelOpacity(opacity: Float) {
        withContext(NonCancellable) {
            context.studioDataStore.edit {
                it[Keys.EDGE_PANEL_OPACITY] = opacity.coerceIn(0.10f, 1.0f)
            }
        }
    }

    suspend fun setEdgeHandleSize(widthDp: Float, heightDp: Float) {
        withContext(NonCancellable) {
            context.studioDataStore.edit {
                it[Keys.EDGE_HANDLE_WIDTH_DP] = widthDp.coerceIn(3f, 10f)
                it[Keys.EDGE_HANDLE_HEIGHT_DP] = heightDp.coerceIn(36f, 96f)
            }
        }
    }

    suspend fun setEdgeHandleColor(colorHex: String) {
        withContext(NonCancellable) {
            context.studioDataStore.edit {
                it[Keys.EDGE_HANDLE_COLOR_HEX] = colorHex.ifBlank { "AURORA" }
            }
        }
    }

    suspend fun setEdgePanelDisplayMode(mode: String) {
        val safeMode = normalizeDisplayMode(mode)
        withContext(NonCancellable) {
            context.studioDataStore.edit {
                it[Keys.EDGE_PANEL_DISPLAY_MODE] = safeMode
            }
        }
    }

    suspend fun setThemeMode(mode: String) {
        withContext(NonCancellable) {
            context.studioDataStore.edit { it[Keys.THEME_MODE] = mode }
        }
    }

    suspend fun setAccentAndFont(accentHex: String, fontKey: String) {
        withContext(NonCancellable) {
            context.studioDataStore.edit {
                it[Keys.ACCENT_HEX] = accentHex
                it[Keys.DISPLAY_FONT_KEY] = fontKey
            }
        }
    }

    suspend fun saveSplitPair(pair: SplitAppPair) {
        context.studioDataStore.edit { prefs ->
            val current = decodeSplitPairs(prefs[Keys.SPLIT_PAIRS] ?: "").toMutableList()
            current.removeAll { it.id == pair.id }
            current.add(0, pair)
            prefs[Keys.SPLIT_PAIRS] = encodeSplitPairs(current)
        }
    }

    suspend fun deleteSplitPair(pairId: String) {
        context.studioDataStore.edit { prefs ->
            val current = decodeSplitPairs(prefs[Keys.SPLIT_PAIRS] ?: "").filterNot { it.id == pairId }
            prefs[Keys.SPLIT_PAIRS] = encodeSplitPairs(current)
        }
    }

    suspend fun saveFloatingApp(item: FloatingAppItem) {
        context.studioDataStore.edit { prefs ->
            val current = decodeFloatingApps(prefs[Keys.FLOATING_APPS] ?: "").toMutableList()
            current.removeAll { it.packageName == item.packageName }
            current.add(0, item)
            prefs[Keys.FLOATING_APPS] = encodeFloatingApps(current.take(8))
        }
    }

    suspend fun deleteFloatingApp(packageName: String) {
        context.studioDataStore.edit { prefs ->
            val current = decodeFloatingApps(prefs[Keys.FLOATING_APPS] ?: "").filterNot { it.packageName == packageName }
            prefs[Keys.FLOATING_APPS] = encodeFloatingApps(current)
        }
    }

    private fun encodeSplitPairs(pairs: List<SplitAppPair>): String {
        return pairs.joinToString("\n") { p ->
            listOf(
                p.id,
                p.name.replace("|", " ").replace("\n", " "),
                p.primaryPackage,
                p.primaryLabel.replace("|", " ").replace("\n", " "),
                p.secondaryPackage,
                p.secondaryLabel.replace("|", " ").replace("\n", " ")
            ).joinToString("|")
        }
    }

    private fun decodeSplitPairs(raw: String): List<SplitAppPair> {
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size >= 6) {
                SplitAppPair(
                    id = parts[0],
                    name = parts[1],
                    primaryPackage = parts[2],
                    primaryLabel = parts[3],
                    secondaryPackage = parts[4],
                    secondaryLabel = parts[5]
                )
            } else null
        }
    }

    private fun encodeFloatingApps(items: List<FloatingAppItem>): String {
        return items.joinToString("\n") { item ->
            listOf(
                item.packageName,
                item.label.replace("|", " ").replace("\n", " "),
                item.sizePreset
            ).joinToString("|")
        }
    }

    private fun decodeFloatingApps(raw: String): List<FloatingAppItem> {
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size >= 3) {
                FloatingAppItem(
                    packageName = parts[0],
                    label = parts[1],
                    sizePreset = parts[2]
                )
            } else null
        }
    }
}
