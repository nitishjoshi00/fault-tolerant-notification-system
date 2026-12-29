package com.nitishjoshi.notificationsystem.config;

import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.service.Accounts;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.WebUtils;

import java.util.Optional;

/** Everything under /my needs somebody who is logged in. The controllers get the account with @RequestAttribute. */
@Component
public class AccountCheck implements HandlerInterceptor {

    public static final String COOKIE = "session";

    private final Accounts accounts;

    public AccountCheck(Accounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Cookie cookie = WebUtils.getCookie(request, COOKIE);
        Optional<Account> account = cookie == null ? Optional.empty() : accounts.loggedIn(cookie.getValue());
        if (account.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        request.setAttribute("account", account.get());
        return true;
    }
}
