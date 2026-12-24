package com.example.loopsynth.data

import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.loopsynth.music.Song
import com.example.loopsynth.music.Sound
import com.example.loopsynth.music.Track

/** Ein Loop mit dem Namen, unter dem er zuletzt gespeichert oder geladen wurde. */
data class Document(val song: Song = Song(), val name: String? = null)

/** Benannter Loop aus der Bibliothek des Nutzers. */
data class LibraryLoop(val name: String, val savedAt: Long, val song: Song)

/** Vom Nutzer gespeicherter Klang. */
data class Preset(val name: String, val sound: Sound)

/** Benannte Texte; Werte null löschen den Eintrag. */
interface TextStore {
    fun all(): Map<String, String>
    fun write(changes: Map<String, String?>)
}

class PreferencesStore(private val preferences: SharedPreferences) : TextStore {
    override fun all(): Map<String, String> =
        preferences.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    override fun write(changes: Map<String, String?>) = preferences.edit {
        changes.forEach { (key, value) -> putString(key, value) }
    }
}

/** Speichert Loops, eigene Klänge und den Stand der App. */
class LoopRepository(private val store: TextStore) {

    /** Der zuletzt bearbeitete Loop oder null beim ersten Start. */
    fun loadCurrent(): Document? {
        val all = store.all()
        val text = all[CURRENT] ?: return null
        val song = SongFormat.decode(text) ?: return null
        // Bis Version 1.3 lagen die Klänge des aktuellen Loops in eigenen Einträgen
        val oldSounds = Track.entries.mapNotNull { track ->
            all[oldSoundKey(track)]?.let { track to SongFormat.decodeSound(it) }
        }.filter { (_, sound) -> sound != Sound() } // Damals der Standard, also nichts Eingestelltes
        return Document(oldSounds.fold(song) { result, (track, sound) -> result.withSound(track, sound) }, all[CURRENT_NAME])
    }

    fun saveCurrent(document: Document) = store.write(
        mapOf(CURRENT to SongFormat.encode(document.song), CURRENT_NAME to document.name) +
            Track.entries.associate { oldSoundKey(it) to null }
    )

    /** Bibliothek, zuletzt gespeicherte Loops zuerst. */
    fun loadLibrary(): List<LibraryLoop> = store.all().mapNotNull { (key, text) ->
        if (!key.startsWith(LIBRARY_PREFIX)) return@mapNotNull null
        val savedAt = text.substringBefore('\n').toLongOrNull() ?: return@mapNotNull null
        SongFormat.decode(text.substringAfter('\n'))?.let { LibraryLoop(key.removePrefix(LIBRARY_PREFIX), savedAt, it) }
    }.sortedByDescending { it.savedAt }

    fun saveToLibrary(loop: LibraryLoop) =
        store.write(mapOf(LIBRARY_PREFIX + loop.name to "${loop.savedAt}\n${SongFormat.encode(loop.song)}"))

    fun deleteFromLibrary(name: String) = store.write(mapOf(LIBRARY_PREFIX + name to null))

    fun loadPresets(): List<Preset> = store.all()[PRESETS].orEmpty().split(";").mapNotNull { entry ->
        val parts = entry.split("|")
        if (parts.size == 2) Preset(parts[0], SongFormat.decodeSound(parts[1])) else null
    }

    fun savePresets(presets: List<Preset>) = store.write(
        mapOf(PRESETS to presets.joinToString(";") { "${it.name}|${SongFormat.encodeSound(it.sound)}" })
    )

    private fun oldSoundKey(track: Track) = "current_patch_${track.ordinal}"

    companion object {
        const val PREFERENCES = "loop_synth_prefs"
        private const val CURRENT = "current_loop"
        private const val CURRENT_NAME = "current_loop_name"
        private const val LIBRARY_PREFIX = "loop:"
        private const val PRESETS = "saved_presets"

        /** Name ohne die Trennzeichen des Speicherformats. */
        fun presetName(input: String): String = input.trim().replace(Regex("[;|]"), "_")
    }
}

/** Erster freier Name der Form "Name 2", "Name 3" usw. */
internal fun freeLoopName(name: String, existing: List<LibraryLoop>): String {
    val taken = existing.map { it.name }.toSet()
    val base = name.replace(Regex(" \\d+$"), "")
    return generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in taken }
}

/** Vorschlag für einen neuen Loop: "Loop 1", "Loop 2" usw. */
internal fun nextLoopName(existing: List<LibraryLoop>): String {
    val taken = existing.map { it.name }.toSet()
    return generateSequence(1) { it + 1 }.map { "Loop $it" }.first { it !in taken }
}
