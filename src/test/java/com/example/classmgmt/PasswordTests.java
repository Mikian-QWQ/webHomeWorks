package com.example.classmgmt;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:passwords;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=", "classes.creator-ids=",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/07_user_auth.sql,file:database/09_account_email.sql"
})
@AutoConfigureMockMvc
class PasswordTests {
    static class Time extends Clock {
        volatile Instant now = Instant.now();
        void advance(int seconds) { now = now.plusSeconds(seconds); }
        public Instant instant() { return now; }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }

    static class Outbox extends JavaMailSenderImpl {
        final BlockingQueue<SimpleMailMessage> messages = new LinkedBlockingQueue<>();
        boolean fail;
        @Override public void send(SimpleMailMessage... messages) {
            if (fail) throw new MailSendException("private SMTP diagnostics");
            this.messages.addAll(List.of(messages));
        }
        String receive(String email) throws Exception {
            var mail = messages.poll(3, TimeUnit.SECONDS);
            assertNotNull(mail);
            assertArrayEquals(new String[]{email}, mail.getTo());
            var match = Pattern.compile("(?<![0-9])[0-9]{6}(?![0-9])").matcher(mail.getText());
            assertTrue(match.find());
            return match.group();
        }
    }
    @TestConfiguration
    static class Config {
        @Bean @Primary Outbox offline() { return new Outbox(); }
        @Bean Time time() { return new Time(); }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Outbox outbox;
    @Autowired Time clock;
    String account = UUID.randomUUID().toString().substring(0, 8);
    String email = account + "@example.org";
    String original = UUID.randomUUID().toString();
    String next = UUID.randomUUID().toString();
    MockHttpSession guest = new MockHttpSession();

    @BeforeEach void prepare() {
        clock.advance(3601);
        outbox.messages.clear();
        outbox.fail = false;
        outbox.setUsername("sender@example.org");
        outbox.setPassword(UUID.randomUUID().toString());
    }

    ResultActions postAs(MockHttpSession session, String path, Map<String,String> data) throws Exception {
        mvc.perform(get("/api/auth/csrf").session(session)).andExpect(status().isOk());
        return mvc.perform(post("/api/auth/" + path).session(session)
            .header("X-CSRF-TOKEN", session.getAttribute("class.csrf"))
            .contentType("application/json").content(json.writeValueAsBytes(data)));
    }

    MockHttpSession signup() throws Exception {
        return (MockHttpSession) postAs(new MockHttpSession(), "register-and-login",
            Map.of("account", account, "displayName", "同学", "password", original))
            .andExpect(status().isCreated()).andReturn().getRequest().getSession(false);
    }
    ResultActions login(String password) throws Exception {
        return postAs(new MockHttpSession(), "login", Map.of("account", account, "password", password));
    }
    ResultActions requestCode(String address) throws Exception {
        return postAs(guest, "password/code", Map.of("email", address));
    }
    ResultActions reset(String code) throws Exception {
        return postAs(guest, "password/reset", Map.of("email", email, "code", code, "newPassword", next));
    }
    ResultActions sendBind(MockHttpSession session) throws Exception {
        return postAs(session, "email/code", Map.of("email", email.toUpperCase(Locale.ROOT), "currentPassword", original));
    }
    ResultActions bind(MockHttpSession session, String code) throws Exception {
        return postAs(session, "email/bind", Map.of("email", email, "currentPassword", original, "code", code));
    }
    MockHttpSession verified() throws Exception {
        var session = signup();
        sendBind(session).andExpect(status().isOk());
        bind(session, outbox.receive(email)).andExpect(status().isOk());
        clock.advance(60);
        return session;
    }

    @Test void passwordChangeChecksPasswordAndRevokesOtherSessions() throws Exception {
        var own = signup();
        var other = (MockHttpSession) login(original).andReturn().getRequest().getSession(false);
        postAs(own, "password/change", Map.of("currentPassword",next,"newPassword",next))
            .andExpect(status().isBadRequest());
        postAs(own, "password/change", Map.of("currentPassword",original,"newPassword","字".repeat(25)))
            .andExpect(status().isBadRequest());
        postAs(own, "password/change", Map.of("currentPassword",original,"newPassword",next))
            .andExpect(status().isOk());
        assertTrue(own.isInvalid());
        mvc.perform(get("/api/classes").session(other)).andExpect(status().isUnauthorized());
        login(original).andExpect(status().isUnauthorized());
        login(next).andExpect(status().isOk());
    }

    @Test void bindingRequiresPasswordAndOwnershipAndCannotCrossAccounts() throws Exception {
        var own = signup();
        postAs(own, "email/code", Map.of("email",email,"currentPassword",next)).andExpect(status().isBadRequest());
        sendBind(own).andExpect(status().isOk());
        var code = outbox.receive(email);
        account += "_2";
        var other = signup();
        bind(other, code).andExpect(status().isBadRequest());
        reset(code).andExpect(status().isBadRequest());
        bind(own, code).andExpect(status().isOk());
        mvc.perform(get("/api/auth/email").session(own)).andExpect(jsonPath("$.data.bound").value(true));
        clock.advance(60);
        // Ownership must be proved before disclosing a duplicate address.
        sendBind(other).andExpect(status().isOk());
        bind(other, outbox.receive(email)).andExpect(status().isConflict());
    }

    ResultActions sendUnbind(MockHttpSession session) throws Exception {
        return postAs(session, "email/unbind/code", Map.of("currentPassword", original, "email", "ignored@example.org"));
    }

    ResultActions unbind(MockHttpSession session, String code) throws Exception {
        return postAs(session, "email/unbind", Map.of("currentPassword", original, "code", code));
    }

    @Test void unbindRevokesPreviousResetEvenAfterRebinding() throws Exception {
        var own = verified();
        requestCode(email).andExpect(status().isOk());
        var oldReset = outbox.receive(email);
        clock.advance(60);
        sendUnbind(own).andExpect(status().isOk());
        var code = outbox.receive(email);
        unbind(own, code).andExpect(status().isOk());
        mvc.perform(get("/api/auth/email").session(own)).andExpect(jsonPath("$.data.bound").value(false));
        unbind(own, code).andExpect(status().isConflict());
        reset(oldReset).andExpect(status().isBadRequest());
        sendBind(own).andExpect(status().isTooManyRequests());
        clock.advance(60);
        sendBind(own).andExpect(status().isOk());
        bind(own, outbox.receive(email)).andExpect(status().isOk());
        reset(oldReset).andExpect(status().isBadRequest());
        unbind(own, code).andExpect(status().isBadRequest());
        login(original).andExpect(status().isOk());
    }

    @Test void unbindRequiresLoginCsrfPasswordAndOriginalMailbox() throws Exception {
        var own = verified();
        sendUnbind(guest).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/email/unbind").session(own).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        postAs(own, "email/unbind/code", Map.of("currentPassword", next)).andExpect(status().isBadRequest());
        assertTrue(outbox.messages.isEmpty());
        sendUnbind(own).andExpect(status().isOk());
        String code = outbox.receive(email);
        sendUnbind(own).andExpect(status().isTooManyRequests());
        postAs(own, "email/unbind", Map.of("currentPassword", next, "code", code)).andExpect(status().isBadRequest());
        account += "_b";
        unbind(signup(), code).andExpect(status().isConflict());
        unbind(own, code.equals("000000") ? "111111" : "000000").andExpect(status().isBadRequest());
        reset(code).andExpect(status().isBadRequest());
        clock.advance(301);
        unbind(own, code).andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/email").session(own)).andExpect(jsonPath("$.data.bound").value(true));
    }

    @Test void resetIsPrivateSingleUseAndRevokesLogin() throws Exception {
        var own = verified();
        String response = requestCode(email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var code = outbox.receive(email);
        assertFalse(response.contains(code));
        assertEquals(response, requestCode("unknown@example.org").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        requestCode(email).andExpect(status().isTooManyRequests());
        reset(code).andExpect(status().isOk());
        reset(code).andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/me").session(own)).andExpect(status().isUnauthorized());
        login(original).andExpect(status().isUnauthorized());
        login(next).andExpect(status().isOk());
    }

    @Test void fiveWrongAttemptsOrFiveMinutesInvalidateCode() throws Exception {
        verified();
        requestCode(email).andExpect(status().isOk());
        String code = outbox.receive(email);
        String wrong = (code.startsWith("0") ? "1" : "0") + code.substring(1);
        for (int i = 0; i < 5; i++) reset(wrong).andExpect(status().isBadRequest());
        reset(code).andExpect(status().isBadRequest());
        clock.advance(60);
        requestCode(email).andExpect(status().isOk());
        code = outbox.receive(email);
        clock.advance(300);
        reset(code).andExpect(status().isBadRequest());
        login(original).andExpect(status().isOk());
    }

    @Test void passwordChangeInvalidatesOutstandingResetCode() throws Exception {
        var own = verified();
        requestCode(email).andExpect(status().isOk());
        var code = outbox.receive(email);
        postAs(own, "password/change", Map.of("currentPassword",original,"newPassword",next))
            .andExpect(status().isOk());
        reset(code).andExpect(status().isBadRequest());
    }

    @Test void invalidRequestsAndMissingConfigAreSafe() throws Exception {
        mvc.perform(post("/api/auth/password/code").contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        sendBind(guest).andExpect(status().isUnauthorized());
        requestCode("x@example.org\r\nBcc: x@example.org").andExpect(status().isBadRequest());
        outbox.setPassword(null);
        requestCode(email).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("MAIL_NOT_CONFIGURED"));
        signup();
        login(original).andExpect(status().isOk());
    }

    @Test void failedDeliveryDoesNotBindOrLeakDetails() throws Exception {
        var own = signup();
        outbox.fail = true;
        sendBind(own).andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("MAIL_FAILED"))
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private SMTP"))));
        mvc.perform(get("/api/auth/email").session(own)).andExpect(jsonPath("$.data.bound").value(false));
        sendBind(own).andExpect(status().isTooManyRequests());
    }

    @Test void bindingAttemptCannotInvalidateAnExistingReset() throws Exception {
        verified();
        requestCode(email).andExpect(status().isOk());
        var resetCode = outbox.receive(email);
        clock.advance(60);
        account += "_other";
        var other = signup();
        sendBind(other).andExpect(status().isOk());
        reset(resetCode).andExpect(status().isOk());
    }

    @Test void resendBudgetAlsoAppliesToUnknownAddresses() throws Exception {
        for (int attempt = 0; attempt < 6; attempt++) {
            requestCode(email).andExpect(status().isOk());
            clock.advance(60);
        }
        requestCode(email).andExpect(status().isTooManyRequests());
        assertTrue(outbox.messages.isEmpty());
    }

    @Test void resetAndChangeNeverExposeCredentialVersion() throws Exception {
        var own = signup();
        mvc.perform(get("/api/auth/me").session(own)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.passwordVersion").doesNotExist());
        postAs(guest, "password/change", Map.of("currentPassword",original,"newPassword",next))
            .andExpect(status().isUnauthorized());
        postAs(own, "password/change", Map.of("currentPassword",original,"newPassword",original))
            .andExpect(status().isBadRequest());
        login(original).andExpect(status().isOk());
    }
}
