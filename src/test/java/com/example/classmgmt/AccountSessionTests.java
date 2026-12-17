package com.example.classmgmt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:auth;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/07_user_auth.sql"
})
@AutoConfigureMockMvc
class AccountSessionTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    private static final String BODY = """
        {"account":"Test_1","displayName":"同学","password":"TestPass123","role":"ADMIN","userId":99}
        """;

    private ResultActions send(MockHttpSession session, String path, String json) throws Exception {
        mvc.perform(get("/api/auth/csrf").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty());
        return mvc.perform(post("/api/auth/" + path).session(session)
                .header("X-CSRF-TOKEN", session.getAttribute("class.csrf"))
                .contentType("application/json").content(json));
    }

    @Test
    void realSession() throws Exception {
        var guest = new MockHttpSession();
        send(guest, "register", BODY).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.password").doesNotExist());
        assertTrue(db.queryForObject("SELECT password_hash FROM user_account WHERE account='test_1'",
                String.class).startsWith("$2"));
        send(guest, "register", BODY.replace("Test_1","test_1")).andExpect(status().isConflict());
        send(guest, "login", BODY.replace("Pass","Wrong")).andExpect(status().isUnauthorized());
        var login = send(guest, "login", BODY).andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        assertTrue(guest.isInvalid());
        assertNotEquals(guest.getId(), session.getId());
        assertEquals(db.queryForObject("SELECT id FROM user_account WHERE account='test_1'", Long.class),
                session.getAttribute("userId"));
        assertNull(session.getAttribute("role"));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").value("同学"));
        send(session, "logout", "{}").andExpect(status().isOk());
        assertTrue(session.isInvalid());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidRequests() throws Exception {
        mvc.perform(post("/api/auth/register").contentType("application/json").content(BODY))
                .andExpect(status().isForbidden());
        send(new MockHttpSession(), "register", BODY.replace("TestPass123","short"))
                .andExpect(status().isBadRequest());
        send(new MockHttpSession(), "register", BODY.replace("Test_1","bad id"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void publicEntry() throws Exception {
        mvc.perform(get("/user/login.html")).andExpect(status().isOk());
        mvc.perform(get("/user/account.js")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("请先登录"));
    }
    @Test
    void registrationWithLoginRotatesSessionWithoutChangingLegacyRegistration() throws Exception {
        var guest = new MockHttpSession();
        var result = send(guest, "register-and-login", BODY.replace("Test_1", "signup_2"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.account").value("signup_2"))
                .andReturn();
        var loggedIn = (MockHttpSession) result.getRequest().getSession(false);
        assertTrue(guest.isInvalid());
        assertInstanceOf(Long.class, loggedIn.getAttribute("userId"));
        assertNull(loggedIn.getAttribute("class.csrf"));
        mvc.perform(get("/api/auth/me").session(loggedIn)).andExpect(status().isOk());
    }

    @Test
    void csrfFailureDistinguishableFromPermissionDenied() throws Exception {
        var session = new MockHttpSession();
        var version = mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(header().exists("X-Session-Version")).andReturn()
                .getResponse().getHeader("X-Session-Version");
        mvc.perform(get("/api/classes/context").session(session))
                .andExpect(header().string("X-Session-Version", version));
        mvc.perform(post("/api/auth/login").session(session).contentType("application/json").content(BODY))
                .andExpect(status().isForbidden()).andExpect(header().string("X-CSRF-Invalid", "true"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}
