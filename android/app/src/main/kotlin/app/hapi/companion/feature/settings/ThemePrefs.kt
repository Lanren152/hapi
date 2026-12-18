package app.hapi.companion.feature.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import app.hapi.companion.ui.theme.HapiPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Theme choice (web `ThemeMode` twin). 「OLED 纯黑」2026-10-09 已删（曹大人：
 * 没有必要）——旧存储值 `oled` 迁到 [DARK]，不留悬空枚举。
 */
enum class ThemeMode(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        /** Unknown/corrupt stored values degrade to [SYSTEM]；旧 `oled` → [DARK]。 */
        fun fromStorageKey(raw: String?): ThemeMode = when (raw) {
            "oled" -> DARK
            else -> entries.firstOrNull { it.storageKey == raw } ?: SYSTEM
        }
    }
}

/** 夜间星光与烛光（V2.1）：仅夜间深色、深色模式常驻、关闭。 */
enum class NightGlowMode(val storageKey: String) {
    NIGHT_DARK("night_dark"),
    DARK_ALWAYS("dark_always"),
    OFF("off");

    companion object {
        fun fromStorageKey(raw: String?): NightGlowMode =
            entries.firstOrNull { it.storageKey == raw } ?: NIGHT_DARK
    }
}

/** The persisted appearance choice: 明暗 + 配色家族，默认跟随系统 + 石墨。 */
data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val palette: HapiPalette = HapiPalette.GRAPHITE,
    /** 背景流动（灯位漂移）；关掉只剩呼吸。 */
    val ambientMotion: Boolean = true,
    /** 夜间星光与烛光（V2.1）。 */
    val nightGlow: NightGlowMode = NightGlowMode.NIGHT_DARK,
    /**
     * 天光时刻覆盖（0–24 的小时数，null = 跟随系统时钟）。
     * V3 起正式迁入「外观 → 琉璃气氛」，支持随时间 / 四时段快捷预览 / 分钟滑块。
     */
    val debugDayHour: Float? = null,
    /** V3 夜空五通道独立开关（琉璃深色夜幕生效，默认全开）。 */
    val skyStarsEnabled: Boolean = true,
    val skyDipperEnabled: Boolean = true,
    val skyNebulaEnabled: Boolean = true,
    val skyMeteorEnabled: Boolean = true,
    val skyCandleEnabled: Boolean = true,
)

/**
 * Appearance persistence over the app-wide `hapi_prefs` DataStore. Read at
 * `MainActivity.setContent` to drive `HapiTheme`, written by the settings
 * screen; unreadable prefs degrade to defaults (roster storage precedent).
 */
class ThemePrefs(private val dataStore: DataStore<Preferences>) {

    /** Current settings; emits again on every change. */
    val settings: Flow<ThemeSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            ThemeSettings(
                mode = ThemeMode.fromStorageKey(prefs[MODE_KEY]),
                palette = HapiPalette.fromStorageKey(prefs[PALETTE_KEY]),
                ambientMotion = prefs[AMBIENT_MOTION_KEY] ?: true,
                nightGlow = NightGlowMode.fromStorageKey(prefs[NIGHT_GLOW_KEY]),
                debugDayHour = prefs[DEBUG_DAY_HOUR_KEY]?.takeIf { it in 0f..24f },
                skyStarsEnabled = prefs[SKY_STARS_KEY] ?: true,
                skyDipperEnabled = prefs[SKY_DIPPER_KEY] ?: true,
                skyNebulaEnabled = prefs[SKY_NEBULA_KEY] ?: true,
                skyMeteorEnabled = prefs[SKY_METEOR_KEY] ?: true,
                skyCandleEnabled = prefs[SKY_CANDLE_KEY] ?: true,
            )
        }
        .distinctUntilChanged()

    suspend fun setMode(mode: ThemeMode) {
        dataStore.edit { it[MODE_KEY] = mode.storageKey }
    }

    /** 配色家族；曜夜没有浅色版，明暗设置由 UI 忽略（2026-11-11）。 */
    suspend fun setPalette(palette: HapiPalette) {
        dataStore.edit { it[PALETTE_KEY] = palette.storageKey }
    }

    /** 背景流动开关（2026-11-11 晚）：关闭后灯只呼吸不漂移。 */
    suspend fun setAmbientMotion(enabled: Boolean) {
        dataStore.edit { it[AMBIENT_MOTION_KEY] = enabled }
    }

    /** 夜间星光与烛光（V2.1）。 */
    suspend fun setNightGlow(mode: NightGlowMode) {
        dataStore.edit { it[NIGHT_GLOW_KEY] = mode.storageKey }
    }

    /** 天光时刻覆盖：传 null 恢复跟随系统时钟。 */
    suspend fun setDebugDayHour(hour: Float?) {
        dataStore.edit { prefs ->
            if (hour == null) prefs.remove(DEBUG_DAY_HOUR_KEY) else prefs[DEBUG_DAY_HOUR_KEY] = hour
        }
    }

    suspend fun setSkyStarsEnabled(enabled: Boolean) {
        dataStore.edit { it[SKY_STARS_KEY] = enabled }
    }

    suspend fun setSkyDipperEnabled(enabled: Boolean) {
        dataStore.edit { it[SKY_DIPPER_KEY] = enabled }
    }

    suspend fun setSkyNebulaEnabled(enabled: Boolean) {
        dataStore.edit { it[SKY_NEBULA_KEY] = enabled }
    }

    suspend fun setSkyMeteorEnabled(enabled: Boolean) {
        dataStore.edit { it[SKY_METEOR_KEY] = enabled }
    }

    suspend fun setSkyCandleEnabled(enabled: Boolean) {
        dataStore.edit { it[SKY_CANDLE_KEY] = enabled }
    }

    companion object {
        val MODE_KEY: Preferences.Key<String> = stringPreferencesKey("theme_mode")
        val PALETTE_KEY: Preferences.Key<String> = stringPreferencesKey("theme_palette")
        val AMBIENT_MOTION_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("theme_ambient_motion")
        val NIGHT_GLOW_KEY: Preferences.Key<String> = stringPreferencesKey("theme_night_glow")
        val DEBUG_DAY_HOUR_KEY: Preferences.Key<Float> =
            androidx.datastore.preferences.core.floatPreferencesKey("theme_debug_day_hour")
        val SKY_STARS_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("theme_sky_stars")
        val SKY_DIPPER_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("theme_sky_dipper")
        val SKY_NEBULA_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("theme_sky_nebula")
        val SKY_METEOR_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("theme_sky_meteor")
        val SKY_CANDLE_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("theme_sky_candle")
    }
}
