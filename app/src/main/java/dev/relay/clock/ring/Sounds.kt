package dev.relay.clock.ring

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import dev.relay.clock.R
import dev.relay.clock.core.Alarm
import dev.relay.clock.core.Settings
import dev.relay.clock.core.Song
import dev.relay.clock.core.SoundMode
import dev.relay.clock.core.Store
import kotlin.random.Random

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
        val normal = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM).toString()
        val sources = a.sounds.map { mode ->
            when (mode) {
                SoundMode.CHOSEN -> listOf(a.soundUri ?: normal)
                SoundMode.PHONE_RINGTONE -> listOf(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE).toString())
                SoundMode.RANDOM_ALARM -> allowed(RingtoneManager.TYPE_ALARM)
                SoundMode.RANDOM_RINGTONE -> allowed(RingtoneManager.TYPE_RINGTONE)
                SoundMode.RANDOM_SONG -> settings.songs.map { it.uri }
            }
        }
        return (mixed(sources, last).take(5) + normal).distinct().map(Uri::parse) + bundled(ctx)
    }

    /**
     * Each source has the same chance to come first, however many tones it holds, so one ringtone is not
     * lost among fifty alarm tones. Never the same tone twice in a row while there is a choice.
     */
    fun mixed(sources: List<List<String>>, last: String?, random: Random = Random.Default): List<String> {
        val lists = sources.map { it.distinct().shuffled(random).sortedBy { tone -> tone == last } }.shuffled(random)
        return List(lists.maxOfOrNull { it.size } ?: 0) { i -> lists.mapNotNull { it.getOrNull(i) } }.flatten().distinct().sortedBy { it == last }
    }

    fun name(ctx: Context, uri: String?): String =
        if (uri == null) "Default alarm sound"
        else if (Uri.parse(uri).authority?.contains("documents") == true) fileName(ctx, Uri.parse(uri))
        else runCatching { RingtoneManager.getRingtone(ctx, Uri.parse(uri))?.getTitle(ctx) }.getOrNull() ?: "Chosen sound"

    /** Gives up access to audio files that no alarm and no library entry uses any more. */
    fun releaseUnused(ctx: Context) {
        val s = Store.get(ctx)
        val used = (s.settings.songs.map { it.uri } + (s.alarms + s.settings.defaults).mapNotNull { it.soundUri }).toSet()
        ctx.contentResolver.persistedUriPermissions.filter { it.uri.toString() !in used }.forEach {
            runCatching { ctx.contentResolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    fun fileName(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()?.substringBeforeLast('.') ?: "Song"
}
