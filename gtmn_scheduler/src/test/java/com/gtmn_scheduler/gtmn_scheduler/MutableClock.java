package com.gtmn_scheduler.gtmn_scheduler;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

public class MutableClock extends Clock {
    public static final ZoneId CLUB_ZONE = ZoneId.of("America/New_York");
    public static final String WEEK_START = "2026-12-07T19:30";

    private volatile Instant now;

    public MutableClock(Instant now) {
        this.now = now;
    }

    public static MutableClock atLocal(String localDateTime) {
        MutableClock c = new MutableClock(Instant.EPOCH);
        c.setLocal(localDateTime);
        return c;
    }

    public void setLocal(String localDateTime) {
        now = LocalDateTime.parse(localDateTime).atZone(CLUB_ZONE).toInstant();
    }

    public void advanceMinutes(long minutes) {
        now = now.plusSeconds(minutes * 60);
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return CLUB_ZONE;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("not needed by the tests");
    }
}
