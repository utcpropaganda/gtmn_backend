package com.gtmn_scheduler.gtmn_scheduler;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
/**
 * exception that holds error code, message, details
 * BookingException
 */
public class BookingException extends RuntimeException {
    private final ErrorCode code;
    private final Map<String, Object> details;

    public BookingException(ErrorCode code, String message) {
        this(code, message, Map.of());
    }

    public BookingException(ErrorCode code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    public ErrorCode getCode() {
        return code;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}
