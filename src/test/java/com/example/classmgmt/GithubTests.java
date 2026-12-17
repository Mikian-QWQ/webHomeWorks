package com.example.classmgmt;

import com.example.classmgmt.user.GithubClient;
import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.*;
import org.springframework.web.client.ResourceAccessException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:github;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/07_user_auth.sql,file:database/08_third_party_auth.sql"
})
@AutoConfigureMockMvc
class GithubTests {
    static final String ROOT = "/api/auth/github/";
    static class Time extends Clock {
        Instant now = Instant.EPOCH;
        void tick(int seconds) { now = now.plusSeconds(seconds); }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
    static class Stub implements GithubClient {
        boolean enabled, offline;
        CountDownLatch started, resume;
        Identity user;
        String error;
        public boolean available() { return enabled; }
        public Device start() {
            if (offline) throw new ResourceAccessException("offline");
            return new Device(UUID.randomUUID().toString(), "TEST-ONLY", "https://github.com/login/device", 60, 5);
        }
        public Result poll(String deviceCode) {
            if (started != null) {
                started.countDown();
                try {
                    if (!resume.await(5, TimeUnit.SECONDS)) throw new AssertionError("Poll blocked");
                } catch (InterruptedException ex) {
                    throw new AssertionError(ex);
                }
            }
            return new Result(error, error == null ? user : null);
        }
        public URI authorize(String state, String challenge) { return URI.create("https://github.com/?state=" + state); }
        public Identity callback(String code, String verifier) { return user; }
    }
    @TestConfiguration
    static class Config {
        @Bean @Primary Stub stub() { return new Stub(); }
        @Bean @Primary Time time() { return new Time(); }
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired Stub github;
    @Autowired Time time;
    String password;
    MockHttpSession guest;

    @BeforeEach void init() throws Exception {
        github.started = null;
        github.enabled = true;
        github.offline = false;
        github.error = null;
        github.user = new GithubClient.Identity(203, "sample");
        password = UUID.randomUUID().toString();
        guest = session();
    }

    MockHttpSession session() throws Exception {
        var s = new MockHttpSession();
        mvc.perform(get("/api/auth/csrf").session(s)).andExpect(status().isOk());
        return s;
    }

    ResultActions send(MockHttpSession s, String path, Map<String,?> data) throws Exception {
        return mvc.perform(post("/api/auth/" + path).session(s)
                .header("X-CSRF-TOKEN", s.getAttribute("class.csrf"))
                .contentType("application/json").content(json.writeValueAsBytes(data)));
    }

    JsonNode data(ResultActions response) throws Exception {
        return json.readTree(response.andReturn().getResponse().getContentAsByteArray()).get("data");
    }

    String start(MockHttpSession s) throws Exception {
        var body = data(send(s, "github/device/start", Map.of()).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.deviceCode").doesNotExist())
                .andExpect(jsonPath("$.data.userCode").value("TEST-ONLY")));
        return body.get("ticketId").asText();
    }

    ResultActions poll(MockHttpSession s, String id) throws Exception {
        return send(s, "github/device/poll", Map.of("ticketId", id));
    }

    void pending(MockHttpSession s) throws Exception {
        String ticket = start(s);
        time.tick(5);
        poll(s, ticket).andExpect(jsonPath("$.data.status").value("NEED_BIND"));
        assertNull(s.getAttribute("userId"));
        mvc.perform(get(ROOT + "pending").session(s)).andExpect(jsonPath("$.data.login").value("sample"));
    }

    Map<String,String> credentials(String account) {
        return Map.of("account", account, "password", password, "displayName", "示例");
    }

    @Test void firstRegistrationAndNextScanUseImmutableId() throws Exception {
        github.user = new GithubClient.Identity(204, "sample");
        pending(guest);
        var result = send(guest, "github/register", credentials("new_user")).andExpect(status().isCreated());
        long id = data(result).get("id").asLong();
        assertTrue(guest.isInvalid());
        assertEquals(id, result.andReturn().getRequest().getSession(false).getAttribute("userId"));
        github.user = new GithubClient.Identity(204, "changed");
        var next = session();
        String ticket = start(next);
        time.tick(5);
        var logged = poll(next, ticket).andExpect(jsonPath("$.data.status").value("LOGGED_IN"));
        assertTrue(next.isInvalid());
        assertEquals(id, logged.andReturn().getRequest().getSession(false).getAttribute("userId"));
    }

    @Test void existingAccountRequiresPasswordAndRejectsSecondGithubIdentity() throws Exception {
        github.user = new GithubClient.Identity(205, "sample");
        var body = credentials("old_user");
        send(guest, "register", body).andExpect(status().isCreated());
        pending(guest);
        password = UUID.randomUUID().toString();
        send(guest, "github/bind", credentials("old_user")).andExpect(status().isUnauthorized());
        assertNull(guest.getAttribute("userId"));
        send(guest, "github/bind", body).andExpect(status().isOk());
        var other = session();
        github.user = new GithubClient.Identity(206, "sample");
        pending(other);
        send(other, "github/bind", body).andExpect(status().isConflict());
        assertNull(other.getAttribute("userId"));
    }

    @Test void duplicateBindingRollsBackNewAccount() throws Exception {
        github.user = new GithubClient.Identity(207, "sample");
        var other = session();
        pending(guest);
        pending(other);
        send(guest, "github/register", credentials("winner")).andExpect(status().isCreated());
        send(other, "github/register", credentials("loser")).andExpect(status().isConflict());
        assertNull(other.getAttribute("userId"));
        assertEquals(0, db.queryForObject("select count(*) from user_account where account='loser'", Integer.class));
    }

    @Test void respectsIntervalsSlowDownAndExpiry() throws Exception {
        String id = start(guest);
        poll(guest, id).andExpect(jsonPath("$.data.status").value("PENDING"));
        time.tick(5);
        github.error = "authorization_pending";
        poll(guest, id).andExpect(jsonPath("$.data.status").value("PENDING"));
        time.tick(5);
        github.error = "slow_down";
        poll(guest, id).andExpect(jsonPath("$.data.interval").value(10));
        github.error = null;
        time.tick(6);
        poll(guest, id).andExpect(jsonPath("$.data.status").value("PENDING"));
        time.tick(45);
        poll(guest, id).andExpect(jsonPath("$.data.status").value("EXPIRED"));
        assertNull(guest.getAttribute("userId"));
    }

    @Test void ticketCannotBeStolenReusedOrPolledAfterCancellation() throws Exception {
        var id = start(guest);
        poll(session(), id).andExpect(status().isForbidden());
        send(guest, "github/device/cancel", Map.of("ticketId", id)).andExpect(status().isOk());
        time.tick(5);
        poll(guest, id).andExpect(status().isForbidden());
        for (String err : List.of("access_denied", "expired_token")) {
            github.error = err;
            id = start(guest);
            time.tick(5);
            poll(guest, id).andExpect(jsonPath("$.data.status").value(err.equals("access_denied") ? "DENIED" : "EXPIRED"));
            poll(guest, id).andExpect(status().isForbidden());
        }
        assertNull(guest.getAttribute("userId"));
    }

    @Test void unavailableAndCsrfFailuresKeepGuestAnonymous() throws Exception {
        mvc.perform(post(ROOT + "device/start").session(guest)).andExpect(status().isForbidden());
        github.enabled = false;
        send(guest, "github/device/start", Map.of()).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GITHUB_NOT_CONFIGURED"));
        mvc.perform(get(ROOT + "authorize").session(guest)).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/user/login.html#unavailable"));
        github.enabled = true;
        github.offline = true;
        send(guest, "github/device/start", Map.of()).andExpect(status().isBadGateway());
        assertNull(guest.getAttribute("userId"));
    }

    String authorize() throws Exception {
        return mvc.perform(get(ROOT + "authorize").session(guest)).andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl().split("state=")[1];
    }

    ResultActions callback(String state) throws Exception {
        return mvc.perform(get(ROOT + "callback").session(guest).param("state", state)
                .param("code", UUID.randomUUID().toString()));
    }

    @Test void callbackUsesOneTimeStateAndSameBindingService() throws Exception {
        github.user = new GithubClient.Identity(208, "sample");
        String state = authorize();
        callback(state).andExpect(redirectedUrl("/user/login.html#bind"));
        callback(state).andExpect(redirectedUrl("/user/login.html#expired"));
        assertNull(guest.getAttribute("userId"));
        var result = send(guest, "github/register", credentials("oauth_user")).andExpect(status().isCreated());
        var id = data(result).get("id").asLong();
        guest = session();
        var login = callback(authorize()).andExpect(redirectedUrl("/#classes"));
        assertEquals(id, login.andReturn().getRequest().getSession(false).getAttribute("userId"));
    }

    @Test void invalidExpiredOrDeniedCallbackDoesNotLogin() throws Exception {
        callback(authorize() + "x").andExpect(redirectedUrl("/user/login.html#expired"));
        var state = authorize();
        time.tick(601);
        callback(state).andExpect(redirectedUrl("/user/login.html#expired"));
        mvc.perform(get(ROOT + "callback").session(guest).param("state", authorize()).param("error", "access_denied"))
                .andExpect(redirectedUrl("/user/login.html#denied"));
        assertNull(guest.getAttribute("userId"));
    }

    @Test void expiredOrCancelledPendingIdentityCannotBeBound() throws Exception {
        pending(guest);
        time.tick(601);
        send(guest, "github/bind", credentials("unused")).andExpect(status().isGone());
        pending(guest);
        send(guest, "github/cancel", Map.of()).andExpect(status().isOk());
        send(guest, "github/register", credentials("unused")).andExpect(status().isGone());
        assertNull(guest.getAttribute("userId"));
    }

    @Test void cancellationWinsOverInFlightPollAndConcurrentPollCannotLogin() throws Exception {
        github.user = new GithubClient.Identity(209, "sample");
        pending(guest);
        send(guest, "github/register", credentials("racing")).andExpect(status().isCreated());
        guest = session();
        var id = start(guest);
        github.started = new CountDownLatch(1);
        github.resume = new CountDownLatch(1);
        time.tick(5);
        var worker = Executors.newSingleThreadExecutor();
        try {
            var response = worker.submit(() -> poll(guest, id));
            assertTrue(github.started.await(3, TimeUnit.SECONDS));
            time.tick(6);
            poll(guest, id).andExpect(jsonPath("$.data.status").value("PENDING"));
            send(guest, "github/device/cancel", Map.of("ticketId", id)).andExpect(status().isOk());
            github.resume.countDown();
            response.get(3, TimeUnit.SECONDS).andExpect(status().isForbidden());
            assertNull(guest.getAttribute("userId"));
        } finally {
            github.resume.countDown();
            worker.shutdownNow();
        }
    }

    @Test void missingMappingTableLeavesPasswordSignInOperational() throws Exception {
        db.execute("ALTER TABLE third_party_account RENAME TO hidden_bindings");
        try {
            String id = start(guest);
            time.tick(5);
            poll(guest, id).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"));
            assertNull(guest.getAttribute("userId"));
            send(guest, "register", credentials("independent")).andExpect(status().isCreated());
            send(guest, "login", credentials("independent")).andExpect(status().isOk());
        } finally {
            db.execute("ALTER TABLE hidden_bindings RENAME TO third_party_account");
        }
    }
}
