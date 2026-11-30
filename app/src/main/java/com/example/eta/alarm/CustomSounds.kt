package com.example.eta.alarm

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.eta.domain.audio.SoundSlot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What came of picking an audio file for a [SoundSlot]. */
sealed interface CustomSoundResult {
    /** Kept; [name] is the file's own name, for the list. */
    data class Imported(val name: String) : CustomSoundResult

    data class Refused(val reason: String) : CustomSoundResult
}

/**
 * The files users picked as their own tones.
 *
 * Copied into the app's storage, one per slot, instead of remembering the picked URI:
 * a document URI can lose its permission or its file, and an announcement that has
 * gone quiet would only be noticed when it was missed. Sounds are short, so the copy
 * is small; it is capped at [MAX_BYTES] and [MAX_MILLIS]. Not part of a backup.
 */
object CustomSounds {
    private const val MAX_BYTES = 8L * 1024 * 1024
    private const val MAX_MILLIS = 30_000L

    fun file(context: Context, slot: SoundSlot): File =
        File(File(context.applicationContext.filesDir, "sounds"), slot.key)

    fun remove(context: Context, slot: SoundSlot) {
        file(context, slot).delete()
    }

    suspend fun import(context: Context, slot: SoundSlot, uri: Uri): CustomSoundResult =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val target = file(app, slot)
            val staged = File(target.parentFile, "${slot.key}.tmp")
            runCatching {
                staged.parentFile?.mkdirs()
                val name = displayName(app, uri)
                val copied = app.contentResolver.openInputStream(uri)?.use { input ->
                    staged.outputStream().use { out -> copyLimited(input, out) }
                } ?: return@runCatching CustomSoundResult.Refused("Die Datei lässt sich nicht öffnen.")
                if (!copied) {
                    return@runCatching CustomSoundResult.Refused("Die Datei ist größer als 8 MB.")
                }
                val length = lengthMillis(staged)
                    ?: return@runCatching CustomSoundResult.Refused("Das ist keine Audiodatei, die Eta abspielen kann.")
                if (length > MAX_MILLIS) {
                    return@runCatching CustomSoundResult.Refused("Der Ton ist länger als 30 Sekunden.")
                }
                target.delete()
                if (!staged.renameTo(target)) {
                    return@runCatching CustomSoundResult.Refused("Der Ton ließ sich nicht speichern.")
                }
                CustomSoundResult.Imported(name)
            }.getOrElse { CustomSoundResult.Refused("Der Ton ließ sich nicht einlesen.") }
                .also { if (it !is CustomSoundResult.Imported) staged.delete() }
        }

    /** False when the source ran past [MAX_BYTES]. */
    private fun copyLimited(input: java.io.InputStream, out: java.io.OutputStream): Boolean {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return true
            total += read
            if (total > MAX_BYTES) return false
            out.write(buffer, 0, read)
        }
    }

    private fun lengthMillis(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun displayName(context: Context, uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Eigener Ton"
}
