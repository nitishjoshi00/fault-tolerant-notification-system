package com.nitishjoshi.notificationsystem.controller;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Everything under /admin needs the X-Admin-Key header. With no key configured, nobody gets in. */
@Component
public class AdminKeyFilter extends OncePerRequestFilter {

    private final byte[] key;

    public AdminKeyFilter(@Value("${app.admin.key}") String key) {
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // getServletPath is the decoded path that Spring routes on, so /%61dmin can't slip past.
        return !request.getServletPath().startsWith("/admin") || "OPTIONS".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader("X-Admin-Key");
        // isEqual takes the same time for every wrong key, so the time gives no hint.
        if (key.length > 0 && given != null && MessageDigest.isEqual(key, given.getBytes(StandardCharsets.UTF_8))) {
            chain.doFilter(request, response);
        } else {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        }
    }
}
