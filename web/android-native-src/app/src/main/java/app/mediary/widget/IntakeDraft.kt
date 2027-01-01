package app.mediary.widget

import java.util.Calendar
import java.util.Locale

/**
 * Pure helpers for one intake: the local wall-clock timestamp the API
 * expects, the JSON body for `POST /api/intakes`, and the parsing of
 * `GET /api/substances`. No Android types, so they run in JVM unit tests.
 */
object IntakeDraft {

    /** One substance as the API returns it (`defaultDose` comes from DEFAULTS.md). */
    data class Substance(
        val id: Long,
        val name: String,
        val defaultDose: String?,
        val colorHex: String?,
    )

    /**
     * "YYYY-MM-DDTHH:mm:ss" in the device's local time, which is what the
     * server stores (local wall clock, no offset). Seconds are zero: the
     * dialog only picks minutes.
     */
    fun takenAt(cal: Calendar): String {
        val c = cal.clone() as Calendar
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return String.format(
            Locale.US,
            "%04d-%02d-%02dT%02d:%02d:%02d",
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY),
            c.get(Calendar.MINUTE),
            c.get(Calendar.SECOND),
        )
    }

    /**
     * Body for `POST /api/intakes`. A blank [amount] is sent as `null`, which
     * makes the server fall back to the DEFAULTS.md dose.
     */
    fun payload(substanceId: Long, substanceName: String, amount: String?, takenAt: String): String {
        val sb = StringBuilder("{")
        if (substanceId > 0) {
            sb.append("\"substanceId\":").append(substanceId)
        } else {
            sb.append("\"substanceName\":\"").append(escape(substanceName)).append('"')
        }
        sb.append(",\"amount\":")
        val trimmed = amount?.trim()
        if (trimmed.isNullOrEmpty()) {
            sb.append("null")
        } else {
            sb.append('"').append(escape(trimmed)).append('"')
        }
        sb.append(",\"takenAt\":\"").append(escape(takenAt)).append("\"}")
        return sb.toString()
    }

    /** "27.12. 18:30" for a [takenAt] stamp; anything shorter is returned unchanged. */
    fun timeLabel(takenAt: String): String =
        if (takenAt.length >= 16) {
            "${takenAt.substring(8, 10)}.${takenAt.substring(5, 7)}. ${takenAt.substring(11, 16)}"
        } else {
            takenAt
        }

    /** "Quetiapin 50 mg · 27.12. 18:30" — what a toast shows after an entry was saved. */
    fun summary(substanceName: String, amount: String?, takenAt: String, defaultAmount: String): String =
        "$substanceName ${amount ?: defaultAmount} · ${timeLabel(takenAt)}"

    /**
     * Second line of a fast-widget tile: the fixed dose and, after a press,
     * the time of the last entry ("50 mg · ✓ 18:30").
     */
    fun fastTileLine(dose: String?, lastTakenAt: String?, defaultAmount: String): String {
        val amount = dose?.takeIf { it.isNotBlank() } ?: defaultAmount
        return if (lastTakenAt.isNullOrBlank()) amount else "$amount · ✓ ${timeLabel(lastTakenAt).substringAfter(' ')}"
    }

    /** Parses the array from `GET /api/substances`. */
    fun parseSubstances(json: String): List<Substance> {
        val arr = org.json.JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Substance(
                id = o.optLong("id"),
                name = o.optString("name"),
                defaultDose = o.stringOrNull("defaultDose"),
                colorHex = o.stringOrNull("color"),
            )
        }
    }

    private fun org.json.JSONObject.stringOrNull(key: String): String? {
        if (isNull(key)) return null
        val v = optString(key, "").trim()
        return v.takeIf { it.isNotEmpty() }
    }

    private fun escape(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append(String.format(Locale.US, "\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        return sb.toString()
    }
}
