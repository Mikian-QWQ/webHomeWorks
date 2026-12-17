package com.example.classmgmt.user;

import jakarta.servlet.http.*;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SessionService {
    private static final String TOKEN = "class.csrf";
    private static final String VERSION = "auth.version";
    private final HttpServletResponse response;

    public SessionService(HttpServletResponse response) {
        this.response = response;
    }

    public String token(HttpSession session) {
        synchronized (session) {
            if (session.getAttribute(TOKEN) == null)
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            if (session.getAttribute(VERSION) == null)
                session.setAttribute(VERSION, UUID.randomUUID().toString());
            response.setHeader("X-Session-Version", (String) session.getAttribute(VERSION));
            return (String) session.getAttribute(TOKEN);
        }
    }

    public void check(HttpSession session, String value) {
        if (session == null || value == null || !value.equals(session.getAttribute(TOKEN))) {
            response.setHeader("X-CSRF-Invalid", "true");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "会话已变化，请刷新后重试");
        }
    }

    public void reset(HttpSession session) {
        session.removeAttribute(TOKEN);
        session.removeAttribute(VERSION);
    }

    public void login(HttpServletRequest request, long id) {
        request.getSession(false).invalidate();
        request.getSession(true).setAttribute(CurrentUser.KEY, id);
    }
}
