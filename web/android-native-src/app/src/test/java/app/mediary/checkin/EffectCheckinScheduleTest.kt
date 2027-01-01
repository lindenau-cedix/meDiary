package app.mediary.checkin

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** When a reminder fires, from the server's local wall-clock stamp. */
class EffectCheckinScheduleTest {

    private lateinit var previous: TimeZone

    @Before
    fun setUp() {
        previous = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previous)
    }

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(TimeZone.getDefault(), Locale.GERMANY).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis

    @Test
    fun reads_the_stamp_in_the_device_time_zone() {
        assertEquals(millis(2027, 1, 1, 21, 15), EffectCheckinSchedule.triggerAtMillis("2027-01-01T21:15"))
    }

    @Test
    fun ignores_seconds_and_surrounding_space() {
        val expected = millis(2027, 1, 1, 21, 15)
        assertEquals(expected, EffectCheckinSchedule.triggerAtMillis("2027-01-01T21:15:42"))
        assertEquals(expected, EffectCheckinSchedule.triggerAtMillis("  2027-01-01T21:15  "))
    }

    @Test
    fun rejects_what_is_not_a_stamp() {
        for (bad in listOf("", "2027-01-01", "morgen", "2027-13-01T10:00", "2027-01-32T10:00", "2027-01-01T25:00")) {
            assertNull("dueAt=$bad", EffectCheckinSchedule.triggerAtMillis(bad))
        }
    }

    @Test
    fun a_stamp_in_the_past_is_due_right_now() {
        val now = millis(2027, 1, 1, 21, 15)
        assertEquals(now, EffectCheckinSchedule.triggerAtOrNow("2027-01-01T20:00", now))
        assertEquals(millis(2027, 1, 1, 22, 0), EffectCheckinSchedule.triggerAtOrNow("2027-01-01T22:00", now))
        assertNull(EffectCheckinSchedule.triggerAtOrNow("morgen", now))
    }
}
