package com.gtmn_scheduler.gtmn_scheduler;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
/**
 * turns booking errors and bad json into err responses
 * ApiExceptionHandler
*/
// turns exceptions into {"error", "message", "details"} JSON responses
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(BookingException.class)
    public ResponseEntity<Map<String, Object>> booking(BookingException e) {
        return body(e.getCode(), e.getMessage(), e.getDetails());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadable(HttpMessageNotReadableException e) {
        return body(ErrorCode.BAD_REQUEST, "request body must be a JSON object", Map.of());
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, Object>> unexpected(RuntimeException e) {
        LOG.error("unexpected error", e);
        return body(ErrorCode.INTERNAL, "something went wrong on the server", Map.of());
    }

    private static ResponseEntity<Map<String, Object>> body(ErrorCode code, String message, Map<String, Object> details) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("error", code.name());
        b.put("message", message);
        b.put("details", details);
        return ResponseEntity.status(code.status()).body(b);
    }
}
