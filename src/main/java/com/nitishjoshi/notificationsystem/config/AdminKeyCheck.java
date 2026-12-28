package com.nitishjoshi.notificationsystem.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Everything under /admin needs the X-Admin-Key header. With no key configured, nobody gets in.
 *
 * It started as a servlet filter that looked at the path itself, and a test showed that the path isn't
 * always where a filter expects it. Here Spring matches the path with the same rules it uses to pick
 * the controller, so the two can't disagree.
 */
@Component
public class AdminKeyCheck implements HandlerInterceptor {

    private final byte[] key;

    public AdminKeyCheck(@Value("${app.admin.key}") String key) {
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (CorsUtils.isPreFlightRequest(request)) {
            return true;
        }
        String given = request.getHeader("X-Admin-Key");
        // isEqual takes the same time for every wrong key, so the time gives no hint.
        if (key.length > 0 && given != null && MessageDigest.isEqual(key, given.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        return false;
    }
}
