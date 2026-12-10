package com.gtmn_scheduler.gtmn_scheduler;

public enum ErrorCode {
    // 400: the request itself is wrong
    BAD_REQUEST(400),
    INVALID_DISCORD_ID(400),
    INVALID_ROOM(400),
    INVALID_DAY(400),
    INVALID_TIME(400),
    INVALID_DURATION(400),
    OUT_OF_WEEK(400),
    SLOT_IN_PAST(400),
    // 401: missing or wrong API key
    UNAUTHORIZED(401),
    // 404: nothing to cancel / remove
    NO_BOOKING(404),
    NO_BLOCK(404),
    // 409: request is fine but clashes with the current schedule
    SLOT_TAKEN(409),
    NOT_ENOUGH_HOURS(409),
    // 500
    INTERNAL(500);

    private final int status;

    ErrorCode(int status) {
        this.status = status;
    }

    public int status() {
        return status;
    }
}
