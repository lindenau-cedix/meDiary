package app.mediary.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** The pure parts of a widget entry: the timestamp, the request body, the substance list. */
class IntakeDraftTest {

    private fun cal(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("Europe/Berlin"), Locale.GERMANY).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
        }

    @Test
    fun takenAt_is_local_wall_clock_with_zero_seconds() {
        assertEquals("2026-12-27T18:05:00", IntakeDraft.takenAt(cal(2026, 12, 27, 18, 5, 47)))
    }

    @Test
    fun takenAt_pads_month_day_hour_and_minute() {
        assertEquals("2026-01-05T07:03:00", IntakeDraft.takenAt(cal(2026, 1, 5, 7, 3)))
    }

    @Test
    fun takenAt_leaves_the_calendar_untouched() {
        val c = cal(2026, 12, 27, 18, 5, 47)
        IntakeDraft.takenAt(c)
        assertEquals(47, c.get(Calendar.SECOND))
        assertEquals(18, c.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun payload_carries_id_amount_and_time() {
        val json = JSONObject(IntakeDraft.payload(7, "Quetiapin", "50 mg", "2026-12-27T18:05:00"))
        assertEquals(7L, json.getLong("substanceId"))
        assertEquals("50 mg", json.getString("amount"))
        assertEquals("2026-12-27T18:05:00", json.getString("takenAt"))
        assertFalse(json.has("substanceName"))
    }

    @Test
    fun payload_sends_null_for_a_blank_amount_so_the_server_uses_the_default() {
        for (amount in listOf(null, "", "   ")) {
            val json = JSONObject(IntakeDraft.payload(7, "Quetiapin", amount, "2026-12-27T18:05:00"))
            assertTrue("amount=$amount", json.isNull("amount"))
        }
    }

    @Test
    fun payload_trims_the_amount() {
        val json = JSONObject(IntakeDraft.payload(7, "Quetiapin", "  100 mg ", "2026-12-27T18:05:00"))
        assertEquals("100 mg", json.getString("amount"))
    }

    @Test
    fun payload_falls_back_to_the_name_without_an_id() {
        val json = JSONObject(IntakeDraft.payload(0, "Quetiapin", null, "2026-12-27T18:05:00"))
        assertEquals("Quetiapin", json.getString("substanceName"))
        assertFalse(json.has("substanceId"))
    }

    @Test
    fun payload_escapes_quotes_backslashes_and_newlines() {
        val amount = "5 \"mg\" \\ tab\there"
        // id 0 = no id: the name is sent, so it has to survive the escaping too.
        val json = JSONObject(IntakeDraft.payload(0, "X \"Y\"", amount, "2026-01-01T00:00:00"))
        assertEquals(amount, json.getString("amount"))
        assertEquals("X \"Y\"", json.getString("substanceName"))
    }

    @Test
    fun timeLabel_shows_day_month_and_time() {
        assertEquals("27.12. 18:05", IntakeDraft.timeLabel("2026-12-27T18:05:00"))
        assertEquals("01.01. 07:03", IntakeDraft.timeLabel("2026-01-01T07:03:00"))
    }

    @Test
    fun timeLabel_leaves_anything_else_alone() {
        assertEquals("nope", IntakeDraft.timeLabel("nope"))
    }

    @Test
    fun summary_names_the_substance_the_amount_and_the_time() {
        assertEquals(
            "Quetiapin 50 mg · 27.12. 18:05",
            IntakeDraft.summary("Quetiapin", "50 mg", "2026-12-27T18:05:00", "default dose"),
        )
        assertEquals(
            "Quetiapin default dose · 27.12. 18:05",
            IntakeDraft.summary("Quetiapin", null, "2026-12-27T18:05:00", "default dose"),
        )
    }

    @Test
    fun fastTileLine_shows_the_dose_and_then_the_last_press() {
        assertEquals("50 mg", IntakeDraft.fastTileLine("50 mg", null, "default dose"))
        assertEquals("default dose", IntakeDraft.fastTileLine(null, null, "default dose"))
        assertEquals("default dose", IntakeDraft.fastTileLine("  ", null, "default dose"))
        assertEquals("50 mg · ✓ 18:05", IntakeDraft.fastTileLine("50 mg", "2026-12-27T18:05:00", "default dose"))
    }

    @Test
    fun parseSubstances_reads_the_default_dose_and_color() {
        val list = IntakeDraft.parseSubstances(
            """[{"id":3,"name":"Quetiapin","defaultDose":"50 mg","color":"#6E62B6","unit":null},
                {"id":4,"name":"Ohne","defaultDose":null,"color":""}]""",
        )
        assertEquals(2, list.size)
        assertEquals(3L, list[0].id)
        assertEquals("Quetiapin", list[0].name)
        assertEquals("50 mg", list[0].defaultDose)
        assertEquals("#6E62B6", list[0].colorHex)
        assertEquals(4L, list[1].id)
        assertNull(list[1].defaultDose)
        assertNull(list[1].colorHex)
    }

    @Test
    fun parseSubstances_accepts_an_empty_list() {
        assertTrue(IntakeDraft.parseSubstances("[]").isEmpty())
    }
}
