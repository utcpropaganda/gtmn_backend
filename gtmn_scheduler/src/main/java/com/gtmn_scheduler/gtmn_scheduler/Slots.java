package com.gtmn_scheduler.gtmn_scheduler;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * time math
 * day time parsing
 * slot numbers
 * week start
 * hours to half hours
 * Slots
 */

public final class Slots {
    public static final int SLOTS_PER_DAY = 48;
    public static final int SLOTS_PER_WEEK = 7 * SLOTS_PER_DAY; // 336
    // 30 min slot of monday at when week starts: 19:30 is slot 39 of the day
    public static final int WEEK_START_OFFSET = 39;

    private Slots() {}

    public static DayOfWeek parseDay(String day) {
        if (day == null || day.isBlank())
            throw new BookingException(ErrorCode.INVALID_DAY, "day is required (monday to sunday)");
        String d = day.trim().toLowerCase(Locale.ROOT);
        for (DayOfWeek dow : DayOfWeek.values()) {
            String full = dow.name().toLowerCase(Locale.ROOT);
            if (d.equals(full) || d.equals(full.substring(0, 3)))
                return dow;
        }
        throw new BookingException(ErrorCode.INVALID_DAY, "day must be monday to sunday, got '" + day + "'");
    }

    public static int parseTime(String time) {
        if (time == null || time.isBlank())
            throw new BookingException(ErrorCode.INVALID_TIME, "time is required, 24-hour HH:mm, e.g. 19:30");
        String t = time.trim();
        if (!t.matches("\\d{1,2}:\\d{2}"))
            throw new BookingException(ErrorCode.INVALID_TIME, "time must be 24-hour HH:mm, e.g. 19:30, got '" + time + "'");
        String[] parts = t.split(":");
        int hour = Integer.parseInt(parts[0]);
        int minute = Integer.parseInt(parts[1]);
        if (hour > 23 || minute > 59)
            throw new BookingException(ErrorCode.INVALID_TIME, "'" + time + "' is not a real time");
        if (minute != 0 && minute != 30)
            throw new BookingException(ErrorCode.INVALID_TIME, "times must be on the hour or half hour (HH:00 or HH:30)");
        return hour * 60 + minute;
    }

    public static int index(DayOfWeek day, int minuteOfDay) {
        int raw = (day.getValue() - 1) * SLOTS_PER_DAY + minuteOfDay / 30;
        return Math.floorMod(raw - WEEK_START_OFFSET, SLOTS_PER_WEEK);
    }

    public static int index(String day, String time) {
        return index(parseDay(day), parseTime(time));
    }

    public static DayOfWeek dayOf(int index) {
        int raw = (index + WEEK_START_OFFSET) % SLOTS_PER_WEEK;
        return DayOfWeek.of(raw / SLOTS_PER_DAY + 1);
    }

    public static String timeOf(int index) {
        int raw = (index + WEEK_START_OFFSET) % SLOTS_PER_WEEK;
        int minuteOfDay = (raw % SLOTS_PER_DAY) * 30;
        return String.format("%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    public static String dayName(int index) {
        return dayOf(index).name().toLowerCase(Locale.ROOT);
    }

    public static int currentIndex(LocalDateTime localNow) {
        int minuteOfDay = localNow.getHour() * 60 + localNow.getMinute();
        return index(localNow.getDayOfWeek(), minuteOfDay - minuteOfDay % 30);
    }

    public static LocalDateTime weekStart(LocalDateTime localNow) {
        LocalDateTime slotStart = localNow.truncatedTo(ChronoUnit.MINUTES)
                .withMinute(localNow.getMinute() - localNow.getMinute() % 30);
        return slotStart.minusMinutes(30L * currentIndex(localNow));
    }

    public static int halfHours(Double hours, double maxHours) {
        if (hours == null)
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration is required (hours, in steps of 0.5)");
        double h = hours;
        if (Double.isNaN(h) || Double.isInfinite(h))
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be a number");
        double halves = h * 2;
        double rounded = Math.rint(halves);
        if (Math.abs(halves - rounded) > 1e-9)
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be in steps of 0.5 hours (0.5, 1, 1.5, ...)");
        if (rounded < 1)
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be more than 0");
        if (rounded > Math.rint(maxHours * 2))
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration can be at most " + formatHours(maxHours) + " hours");
        return (int) rounded;
    }

    public static String formatHours(double hours) {
        if (hours == Math.rint(hours))
            return Long.toString((long) hours);
        return Double.toString(hours);
    }
}
