package com.gtmn_scheduler.gtmn_scheduler.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Requires the shared secret in the X-Api-Key header. The Discord bot sends it; it is how
 * the backend knows a request claiming to be "Discord user X" really comes from the bot.
 */
public class ApiKeyInterceptor implements HandlerInterceptor {
    public static final String HEADER = "X-Api-Key";

    private final byte[] apiKey;

    public ApiKeyInterceptor(String apiKey) {
        this.apiKey = apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (CorsUtils.isPreFlightRequest(request))
            return true;
        String given = request.getHeader(HEADER);
        // constant-time comparison so the key can't be guessed from response timing
        if (given != null && MessageDigest.isEqual(apiKey, given.getBytes(StandardCharsets.UTF_8)))
            return true;
        response.setStatus(401);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"UNAUTHORIZED\",\"message\":\"missing or wrong " + HEADER + " header\",\"details\":{}}");
        return false;
    }
}
