package com.example.classmgmt.user;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CurrentUser {
    public static final String KEY = "userId";
    private final HttpServletRequest request;

    public CurrentUser(HttpServletRequest request) {
        this.request = request;
    }

    public Long currentUserId() {
        var session = request.getSession(false);
        if (session != null && session.getAttribute(KEY) instanceof Long id) return id;
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
    }
}
