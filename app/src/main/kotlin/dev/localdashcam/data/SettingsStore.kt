package dev.localdashcam.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.localdashcam.core.impact.ImpactThresholds
import dev.localdashcam.core.model.Resolution
import dev.localdashcam.core.model.VideoCodec
import dev.localdashcam.core.model.VideoProfile
import dev.localdashcam.core.storage.StorageConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * NORMAL: pantalla encendida con brillo normal. DIM: encendida pero atenuada al mínimo.
 * SYSTEM: no se fuerza nada; la pantalla se apaga sola y la grabación sigue.
 */
enum class ScreenMode(val label: String) {
    NORMAL("Encendida"),
    DIM("Atenuada al mínimo"),
    SYSTEM("Se apaga sola (según el sistema)"),
}

data class Settings(
    val resolution: Resolution = Resolution.FHD,
    val codec: VideoCodec = VideoCodec.H264,
    /** 0 = automático (bitrate por defecto del dispositivo para esa calidad). */
    val bitrateMbps: Int = 0,
    val recordAudio: Boolean = true,
    val storageQuotaGb: Int = 32,
    val overlayEnabled: Boolean = true,
    val autoStartOnOpen: Boolean = true,
    val screenMode: ScreenMode = ScreenMode.NORMAL,
    val impactG: Float = 2.5f,
    val brakeG: Float = 0.6f,
    val brakeSustainMs: Int = 300,
    val brakeMinSpeedDropKmh: Float = 10f,
) {
    val videoProfile: VideoProfile get() = VideoProfile(resolution, 30)

    val storageConfig: StorageConfig
        get() = StorageConfig(quotaBytes = storageQuotaGb.toLong() * StorageConfig.GB)

    val impactThresholds: ImpactThresholds
        get() = ImpactThresholds(
            impactG = impactG.toDouble(),
            brakeG = brakeG.toDouble(),
            brakeSustainMs = brakeSustainMs.toLong(),
            brakeMinSpeedDropKmh = brakeMinSpeedDropKmh.toDouble(),
        )
}

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Ajustes del usuario (clave-valor) con DataStore. */
class SettingsStore(private val context: Context) {

    private object Keys {
        val resolution = stringPreferencesKey("resolution")
        val codec = stringPreferencesKey("codec")
        val bitrateMbps = intPreferencesKey("bitrate_mbps")
        val recordAudio = booleanPreferencesKey("record_audio")
        val storageQuotaGb = intPreferencesKey("storage_quota_gb")
        val overlayEnabled = booleanPreferencesKey("overlay_enabled")
        val autoStartOnOpen = booleanPreferencesKey("auto_start_on_open")
        val screenMode = stringPreferencesKey("screen_mode")
        val impactG = floatPreferencesKey("impact_g")
        val brakeG = floatPreferencesKey("brake_g")
        val brakeSustainMs = intPreferencesKey("brake_sustain_ms")
        val brakeMinSpeedDropKmh = floatPreferencesKey("brake_min_speed_drop_kmh")
        val wasRecording = booleanPreferencesKey("was_recording")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { prefs ->
            val s = transform(prefs.toSettings())
            prefs[Keys.resolution] = s.resolution.name
            prefs[Keys.codec] = s.codec.name
            prefs[Keys.bitrateMbps] = s.bitrateMbps
            prefs[Keys.recordAudio] = s.recordAudio
            prefs[Keys.storageQuotaGb] = s.storageQuotaGb
            prefs[Keys.overlayEnabled] = s.overlayEnabled
            prefs[Keys.autoStartOnOpen] = s.autoStartOnOpen
            prefs[Keys.screenMode] = s.screenMode.name
            prefs[Keys.impactG] = s.impactG
            prefs[Keys.brakeG] = s.brakeG
            prefs[Keys.brakeSustainMs] = s.brakeSustainMs
            prefs[Keys.brakeMinSpeedDropKmh] = s.brakeMinSpeedDropKmh
        }
    }

    /** Recuerda si se estaba grabando, para reanudar si el sistema mata el servicio. */
    val wasRecording: Flow<Boolean> = context.dataStore.data.map { it[Keys.wasRecording] ?: false }

    suspend fun setWasRecording(value: Boolean) {
        context.dataStore.edit { it[Keys.wasRecording] = value }
    }

    private fun Preferences.toSettings(): Settings {
        val d = Settings()
        return Settings(
            resolution = enumOr(this[Keys.resolution], d.resolution),
            codec = enumOr(this[Keys.codec], d.codec),
            bitrateMbps = this[Keys.bitrateMbps] ?: d.bitrateMbps,
            recordAudio = this[Keys.recordAudio] ?: d.recordAudio,
            storageQuotaGb = this[Keys.storageQuotaGb] ?: d.storageQuotaGb,
            overlayEnabled = this[Keys.overlayEnabled] ?: d.overlayEnabled,
            autoStartOnOpen = this[Keys.autoStartOnOpen] ?: d.autoStartOnOpen,
            screenMode = enumOr(this[Keys.screenMode], d.screenMode),
            impactG = this[Keys.impactG] ?: d.impactG,
            brakeG = this[Keys.brakeG] ?: d.brakeG,
            brakeSustainMs = this[Keys.brakeSustainMs] ?: d.brakeSustainMs,
            brakeMinSpeedDropKmh = this[Keys.brakeMinSpeedDropKmh] ?: d.brakeMinSpeedDropKmh,
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default
}
