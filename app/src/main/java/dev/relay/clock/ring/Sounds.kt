package dev.relay.clock.ring

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import dev.relay.clock.R
import dev.relay.clock.core.Alarm
import dev.relay.clock.core.Settings
import dev.relay.clock.core.Song
import dev.relay.clock.core.SoundMode

object Sounds {
    fun bundled(ctx: Context): Uri = Uri.parse("android.resource://${ctx.packageName}/${R.raw.fallback}")

    /** Every tone the phone offers of one [RingtoneManager] type, with its name. */
    fun installed(ctx: Context, type: Int): List<Song> = runCatching {
        val manager = RingtoneManager(ctx)
        manager.setType(type)
        val c = manager.cursor
        List(c.count) { i ->
            c.moveToPosition(i)
            Song(manager.getRingtoneUri(i).toString(), c.getString(RingtoneManager.TITLE_COLUMN_INDEX).orEmpty())
        }.distinctBy { it.uri }
    }.getOrDefault(emptyList())

    /** Sounds to try in order. The bundled tone is always last, so something always plays. */
    fun candidates(ctx: Context, a: Alarm, settings: Settings, last: String?): List<Uri> {
        fun allowed(type: Int) = installed(ctx, type).map { it.uri }.filter { it !in settings.blockedTones }
        val first = when (a.sound) {
            SoundMode.CHOSEN -> listOfNotNull(a.soundUri)
            SoundMode.PHONE_RINGTONE -> listOf(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE).toString())
            SoundMode.RANDOM_ALARM -> shuffled(allowed(RingtoneManager.TYPE_ALARM), last)
            SoundMode.RANDOM_RINGTONE -> shuffled(allowed(RingtoneManager.TYPE_RINGTONE), last)
            SoundMode.RANDOM_ANY -> shuffled(
                allowed(RingtoneManager.TYPE_ALARM) + allowed(RingtoneManager.TYPE_RINGTONE) + settings.songs.map { it.uri }, last,
            )
        }
        return first.take(5).map(Uri::parse) + RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) + bundled(ctx)
    }

    /** Never the same tone twice in a row while there is a choice. */
    private fun shuffled(all: List<String>, last: String?) = all.distinct().shuffled().sortedBy { it == last }

    fun name(ctx: Context, uri: String?): String =
        if (uri == null) "Default alarm sound"
        else if (Uri.parse(uri).authority?.contains("documents") == true) fileName(ctx, Uri.parse(uri))
        else runCatching { RingtoneManager.getRingtone(ctx, Uri.parse(uri))?.getTitle(ctx) }.getOrNull() ?: "Chosen sound"

    fun fileName(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()?.substringBeforeLast('.') ?: "Song"
}
