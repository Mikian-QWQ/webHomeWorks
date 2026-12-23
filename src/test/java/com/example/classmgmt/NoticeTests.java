package com.example.classmgmt;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:notices;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "spring.sql.init.mode=always",
    "push.channel=SIMULATED", "push.retry-initial-delay-ms=3600000", "classes.super-admin-id=2",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,"
        + "file:database/07_user_auth.sql,file:database/03_student_no.sql,file:database/04_application.sql,"
        + "file:database/05_push.sql,file:database/06_notice.sql,file:database/08_third_party_auth.sql,"
        + "file:database/09_account_email.sql,file:database/10_class_creator.sql",
    "spring.sql.init.data-locations=file:database/local/01_demo.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class NoticeTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    private final MockHttpSession session = new MockHttpSession();
    private static final String API = "/api/notices";
    private static final String LIST = API + "?classId=12";
    private static final String HEADER = "X-CSRF-TOKEN";
    private static final String POST = "{\"classId\":12,\"title\":\"班会\",\"body\":\"周五\",\"authorId\":2}";

    private String login(long id) throws Exception {
        session.setAttribute("userId", id);
        var response = mvc.perform(get("/api/classes/context").session(session)).andExpect(status().isOk());
        return json.readTree(response.andReturn().getResponse().getContentAsByteArray()).at("/data/csrf").asText();
    }

    private long publish() throws Exception {
        var response = mvc.perform(post(API).session(session).header(HEADER, login(1))
                .contentType("application/json").content(POST))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.author").value("甲班管理员"))
            .andExpect(jsonPath("$.data.time").isNotEmpty());
        return json.readTree(response.andReturn().getResponse().getContentAsByteArray()).at("/data/id").asLong();
    }

    @Test @Transactional
    void independentReadsAndReplies() throws Exception {
        long id = publish();
        String path = API + "/" + id;
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM notice_event WHERE class_id=12 AND notice_id=? AND handed_off_at IS NOT NULL", Integer.class,id));
        mvc.perform(get(LIST).session(session)).andExpect(jsonPath("$.data.unreadCount").value(0));
        String csrf = login(4);
        mvc.perform(get(LIST).session(session)).andExpect(jsonPath("$.data.unreadCount").value(1))
            .andExpect(jsonPath("$.data.items[0].unread").value(true));
        mvc.perform(get(path).session(session)).andExpect(jsonPath("$.data.body").value("周五"));
        mvc.perform(put(path+"/read").session(session)).andExpect(status().isForbidden());
        for (int i=0; i<2; i++) {
            mvc.perform(put(path+"/read").session(session).header(HEADER,csrf)).andExpect(status().isOk());
        }
        assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM notice_read WHERE notice_id=?",Integer.class,id));
        mvc.perform(get(LIST+"&unread=true").session(session)).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(post(path+"/replies").session(session).header(HEADER,csrf).contentType("application/json")
            .content("{\"body\":\" 收到 \",\"authorId\":1}")).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.author").value("甲班同学"));
        login(1);
        mvc.perform(get(path+"/replies").session(session)).andExpect(jsonPath("$.data[0].body").value("收到"));
        mvc.perform(get(LIST).session(session)).andExpect(jsonPath("$.data.items[0].replyCount").value(1));
    }

    @Test @Transactional
    void checkMembershipForEveryRequest() throws Exception {
        mvc.perform(get(LIST)).andExpect(status().isUnauthorized());
        String path = API + "/" + publish();
        mvc.perform(post(API).session(session).contentType("application/json").content(POST)).andExpect(status().isForbidden());
        mvc.perform(post(API).session(session).header(HEADER,login(4)).contentType("application/json").content(POST))
            .andExpect(status().isForbidden());
        mvc.perform(delete("/api/classes/12/members/4").session(session).header(HEADER,login(1)))
            .andExpect(status().is2xxSuccessful());
        for (long actor : new long[]{4,2}) {
            String token=login(actor);
            mvc.perform(get(LIST).session(session)).andExpect(status().isForbidden());
            mvc.perform(get(path+"?classId=13").session(session)).andExpect(status().isForbidden());
            mvc.perform(get(path+"/replies").session(session)).andExpect(status().isForbidden());
            mvc.perform(put(path+"/read").session(session).header(HEADER, token)).andExpect(status().isForbidden());
            mvc.perform(post(path+"/replies").session(session).header(HEADER, token).contentType("application/json")
                .content("{\"body\":\"收到\"}")).andExpect(status().isForbidden());
        }
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM notice_reply",Integer.class));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM notice_read",Integer.class));
    }

    @Test @Transactional
    void classRoleAndMembershipControlPublishingAndRecipients() throws Exception {
        String root = login(2);
        mvc.perform(get(LIST).session(session)).andExpect(status().isForbidden());
        mvc.perform(post(API).session(session).header(HEADER,root).contentType("application/json").content(POST))
            .andExpect(status().isForbidden());
        String member = "/api/admin/classes/12/members/4";
        mvc.perform(put(member).session(session).header(HEADER,root).contentType("application/json")
            .content("{\"role\":\"ADMIN\"}")).andExpect(status().isOk());
        mvc.perform(post(API).session(session).header(HEADER,login(4)).contentType("application/json").content(POST))
            .andExpect(status().isCreated());
        mvc.perform(put(member).session(session).header(HEADER,login(2)).contentType("application/json")
            .content("{\"role\":\"MEMBER\"}")).andExpect(status().isOk());
        String token = login(4);
        mvc.perform(post(API).session(session).header(HEADER,token).contentType("application/json").content(POST))
            .andExpect(status().isForbidden());
        mvc.perform(get(LIST).session(session)).andExpect(status().isOk());
        mvc.perform(delete("/api/classes/12/membership").session(session).header(HEADER,token))
            .andExpect(status().isOk());
        mvc.perform(get(LIST).session(session)).andExpect(status().isForbidden());
        long id = publish();
        assertEquals(java.util.List.of(1L), db.queryForList(
            "SELECT recipient_id FROM push_log WHERE event_type='NOTICE' AND event_id=?", Long.class, id));
    }

    @Test @Transactional
    void accountDeletionKeepsHistoryUntilClassIsDissolved() throws Exception {
        db.update("UPDATE user_account SET account='owner', password_hash='hash' WHERE id=1");
        String path = API + "/" + publish();
        mvc.perform(post(path+"/replies").session(session).header(HEADER,login(1))
            .contentType("application/json").content("{\"body\":\"补充说明\"}")).andExpect(status().isCreated());
        mvc.perform(put(path+"/read").session(session).header(HEADER,login(4))).andExpect(status().isOk());
        String root = login(2);
        mvc.perform(put("/api/admin/classes/12/members/4").session(session).header(HEADER,root)
            .contentType("application/json").content("{\"role\":\"ADMIN\"}")).andExpect(status().isOk());
        mvc.perform(delete("/api/admin/users/1").session(session).header(HEADER,root)
            .contentType("application/json").content("{\"account\":\"owner\"}")).andExpect(status().isOk());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM notice_read WHERE user_id=1", Integer.class));
        login(4);
        mvc.perform(get(LIST).session(session)).andExpect(jsonPath("$.data.items[0].author").value("已注销用户"))
            .andExpect(jsonPath("$.data.unreadCount").value(0));
        mvc.perform(get(path).session(session)).andExpect(jsonPath("$.data.author").value("已注销用户"))
            .andExpect(jsonPath("$.data.body").value("周五"));
        mvc.perform(get(path+"/replies").session(session)).andExpect(jsonPath("$.data[0].author").value("已注销用户"))
            .andExpect(jsonPath("$.data[0].body").value("补充说明"));
        mvc.perform(delete("/api/admin/classes/12").session(session).header(HEADER,login(2))
            .contentType("application/json").content("{\"name\":\"软件工程甲班\"}")).andExpect(status().isOk());
        mvc.perform(get(path).session(session)).andExpect(status().isNotFound());
        for (String table : new String[]{"notice", "notice_reply", "notice_read", "notice_event"}) {
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class), table);
        }
    }

    @Test @Transactional
    void pageAndValidate() throws Exception {
        long first = publish();
        publish();
        mvc.perform(get(LIST+"&page=2&size=1").session(session)).andExpect(jsonPath("$.data.total").value(2))
            .andExpect(jsonPath("$.data.items[0].id").value(first));
        mvc.perform(get(LIST+"&size=51").session(session)).andExpect(status().isBadRequest());
        mvc.perform(get(API+"/99999").session(session)).andExpect(status().isNotFound());
        for (String bad : new String[]{"   ","字".repeat(301)}) {
            mvc.perform(post(API+"/"+first+"/replies").session(session).header(HEADER,login(4))
                .contentType("application/json").content(json.writeValueAsString(Map.of("body",bad))))
                .andExpect(status().isBadRequest());
            mvc.perform(post(API).session(session).header(HEADER,login(1)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("title",bad,"body","通知","classId",12))))
                .andExpect(status().isBadRequest());
        }
    }

    @Test
    void pushTaskFailureRollsBackPublication() throws Exception {
        db.execute("ALTER TABLE push_log ADD CONSTRAINT fail_notice_push CHECK (event_type <> 'NOTICE')");
        try {
            mvc.perform(post(API).session(session).header(HEADER,login(1)).contentType("application/json").content(POST))
                .andExpect(status().isServiceUnavailable());
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM notice", Integer.class));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM notice_read", Integer.class));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM notice_event", Integer.class));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM push_log", Integer.class));
        } finally {
            db.execute("ALTER TABLE push_log DROP CONSTRAINT fail_notice_push");
        }
    }

    @Test
    void eventWriteFailureRollsBackPublication() throws Exception {
        db.execute("ALTER TABLE notice_event ADD CONSTRAINT test_fail CHECK (class_id <> 12)");
        try {
            mvc.perform(post(API).session(session).header(HEADER,login(1)).contentType("application/json").content(POST))
                .andExpect(status().isServiceUnavailable());
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM notice",Integer.class));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM notice_read",Integer.class));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM push_log",Integer.class));
        } finally {
            db.execute("ALTER TABLE notice_event DROP CONSTRAINT test_fail");
        }
    }
}
