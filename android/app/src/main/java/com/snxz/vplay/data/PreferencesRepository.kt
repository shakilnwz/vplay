package com.snxz.vplay.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.snxz.vplay.model.DecoderMode
import com.snxz.vplay.model.PlayerMode
import com.snxz.vplay.model.PlayerSettings
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.vplayDataStore: DataStore<Preferences> by preferencesDataStore(name = "vplay_preferences")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val IS_SBS = booleanPreferencesKey("is_sbs")
        val SBS_FORMAT = stringPreferencesKey("sbs_format")
        val INVERT_STEREO = booleanPreferencesKey("invert_stereo")
        val PLAYER_MODE = stringPreferencesKey("player_mode")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val DECODER_MODE = stringPreferencesKey("decoder_mode")
        val SHARPNESS = floatPreferencesKey("sharpness")
        val VIVID_COLOR = booleanPreferencesKey("vivid_color")
        val SAF_TREE_URIS = stringSetPreferencesKey("saf_tree_uris")
        val RESUME_POSITIONS_JSON = stringPreferencesKey("resume_positions_json")
    }

    val settingsFlow: Flow<PlayerSettings> = context.vplayDataStore.data.map { prefs ->
        readPlayerSettings(prefs)
    }

    val safTreeUrisFlow: Flow<Set<String>> = context.vplayDataStore.data.map { prefs ->
        prefs[Keys.SAF_TREE_URIS] ?: emptySet()
    }

    val resumePositionsFlow: Flow<Map<String, Long>> = context.vplayDataStore.data.map { prefs ->
        decodeResumePositions(prefs[Keys.RESUME_POSITIONS_JSON])
    }

    suspend fun updateSettings(transform: (PlayerSettings) -> PlayerSettings) {
        context.vplayDataStore.edit { prefs ->
            val current = readPlayerSettings(prefs)
            val updated = transform(current)
            prefs[Keys.VIEW_MODE] = updated.viewMode.name
            prefs[Keys.IS_SBS] = updated.isSbs
            prefs[Keys.SBS_FORMAT] = updated.sbsFormat.name
            prefs[Keys.INVERT_STEREO] = updated.invertStereo
            prefs[Keys.PLAYER_MODE] = updated.playerMode.name
            prefs[Keys.PLAYBACK_SPEED] = updated.playbackSpeed.coerceIn(0.25f, 2.0f)
            prefs[Keys.SHOW_HIDDEN_FILES] = updated.showHiddenFiles
            prefs[Keys.DECODER_MODE] = updated.decoderMode.name
            prefs[Keys.SHARPNESS] = updated.sharpness.coerceIn(0f, 1f)
            prefs[Keys.VIVID_COLOR] = updated.vividColor
        }
    }

    private fun readPlayerSettings(prefs: Preferences): PlayerSettings {
        val viewMode = prefs[Keys.VIEW_MODE]?.let { name ->
            ViewMode.entries.firstOrNull { it.name == name }
        } ?: ViewMode.VR180

        val sbsFormat = prefs[Keys.SBS_FORMAT]?.let { name ->
            SbsFormat.entries.firstOrNull { it.name == name }
        } ?: SbsFormat.HORIZONTAL

        val playerMode = prefs[Keys.PLAYER_MODE]?.let { name ->
            PlayerMode.entries.firstOrNull { it.name == name }
        } ?: PlayerMode.VR

        val decoderMode = prefs[Keys.DECODER_MODE]?.let { name ->
            DecoderMode.entries.firstOrNull { it.name == name }
        } ?: DecoderMode.AUTO

        return PlayerSettings(
            viewMode = viewMode,
            isSbs = prefs[Keys.IS_SBS] ?: true,
            sbsFormat = sbsFormat,
            invertStereo = prefs[Keys.INVERT_STEREO] ?: false,
            playerMode = playerMode,
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.25f, 2.0f),
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: false,
            decoderMode = decoderMode,
            sharpness = (prefs[Keys.SHARPNESS] ?: 0.35f).coerceIn(0f, 1f),
            vividColor = prefs[Keys.VIVID_COLOR] ?: false
        )
    }

    suspend fun addSafTreeUri(uriString: String) {
        context.vplayDataStore.edit { prefs ->
            val existing = prefs[Keys.SAF_TREE_URIS] ?: emptySet()
            prefs[Keys.SAF_TREE_URIS] = existing + uriString
        }
    }

    suspend fun removeSafTreeUri(uriString: String) {
        context.vplayDataStore.edit { prefs ->
            val existing = prefs[Keys.SAF_TREE_URIS] ?: emptySet()
            prefs[Keys.SAF_TREE_URIS] = existing - uriString
        }
    }

    suspend fun saveResumePosition(uriKey: String, positionMs: Long, durationMs: Long) {
        context.vplayDataStore.edit { prefs ->
            val entries = decodeResumeList(prefs[Keys.RESUME_POSITIONS_JSON]).toMutableList()
            entries.removeAll { it.first == uriKey }

            val shouldClear = durationMs > 0L && (positionMs < 3_000L || positionMs >= (durationMs * 0.95).toLong())
            if (!shouldClear && positionMs >= 3_000L) {
                entries.add(0, uriKey to positionMs)
            }

            val capped = entries.take(MAX_RESUME_ENTRIES)
            prefs[Keys.RESUME_POSITIONS_JSON] = encodeResumeList(capped)
        }
    }

    suspend fun clearResumePosition(uriKey: String) {
        context.vplayDataStore.edit { prefs ->
            val entries = decodeResumeList(prefs[Keys.RESUME_POSITIONS_JSON]).toMutableList()
            entries.removeAll { it.first == uriKey }
            prefs[Keys.RESUME_POSITIONS_JSON] = encodeResumeList(entries)
        }
    }

    private fun decodeResumePositions(raw: String?): Map<String, Long> {
        return decodeResumeList(raw).toMap()
    }

    private fun decodeResumeList(raw: String?): List<Pair<String, Long>> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val key = obj.optString("u", "")
                    val pos = obj.optLong("p", 0L)
                    if (key.isNotEmpty() && pos > 0L) {
                        add(key to pos)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeResumeList(entries: List<Pair<String, Long>>): String {
        val arr = JSONArray()
        for ((uri, pos) in entries) {
            arr.put(JSONObject().apply {
                put("u", uri)
                put("p", pos)
            })
        }
        return arr.toString()
    }

    companion object {
        private const val MAX_RESUME_ENTRIES = 200
    }
}
