package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ConsoleSettings
import com.example.model.ConsoleThemeId
import com.example.model.VirtualPadLayout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.consoleDataStore: DataStore<Preferences> by preferencesDataStore(name = "consoles_prefs")

class ConsolePreferencesRepository(private val context: Context) {

    private object Keys {
        val POTATO_MODE = booleanPreferencesKey("potato_mode_enabled")
        val AUTO_STREAM_POTATO = booleanPreferencesKey("auto_stream_heavy_potato")
        val THEME_ID = stringPreferencesKey("theme_id")
        val DARK_MODE = booleanPreferencesKey("dark_mode_enabled")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val SOUND_VOLUME = floatPreferencesKey("sound_volume")
        val AUTO_LOGIN_PROFILE = stringPreferencesKey("auto_login_profile_id")
        val SPAD_PACKAGE_OVERRIDE = stringPreferencesKey("spad_package_override")
        val AUTO_LAUNCH_LOCAL_SPAD_ON_CAST = booleanPreferencesKey("auto_launch_local_spad_on_cast")
        val SWAPPED_CROSS_CIRCLE = booleanPreferencesKey("swapped_cross_circle")
        val VPAD_VISIBLE = booleanPreferencesKey("vpad_visible")
        val VPAD_OPACITY = floatPreferencesKey("vpad_opacity")
        val VPAD_SCALE = floatPreferencesKey("vpad_scale")
        val VPAD_DPAD_X = floatPreferencesKey("vpad_dpad_x")
        val VPAD_DPAD_Y = floatPreferencesKey("vpad_dpad_y")
        val VPAD_FACE_X = floatPreferencesKey("vpad_face_x")
        val VPAD_FACE_Y = floatPreferencesKey("vpad_face_y")
        val MOUNTED_USB_URIS = stringSetPreferencesKey("mounted_usb_uris")
        val LAST_USB_LABEL = stringPreferencesKey("last_usb_label")
    }

    val settingsFlow: Flow<ConsoleSettings> = context.consoleDataStore.data.map { prefs ->
        val theme = runCatching {
            ConsoleThemeId.valueOf(prefs[Keys.THEME_ID] ?: ConsoleThemeId.FLOW_BLUE.name)
        }.getOrDefault(ConsoleThemeId.FLOW_BLUE)

        ConsoleSettings(
            potatoModeEnabled = prefs[Keys.POTATO_MODE] ?: false,
            autoStreamHeavyInPotato = prefs[Keys.AUTO_STREAM_POTATO] ?: true,
            themeId = theme,
            darkModeEnabled = prefs[Keys.DARK_MODE] ?: true,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            soundVolume = prefs[Keys.SOUND_VOLUME] ?: 0.85f,
            autoLoginProfileId = prefs[Keys.AUTO_LOGIN_PROFILE] ?: "",
            spadPackageOverride = prefs[Keys.SPAD_PACKAGE_OVERRIDE] ?: "",
            autoLaunchLocalSpadOnCast = prefs[Keys.AUTO_LAUNCH_LOCAL_SPAD_ON_CAST] ?: false,
            swappedCrossCircle = prefs[Keys.SWAPPED_CROSS_CIRCLE] ?: false,
            virtualPadLayout = VirtualPadLayout(
                visible = prefs[Keys.VPAD_VISIBLE] ?: false,
                opacity = prefs[Keys.VPAD_OPACITY] ?: 0.72f,
                scale = prefs[Keys.VPAD_SCALE] ?: 1.0f,
                dpadOffsetX = prefs[Keys.VPAD_DPAD_X] ?: 0f,
                dpadOffsetY = prefs[Keys.VPAD_DPAD_Y] ?: 0f,
                faceOffsetX = prefs[Keys.VPAD_FACE_X] ?: 0f,
                faceOffsetY = prefs[Keys.VPAD_FACE_Y] ?: 0f
            ),
            mountedUsbUris = (prefs[Keys.MOUNTED_USB_URIS] ?: emptySet()).toList().sorted(),
            lastUsbVolumeLabel = prefs[Keys.LAST_USB_LABEL] ?: ""
        )
    }

    suspend fun setPotatoMode(enabled: Boolean) {
        context.consoleDataStore.edit { it[Keys.POTATO_MODE] = enabled }
    }

    suspend fun setAutoStreamHeavyInPotato(enabled: Boolean) {
        context.consoleDataStore.edit { it[Keys.AUTO_STREAM_POTATO] = enabled }
    }

    suspend fun setTheme(themeId: ConsoleThemeId) {
        context.consoleDataStore.edit { it[Keys.THEME_ID] = themeId.name }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.consoleDataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.consoleDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setSoundVolume(volume: Float) {
        context.consoleDataStore.edit { it[Keys.SOUND_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setAutoLoginProfile(profileId: String) {
        context.consoleDataStore.edit { it[Keys.AUTO_LOGIN_PROFILE] = profileId }
    }

    suspend fun setSpadPackageOverride(pkg: String) {
        context.consoleDataStore.edit { it[Keys.SPAD_PACKAGE_OVERRIDE] = pkg.trim() }
    }

    suspend fun setAutoLaunchLocalSpadOnCast(enabled: Boolean) {
        context.consoleDataStore.edit { it[Keys.AUTO_LAUNCH_LOCAL_SPAD_ON_CAST] = enabled }
    }

    suspend fun setSwappedCrossCircle(swapped: Boolean) {
        context.consoleDataStore.edit { it[Keys.SWAPPED_CROSS_CIRCLE] = swapped }
    }

    suspend fun saveVirtualPadLayout(layout: VirtualPadLayout) {
        context.consoleDataStore.edit {
            it[Keys.VPAD_VISIBLE] = layout.visible
            it[Keys.VPAD_OPACITY] = layout.opacity.coerceIn(0.25f, 1.0f)
            it[Keys.VPAD_SCALE] = layout.scale.coerceIn(0.65f, 1.45f)
            it[Keys.VPAD_DPAD_X] = layout.dpadOffsetX
            it[Keys.VPAD_DPAD_Y] = layout.dpadOffsetY
            it[Keys.VPAD_FACE_X] = layout.faceOffsetX
            it[Keys.VPAD_FACE_Y] = layout.faceOffsetY
        }
    }

    suspend fun addMountedUsbUri(uriString: String, label: String) {
        context.consoleDataStore.edit { prefs ->
            val current = prefs[Keys.MOUNTED_USB_URIS]?.toMutableSet() ?: mutableSetOf()
            current.add(uriString)
            prefs[Keys.MOUNTED_USB_URIS] = current
            prefs[Keys.LAST_USB_LABEL] = label
        }
    }

    suspend fun clearMountedUsbUris() {
        context.consoleDataStore.edit { prefs ->
            prefs[Keys.MOUNTED_USB_URIS] = emptySet()
            prefs[Keys.LAST_USB_LABEL] = ""
        }
    }
}
