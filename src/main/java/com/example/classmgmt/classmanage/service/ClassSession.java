package com.example.classmgmt.classmanage.service;

import com.example.classmgmt.classmanage.entity.ClassModels.Identity;
import com.example.classmgmt.classmanage.mapper.ManagementMapper;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import com.example.classmgmt.user.SessionService;
import org.springframework.core.env.Environment;
import com.example.classmgmt.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ClassSession {
    private final SessionService sessions;
    private static final String DEMO_ID = "class.demoId";
    private static final List<Identity> SAMPLES = List.of(
        new Identity(1L, "甲班管理员", null), new Identity(2L, "乙班管理员", null),
        new Identity(3L, "待入班同学", null), new Identity(4L, "甲班同学", null));
    private final boolean local;
    private final HttpSession session;
    private final ManagementMapper mapper;

    public ClassSession(Environment environment, HttpSession session, ManagementMapper mapper, SessionService sessions) {
        this.sessions = sessions;
        this.local = environment.matchesProfiles("local & !prod & !production")
                && environment.getProperty("classes.demo-identities", Boolean.class, false);
        this.session = session;
        this.mapper = mapper;
    }

    public List<Identity> samples() {
        if (!local || session.getAttribute(CurrentUser.KEY) != null) return List.of();
        return SAMPLES.stream().filter(i -> i.equals(mapper.identity(i.id()))).toList();
    }

    public boolean signedIn() {
        return session.getAttribute(CurrentUser.KEY) instanceof Long;
    }

    public Identity current() {
        Object authenticated = session.getAttribute(CurrentUser.KEY);
        if (authenticated != null) return authenticated instanceof Long id ? mapper.identity(id) : null;
        if (local && session.getAttribute(DEMO_ID) instanceof Long id) {
            Identity user = mapper.identity(id);
            if (user != null && SAMPLES.contains(user)) return user;
        }
        return null;
    }

    public Long currentUserId() {
        Identity user = current();
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                local ? "请先登录或选择本地测试身份。" : "请先登录。");
        }
        return user.id();
    }

    public void selectSample(long id) {
        if (samples().stream().noneMatch(i -> i.id() == id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该测试身份不可用。");
        }
        session.setAttribute(DEMO_ID, id);
        sessions.reset(session);
    }

    public String token() {
        return sessions.token(session);
    }

    public void checkToken(String value) {
        sessions.check(session, value);
    }
}
