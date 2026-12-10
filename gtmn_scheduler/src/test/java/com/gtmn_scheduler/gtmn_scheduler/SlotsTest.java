package com.gtmn_scheduler.gtmn_scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.DayOfWeek;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class SlotsTest {

    private static void assertCode(ErrorCode code, org.junit.jupiter.api.function.Executable action) {
        BookingException e = assertThrows(BookingException.class, action);
        assertEquals(code, e.getCode(), e.getMessage());
    }

    @Test
    void weekStartsMondayHalfPastSeven() {
        assertEquals(0, Slots.index("monday", "19:30"));
        assertEquals(1, Slots.index("monday", "20:00"));
        assertEquals(335, Slots.index("monday", "19:00"), "monday 19:00 is the last slot of the week");
        assertEquals(9, Slots.index("tuesday", "00:00"));
        assertEquals(297, Slots.index("monday", "00:00"));
        assertEquals(Slots.SLOTS_PER_WEEK, 336);
    }

    @Test
    void everyIndexRoundTripsThroughDayAndTime() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < Slots.SLOTS_PER_WEEK; i++) {
            String day = Slots.dayName(i);
            String time = Slots.timeOf(i);
            assertEquals(i, Slots.index(day, time), day + " " + time);
            seen.add(day + " " + time);
        }
        assertEquals(336, seen.size(), "every slot has a distinct label");
    }

    @Test
    void daysAreCaseInsensitiveAndAcceptAbbreviations() {
        assertEquals(DayOfWeek.MONDAY, Slots.parseDay("Monday"));
        assertEquals(DayOfWeek.TUESDAY, Slots.parseDay("TUESDAY"));
        assertEquals(DayOfWeek.WEDNESDAY, Slots.parseDay(" wed "));
        assertEquals(DayOfWeek.SUNDAY, Slots.parseDay("sun"));
    }

    @Test
    void badDaysAreRejected() {
        for (String bad : new String[] {"", "   ", "mo", "mondayy", "funday", "1", "monday tuesday"})
            assertCode(ErrorCode.INVALID_DAY, () -> Slots.parseDay(bad));
        assertCode(ErrorCode.INVALID_DAY, () -> Slots.parseDay(null));
    }

    @Test
    void timesAre24HourOnTheHalfHour() {
        assertEquals(0, Slots.parseTime("00:00"));
        assertEquals(30, Slots.parseTime("0:30"));
        assertEquals(19 * 60 + 30, Slots.parseTime("19:30"));
        assertEquals(23 * 60 + 30, Slots.parseTime("23:30"));
        assertEquals(9 * 60, Slots.parseTime(" 09:00 "));
    }

    @Test
    void badTimesAreRejected() {
        String[] bad = {"", "7", "7pm", "7:30pm", "19:15", "19:59", "24:00", "25:00", "19:60",
                "-1:00", "19.30", "1930", "19:3", "19:300", "abc", "١٩:٣٠"};
        for (String t : bad)
            assertCode(ErrorCode.INVALID_TIME, () -> Slots.parseTime(t));
        assertCode(ErrorCode.INVALID_TIME, () -> Slots.parseTime(null));
    }

    @Test
    void durationsAreHalfHourStepsWithinLimit() {
        assertEquals(1, Slots.halfHours(0.5, 3));
        assertEquals(2, Slots.halfHours(1.0, 3));
        assertEquals(6, Slots.halfHours(3.0, 3));
        assertEquals(336, Slots.halfHours(168.0, 168));
    }

    @Test
    void badDurationsAreRejected() {
        double[] bad = {0, -0.5, -3, 0.2, 0.25, 1.25, 2.75, 3.5, 4, 100, Double.NaN,
                Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1e-12};
        for (double d : bad)
            assertCode(ErrorCode.INVALID_DURATION, () -> Slots.halfHours(d, 3));
        assertCode(ErrorCode.INVALID_DURATION, () -> Slots.halfHours(null, 3));
    }

    @Test
    void currentIndexFloorsToTheHalfHour() {
        assertEquals(0, Slots.currentIndex(LocalDateTime.parse("2026-12-07T19:30")));
        assertEquals(0, Slots.currentIndex(LocalDateTime.parse("2026-12-07T19:59:59")));
        assertEquals(1, Slots.currentIndex(LocalDateTime.parse("2026-12-07T20:00")));
        assertEquals(335, Slots.currentIndex(LocalDateTime.parse("2026-12-14T19:29:59")));
        assertEquals(0, Slots.currentIndex(LocalDateTime.parse("2026-12-14T19:30")));
    }

    @Test
    void weekStartIsTheMostRecentMonday1930() {
        LocalDateTime monday = LocalDateTime.parse("2026-12-07T19:30");
        assertEquals(monday, Slots.weekStart(LocalDateTime.parse("2026-12-07T19:30")));
        assertEquals(monday, Slots.weekStart(LocalDateTime.parse("2026-12-09T09:31:12")));
        assertEquals(monday, Slots.weekStart(LocalDateTime.parse("2026-12-14T19:29:59")));
        assertEquals(LocalDateTime.parse("2026-12-14T19:30"), Slots.weekStart(LocalDateTime.parse("2026-12-14T19:30")));
        assertEquals(LocalDateTime.parse("2026-11-30T19:30"), Slots.weekStart(LocalDateTime.parse("2026-12-07T19:00")));
    }

    @Test
    void weekStartWorksAcrossDaylightSavingChanges() {
        assertEquals(LocalDateTime.parse("2026-03-02T19:30"), Slots.weekStart(LocalDateTime.parse("2026-03-08T12:00")));
        assertEquals(LocalDateTime.parse("2026-10-26T19:30"), Slots.weekStart(LocalDateTime.parse("2026-11-01T01:30")));
        assertEquals(273, Slots.currentIndex(LocalDateTime.parse("2026-03-08T12:00")));
    }

    @Test
    void formatHoursDropsTrailingZero() {
        assertEquals("3", Slots.formatHours(3.0));
        assertEquals("2.5", Slots.formatHours(2.5));
        assertEquals("0", Slots.formatHours(0));
    }
}
