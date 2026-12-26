package com.example.classmgmt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:applications;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "classes.creator-ids=1,2",
    "server.servlet.encoding.force-response=true",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,"
        + "file:database/03_student_no.sql,file:database/04_application.sql,file:database/05_push.sql,"
        + "file:database/07_user_auth.sql",
    "spring.sql.init.data-locations=file:database/local/01_demo.sql,file:database/local/02_student_no.sql",
    "push.channel=SIMULATED",
    "push.retry-initial-delay-ms=3600000",
    "push.retry-interval-ms=3600000"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class ApplicationWorkflowTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired com.example.classmgmt.message.service.PushService pushes;

    private record Actor(MockHttpSession session, String csrf) {
    }

    @BeforeEach
    void resetApplicationData() {
        jdbc.update("DELETE FROM push_log");
        jdbc.update("DELETE FROM class_application");
        jdbc.update("DELETE FROM class_member WHERE user_id = 3");
    }

    private Actor actor(long userId) throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", userId);
        String body = mvc.perform(get("/api/classes/context").session(session))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Actor(session, json.readTree(body).at("/data/csrf").asText());
    }

    private long apply(Actor applicant, String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/applications")
                .session(applicant.session()).header("X-CSRF-TOKEN", applicant.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("inviteCode", code))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("PENDING"))
            .andReturn();
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/id").asLong();
    }

    private String decisionJson(String decision, String reason) throws Exception {
        return json.writeValueAsString(java.util.Map.of("decision", decision, "reason", reason));
    }

    @Test
    void applyChecksLoginInviteMembershipAndDuplicatePending() throws Exception {
        mvc.perform(post("/api/applications").contentType(MediaType.APPLICATION_JSON)
                .content("{\"inviteCode\":\"A7K29\"}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/applications/mine")).andExpect(status().isUnauthorized());

        Actor applicant = actor(3);
        mvc.perform(get("/api/applications/preview").param("inviteCode", "a7k29")
                .session(applicant.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(12))
            .andExpect(jsonPath("$.data.name").value("软件工程甲班"));
        mvc.perform(get("/api/applications/preview").param("inviteCode", "NOPE")
                .session(applicant.session()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_INVITE_CODE"));

        Actor alreadyMember = actor(4);
        mvc.perform(post("/api/applications").session(alreadyMember.session())
                .header("X-CSRF-TOKEN", alreadyMember.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inviteCode\":\"A7K29\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ALREADY_MEMBER"));

        long id = apply(applicant, "A7K29");
        mvc.perform(post("/api/applications").session(applicant.session())
                .header("X-CSRF-TOKEN", applicant.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inviteCode\":\"A7K29\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PENDING_EXISTS"));
        mvc.perform(post("/api/applications").session(applicant.session())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inviteCode\":\"A7K29\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/applications/mine").session(applicant.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].id").value(id))
            .andExpect(jsonPath("$.data[0].className").value("软件工程甲班"))
            .andExpect(jsonPath("$.data[0].status").value("PENDING"));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM class_application WHERE class_id=12 AND applicant_id=3 AND status='PENDING'",
            Integer.class));
    }

    @Test
    void onlyCurrentClassAdminCanListOrReview() throws Exception {
        Actor applicant = actor(3);
        long id = apply(applicant, "A7K29");
        Actor member = actor(4);
        Actor otherClassAdmin = actor(2);

        mvc.perform(get("/api/applications").param("classId", "12").session(member.session()))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/applications").param("classId", "12").session(otherClassAdmin.session()))
            .andExpect(status().isForbidden());
        mvc.perform(patch("/api/applications/" + id).session(otherClassAdmin.session())
                .header("X-CSRF-TOKEN", otherClassAdmin.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("APPROVED", "")))
            .andExpect(status().isForbidden());
        mvc.perform(patch("/api/applications/" + id).session(member.session())
                .header("X-CSRF-TOKEN", member.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("APPROVED", "")))
            .andExpect(status().isForbidden());

        Actor admin = actor(1);
        mvc.perform(patch("/api/applications/" + id).session(admin.session())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("APPROVED", "")))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/applications").param("classId", "12").param("status", "BAD")
                .session(admin.session()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_STATUS"));
        assertEquals("PENDING", jdbc.queryForObject(
            "SELECT status FROM class_application WHERE id = ?", String.class, id));
        assertEquals(0, jdbc.queryForObject(
            "SELECT COUNT(*) FROM class_member WHERE class_id=12 AND user_id=3", Integer.class));
    }

    @Test
    void approvalAddsMemberSendsNotificationAndIsIdempotent() throws Exception {
        Actor applicant = actor(3);
        long id = apply(applicant, "A7K29");
        Actor admin = actor(1);

        mvc.perform(get("/api/applications").param("classId", "12").param("status", "PENDING")
                .session(admin.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(1))
            .andExpect(jsonPath("$.data.items[0].applicantName").value("待入班同学"))
            .andExpect(jsonPath("$.data.items[0].studentNo").value("DEMO-003"));
        mvc.perform(patch("/api/applications/" + id).session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("APPROVED", "欢迎加入")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("APPROVED"))
            .andExpect(jsonPath("$.data.reviewerName").value("甲班管理员"))
            .andExpect(jsonPath("$.data.reason").value("欢迎加入"));

        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM class_member WHERE class_id=12 AND user_id=3", Integer.class));
        assertEquals("APPLICATION_RESULT", jdbc.queryForObject(
            "SELECT event_type FROM push_log WHERE recipient_id=3", String.class));
        assertEquals("ACCEPTED", jdbc.queryForObject(
            "SELECT status FROM push_log WHERE recipient_id=3", String.class));
        assertEquals(1, jdbc.queryForObject(
            "SELECT attempts FROM push_log WHERE recipient_id=3", Integer.class));
        assertTrue(jdbc.queryForObject(
            "SELECT content FROM push_log WHERE recipient_id=3", String.class).contains("欢迎加入"));

        mvc.perform(patch("/api/applications/" + id).session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("APPROVED", "再次点击")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("APPROVED"));
        mvc.perform(patch("/api/applications/" + id).session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("REJECTED", "已通过后不能改")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ALREADY_REVIEWED"));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM class_member WHERE class_id=12 AND user_id=3", Integer.class));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM push_log WHERE recipient_id=3", Integer.class));
        mvc.perform(get("/api/classes").session(applicant.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(12));
    }

    @Test
    void rejectionStoresReasonKeepsHistoryAndAllowsReapply() throws Exception {
        Actor applicant = actor(3);
        long firstId = apply(applicant, "A7K29");
        Actor admin = actor(1);

        mvc.perform(patch("/api/applications/" + firstId).session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("REJECTED", "  ")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        mvc.perform(patch("/api/applications/" + firstId).session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("REJECTED", "学号信息不完整")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("REJECTED"))
            .andExpect(jsonPath("$.data.reason").value("学号信息不完整"));
        assertEquals(0, jdbc.queryForObject(
            "SELECT COUNT(*) FROM class_member WHERE class_id=12 AND user_id=3", Integer.class));
        assertEquals("入班申请未通过", jdbc.queryForObject(
            "SELECT title FROM push_log WHERE recipient_id=3", String.class));
        assertTrue(jdbc.queryForObject(
            "SELECT content FROM push_log WHERE recipient_id=3", String.class).contains("学号信息不完整"));

        long secondId = apply(applicant, "A7K29");
        assertNotEquals(firstId, secondId);
        mvc.perform(get("/api/applications/mine").session(applicant.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get("/api/applications").param("classId", "12").param("status", "REJECTED")
                .session(admin.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(1))
            .andExpect(jsonPath("$.data.items[0].id").value(firstId));
    }

    @Test
    void approvalRollsBackWhenMembershipWriteFails() throws Exception {
        Actor applicant = actor(3);
        long id = apply(applicant, "A7K29");
        Actor admin = actor(1);
        jdbc.execute("ALTER TABLE class_member ADD CONSTRAINT test_reject_user3 CHECK (user_id <> 3)");
        try {
            mvc.perform(patch("/api/applications/" + id).session(admin.session())
                    .header("X-CSRF-TOKEN", admin.csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(decisionJson("APPROVED", "")))
                .andExpect(status().isServiceUnavailable());
            assertEquals("PENDING", jdbc.queryForObject(
                "SELECT status FROM class_application WHERE id = ?", String.class, id));
            assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM class_member WHERE class_id=12 AND user_id=3", Integer.class));
            assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM push_log WHERE event_type='APPLICATION_RESULT' AND event_id=?",
                Integer.class, id));
        } finally {
            jdbc.execute("ALTER TABLE class_member DROP CONSTRAINT test_reject_user3");
        }
        mvc.perform(patch("/api/applications/" + id).session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson("APPROVED", "")))
            .andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM class_member WHERE class_id=12 AND user_id=3", Integer.class));
    }

    @Test
    void noticeReminderCreatesOneTaskPerMemberAndDeduplicates() throws Exception {
        pushes.queueNotice(12L, 900L, "周五班会", "周五下午四点，机房。");
        assertEquals(2, jdbc.queryForObject(
            "SELECT COUNT(*) FROM push_log WHERE event_type='NOTICE' AND event_id=900", Integer.class));
        assertEquals(2, jdbc.queryForObject(
            "SELECT COUNT(*) FROM push_log WHERE event_type='NOTICE' AND status='ACCEPTED'", Integer.class));
        assertEquals("周五班会", jdbc.queryForObject(
            "SELECT title FROM push_log WHERE event_type='NOTICE' AND event_id=900 AND recipient_id=1",
            String.class));
        pushes.queueNotice(12L, 900L, "周五班会", "周五下午四点，机房。");
        pushes.queueNotice(12L, 900L, "重复事件", "不应新增");
        assertEquals(2, jdbc.queryForObject(
            "SELECT COUNT(*) FROM push_log WHERE event_type='NOTICE' AND event_id=900", Integer.class));
    }

    @Test
    void modulePagesAndAssetsAreServed() throws Exception {
        for (String path : new String[]{
            "/application/join.html", "/application/audit.html", "/application/join.js",
            "/application/audit.js", "/application/app.css", "/message/messages.html",
            "/message/messages.js", "/common/session.js"}) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
        mvc.perform(get("/index.html"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                .string(org.hamcrest.Matchers.containsString("/application/join.html")));
        for (String page : new String[]{
            "/index.html", "/application/join.html", "/application/audit.html",
            "/message/messages.html"}) {
            mvc.perform(get(page))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                    .string(org.hamcrest.Matchers.containsString("class=\"inbox-link\"")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                    .string(org.hamcrest.Matchers.containsString("href=\"/message/messages.html\"")));
        }
        mvc.perform(get("/message/messages.html"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                .string(org.hamcrest.Matchers.containsString("我的收件箱")))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("模拟渠道"))));
    }

    @Test
    void registeredAccountCanApplyThroughRealLoginSession() throws Exception {
        MockHttpSession guest = new MockHttpSession();
        mvc.perform(get("/api/auth/csrf").session(guest)).andExpect(status().isOk());
        String token = (String) guest.getAttribute("class.csrf");
        String password = "ApplyPass123";
        mvc.perform(post("/api/auth/register").session(guest).header("X-CSRF-TOKEN", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"account\":\"applyuser\",\"displayName\":\"新同学\",\"password\":\"" + password + "\"}"))
            .andExpect(status().isCreated());
        MvcResult login = mvc.perform(post("/api/auth/login").session(guest).header("X-CSRF-TOKEN", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"account\":\"applyuser\",\"password\":\"" + password + "\"}"))
            .andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        MvcResult context = mvc.perform(get("/api/classes/context").session(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.user.displayName").value("新同学"))
            .andReturn();
        String csrf = json.readTree(context.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/csrf").asText();
        mvc.perform(post("/api/applications").session(session).header("X-CSRF-TOKEN", csrf)
                .contentType(MediaType.APPLICATION_JSON).content("{\"inviteCode\":\"A7K29\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.classId").value(12))
            .andExpect(jsonPath("$.data.status").value("PENDING"));
        mvc.perform(get("/api/applications/mine").session(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));
    }
}
