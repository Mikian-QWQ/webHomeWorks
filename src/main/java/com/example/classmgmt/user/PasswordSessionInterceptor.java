package com.example.classmgmt.user;

import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Revoke all existing browser sessions, including GitHub logins, after a password change. */
@Component
public class PasswordSessionInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final AccountService accounts;

    public PasswordSessionInterceptor(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        var session = request.getSession(false);
        try {
            if (session != null && session.getAttribute(CurrentUser.KEY) instanceof Long id
                    && session.getAttribute(SessionService.PASSWORD_VERSION) instanceof String version
                    && !version.equals(AccountService.version(accounts.passwordHash(id)))) {
                session.invalidate();
            }
        } catch (IllegalStateException alreadyLoggedOut) {
            // Another request has invalidated the session.
        } catch (DataAccessException ex) {
            response.setStatus(503);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":\"DATABASE_UNAVAILABLE\",\"message\":\"暂时无法验证登录状态。\"}");
            return false;
        }
        return true;
    }
}
