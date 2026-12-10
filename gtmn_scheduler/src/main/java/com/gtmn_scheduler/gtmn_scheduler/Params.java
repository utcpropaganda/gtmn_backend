package com.gtmn_scheduler.gtmn_scheduler;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * checks and converts request values
 * Discord ID, room, hours, text
 * Params
 */

public final class Params {
    private Params() {}

    /**
     * Discord IDs are 64-bit numbers, sent as string because js ints cant hold correctly
     */
    public static long discordId(Object value) {
        if (value == null)
            throw new BookingException(ErrorCode.INVALID_DISCORD_ID, "discordId is required");
        String s;
        if (value instanceof String str)
            s = str.trim();
        else if (value instanceof Integer || value instanceof Long || value instanceof BigInteger)
            s = value.toString();
        else
            throw new BookingException(ErrorCode.INVALID_DISCORD_ID, "discordId must be a string of digits");
        if (!s.matches("\\d{1,20}"))
            throw new BookingException(ErrorCode.INVALID_DISCORD_ID, "discordId must be a string of digits");
        long id;
        try {
            id = Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw new BookingException(ErrorCode.INVALID_DISCORD_ID, "discordId is too large");
        }
        if (id <= 0)
            throw new BookingException(ErrorCode.INVALID_DISCORD_ID, "discordId must be positive");
        return id;
    }

    public static int room(Object value) {
        if (value == null)
            throw new BookingException(ErrorCode.INVALID_ROOM, "room is required (1 or 2)");
        long room;
        if (value instanceof Integer || value instanceof Long || value instanceof Short) {
            room = ((Number) value).longValue();
        } else if (value instanceof String s && s.trim().matches("-?\\d{1,9}")) {
            room = Long.parseLong(s.trim());
        } else {
            throw new BookingException(ErrorCode.INVALID_ROOM, "room must be 1 or 2");
        }
        if (room < Integer.MIN_VALUE || room > Integer.MAX_VALUE)
            throw new BookingException(ErrorCode.INVALID_ROOM, "room must be 1 or 2");
        return (int) room;
    }

    public static Double hours(Object value) {
        if (value == null)
            return null;
        if (value instanceof Boolean)
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be a number of hours");
        if (value instanceof BigDecimal bd)
            return bd.doubleValue();
        if (value instanceof Number n)
            return n.doubleValue();
        if (value instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be a number of hours");
            }
        }
        throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be a number of hours");
    }

    public static String text(Object value) {
        if (value == null)
            return null;
        if (value instanceof String s)
            return s;
        return value.toString();
    }
}
