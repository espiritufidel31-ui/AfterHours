package app.afterhours.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.afterhoursSettings by preferencesDataStore("afterhours_settings")
data class UserSettings(
    val theme: String = "Minimalist", val accent: Long = 0, val effects: Boolean = true,
    val intensity: Float = .45f, val compact: Boolean = false, val amoled: Boolean = false,
    val monochrome: Boolean = false, val wifiOnly: Boolean = true, val offlineOnly: Boolean = false,
    val haptics: Boolean = true, val jamendoId: String = "", val musicBrainzContact: String = "",
    val quality: String = "mp31", val showcase: Boolean = true, val cacheLimitMb:Long=512,
    val personalYoutubeCache:Boolean=true,
    val randomGlitches:Boolean=true, val glitchFrequencyMilliHz:Long=370,
    val glitchDurationMs:Long=325, val glitchRandomnessPercent:Int=100,
    val glitchIntensity:Float=.45f, val reducedMotion:Boolean=false,
    val smartAutoplay:Boolean=true, val smartPlayMode:String="Adventurous",
    val avoidRecentlyPlayed:Boolean=true, val avoidUnsolicitedVariants:Boolean=true,
    val lyricsOffsetMs:Long=0, val partySyncOffsetMs:Long=0, val partyAutoplay:Boolean=false,
    val visualizerMode:String="Circle RGB"
)
class SettingsStore(context: Context) {
    private val store = context.afterhoursSettings
    val flow = store.data.map { p -> UserSettings(
        theme=p[stringPreferencesKey("theme")] ?: "Minimalist", accent=p[longPreferencesKey("accent")] ?: 0,
        effects=p[booleanPreferencesKey("effects")] ?: true, intensity=p[floatPreferencesKey("intensity")] ?: .45f,
        compact=p[booleanPreferencesKey("compact")] ?: false, amoled=p[booleanPreferencesKey("amoled")] ?: false,
        monochrome=p[booleanPreferencesKey("monochrome")] ?: false, wifiOnly=p[booleanPreferencesKey("wifiOnly")] ?: true,
        offlineOnly=p[booleanPreferencesKey("offlineOnly")] ?: false, haptics=p[booleanPreferencesKey("haptics")] ?: true,
        jamendoId=p[stringPreferencesKey("jamendoId")] ?: "", musicBrainzContact=p[stringPreferencesKey("musicBrainzContact")] ?: "",
        quality=p[stringPreferencesKey("quality")] ?: "mp31", showcase=p[booleanPreferencesKey("showcase")] ?: true,
        cacheLimitMb=(p[longPreferencesKey("cacheLimitMb")] ?: 512).coerceIn(128,2048),
        personalYoutubeCache=p[booleanPreferencesKey("personalYoutubeCache")] ?: true,
        randomGlitches=p[booleanPreferencesKey("randomGlitches")] ?: true,
        glitchFrequencyMilliHz=(p[longPreferencesKey("glitchFrequencyMilliHz")] ?: 370L).coerceIn(0L,1500L),
        glitchDurationMs=(p[longPreferencesKey("glitchDurationMs")] ?: 325L).coerceIn(80L,1500L),
        glitchRandomnessPercent=((p[longPreferencesKey("glitchRandomnessPercent")] ?: 100L).coerceIn(0L,100L)).toInt(),
        glitchIntensity=(p[floatPreferencesKey("glitchIntensity")] ?: .45f).coerceIn(0f,1f),
        reducedMotion=p[booleanPreferencesKey("reducedMotion")] ?: false,
        smartAutoplay=p[booleanPreferencesKey("smartAutoplay")] ?: true,
        smartPlayMode=p[stringPreferencesKey("smartPlayMode")]?.takeIf { it in setOf("Adventurous","Stay close") } ?: "Adventurous",
        avoidRecentlyPlayed=p[booleanPreferencesKey("avoidRecentlyPlayed")] ?: true,
        avoidUnsolicitedVariants=p[booleanPreferencesKey("avoidUnsolicitedVariants")] ?: true,
        lyricsOffsetMs=(p[longPreferencesKey("lyricsOffsetMs")] ?: 0L).coerceIn(-5000L,5000L),
        partySyncOffsetMs=(p[longPreferencesKey("partySyncOffsetMs")] ?: 0L).coerceIn(-500L,500L),
        partyAutoplay=p[booleanPreferencesKey("partyAutoplay")] ?: false,
        visualizerMode=p[stringPreferencesKey("visualizerMode")]?.takeIf { it in setOf("Circle RGB","Aurora","Bars","Wave") } ?: "Circle RGB"
    ) }
    suspend fun set(key: String, value: Boolean) { store.edit { it[booleanPreferencesKey(key)] = value } }
    suspend fun set(key: String, value: String) { store.edit { it[stringPreferencesKey(key)] = value } }
    suspend fun set(key: String, value: Float) { store.edit { it[floatPreferencesKey(key)] = value.coerceIn(0f,1f) } }
    suspend fun set(key: String, value: Long) {
        val bounded=when(key) {
            "glitchFrequencyMilliHz" -> value.coerceIn(0L,1500L)
            "glitchDurationMs" -> value.coerceIn(80L,1500L)
            "glitchRandomnessPercent" -> value.coerceIn(0L,100L)
            "lyricsOffsetMs" -> value.coerceIn(-5000L,5000L)
            "partySyncOffsetMs" -> value.coerceIn(-500L,500L)
            else -> value
        }
        store.edit { it[longPreferencesKey(key)] = bounded }
    }
}
