package app.mediary.checkin

import java.text.SimpleDateFormat
import java.util.Locale

/**
 * When a reminder is due. Pure Kotlin (no Android types), so it runs in JVM
 * unit tests.
 *
 * `dueAt` is a local wall-clock stamp ("YYYY-MM-DDTHH:mm", optionally with
 * seconds), exactly what the server stores — the same convention as every
 * other time in meDiary.
 */
object EffectCheckinSchedule {

    private const val PATTERN = "yyyy-MM-dd'T'HH:mm"

    /** Length of the stamp the pattern reads ("2027-01-01T21:15"). */
    private const val STAMP_LENGTH = 16

    /**
     * Milliseconds since the epoch at which [dueAt] falls in the device's
     * time zone, or null when the stamp cannot be read.
     */
    fun triggerAtMillis(dueAt: String): Long? {
        val text = dueAt.trim()
        if (text.length < STAMP_LENGTH) return null
        val parser = SimpleDateFormat(PATTERN, Locale.US).apply { isLenient = false }
        return try {
            parser.parse(text.substring(0, STAMP_LENGTH))?.time
        } catch (_: Exception) {
            null
        }
    }

    /** Like [triggerAtMillis], but a stamp in the past is due right now. */
    fun triggerAtOrNow(dueAt: String, now: Long = System.currentTimeMillis()): Long? {
        val at = triggerAtMillis(dueAt) ?: return null
        return if (at < now) now else at
    }
}
