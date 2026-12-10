package com.gtmn_scheduler.gtmn_scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ParamsTest {

    private static void assertCode(ErrorCode code, org.junit.jupiter.api.function.Executable action) {
        BookingException e = assertThrows(BookingException.class, action);
        assertEquals(code, e.getCode(), e.getMessage());
    }

    @Test
    void realDiscordIdsFitBecauseTheyAreLongs() {
        assertEquals(1489290466573947033L, Params.discordId("1489290466573947033"));
        assertEquals(Long.MAX_VALUE, Params.discordId(Long.toString(Long.MAX_VALUE)));
        assertEquals(42L, Params.discordId(42));
        assertEquals(42L, Params.discordId(42L));
        assertEquals(42L, Params.discordId(" 42 "));
    }

    @Test
    void badDiscordIdsAreRejected() {
        Object[] bad = {null, "", "  ", "abc", "12a", "-5", "0", "1.5", "9223372036854775808",
                "99999999999999999999", "123456789012345678901", 1.5, true, List.of(1), Map.of(),
                new BigInteger("99999999999999999999")};
        for (Object v : bad)
            assertCode(ErrorCode.INVALID_DISCORD_ID, () -> Params.discordId(v));
    }

    @Test
    void roomAcceptsWholeNumbers() {
        assertEquals(1, Params.room(1));
        assertEquals(2, Params.room("2"));
        assertEquals(3, Params.room(3), "range is checked by the calendar, not here");
        assertEquals(-1, Params.room("-1"));
    }

    @Test
    void badRoomsAreRejected() {
        Object[] bad = {null, "", "one", "1.0", 1.5, 1.0, true, List.of(1), 5_000_000_000L, "9999999999"};
        for (Object v : bad)
            assertCode(ErrorCode.INVALID_ROOM, () -> Params.room(v));
    }

    @Test
    void hoursAcceptsNumbersAndNumericStrings() {
        assertEquals(1.5, Params.hours(1.5), 0);
        assertEquals(2.0, Params.hours(2), 0);
        assertEquals(0.5, Params.hours("0.5"), 0);
        assertEquals(1.5, Params.hours(new BigDecimal("1.5")), 0);
        assertNull(Params.hours(null));
    }

    @Test
    void badHoursAreRejected() {
        Object[] bad = {"", "abc", "1,5", true, List.of(1)};
        for (Object v : bad)
            assertCode(ErrorCode.INVALID_DURATION, () -> Params.hours(v));
    }

    @Test
    void textConvertsOtherTypesToString() {
        assertEquals("monday", Params.text("monday"));
        assertEquals("5", Params.text(5));
        assertNull(Params.text(null));
    }
}
