package nl.constantdynamics.wisk

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.ZonedDateTime

class ReminderTest {
    private fun wait(now: String, minutes: Int) = Reminder.wait(ZonedDateTime.parse(now), minutes)

    @Test fun `today when it is still to come, otherwise tomorrow`() {
        assertEquals(Duration.ofHours(2), wait("2026-12-31T17:30:00+01:00[Europe/Amsterdam]", 19 * 60 + 30))
        assertEquals(Duration.ofHours(24), wait("2026-12-31T19:30:00+01:00[Europe/Amsterdam]", 19 * 60 + 30))
        assertEquals(Duration.ofMinutes(23 * 60 + 30), wait("2026-12-31T20:00:00+01:00[Europe/Amsterdam]", 19 * 60 + 30))
    }

    @Test fun `a night with an hour less`() {
        assertEquals(Duration.ofHours(22), wait("2027-03-27T20:30:00+01:00[Europe/Amsterdam]", 19 * 60 + 30))
    }
}
