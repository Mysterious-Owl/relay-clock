package dev.relay.clock.ring

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import dev.relay.clock.R
import dev.relay.clock.core.Alarm
import dev.relay.clock.core.SoundMode

object Sounds {
    fun bundled(ctx: Context): Uri = Uri.parse("android.resource://${ctx.packageName}/${R.raw.fallback}")

    private fun installed(ctx: Context, type: Int): List<Uri> = runCatching {
        RingtoneManager(ctx).run {
            setType(type)
            val c = cursor
            List(c.count) { getRingtoneUri(it) }
        }
    }.getOrDefault(emptyList())

    /** Sounds to try in order. The bundled tone is always last, so something always plays. */
    fun candidates(ctx: Context, a: Alarm?, last: String?): List<Uri> {
        val alarmTone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val first = when (a?.sound) {
            null -> emptyList()
            SoundMode.CHOSEN -> listOfNotNull(a.soundUri?.let(Uri::parse))
            SoundMode.PHONE_RINGTONE -> listOf(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            SoundMode.RANDOM_ALARM -> shuffled(installed(ctx, RingtoneManager.TYPE_ALARM), last)
            SoundMode.RANDOM_RINGTONE -> shuffled(installed(ctx, RingtoneManager.TYPE_RINGTONE), last)
            SoundMode.RANDOM_ANY -> shuffled(installed(ctx, RingtoneManager.TYPE_ALARM) + installed(ctx, RingtoneManager.TYPE_RINGTONE), last)
        }
        return first.take(5) + alarmTone + bundled(ctx)
    }

    /** Never the same tone twice in a row while there is a choice. */
    private fun shuffled(all: List<Uri>, last: String?) = all.distinct().shuffled().sortedBy { it.toString() == last }

    fun name(ctx: Context, uri: String?): String =
        if (uri == null) "Default alarm sound"
        else runCatching { RingtoneManager.getRingtone(ctx, Uri.parse(uri))?.getTitle(ctx) }.getOrNull() ?: "Chosen sound"
}
