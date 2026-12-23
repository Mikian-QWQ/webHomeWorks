package com.example.classmgmt;

import com.example.classmgmt.classmanage.service.ClassService;
import com.example.classmgmt.message.service.PushService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:notice_login;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always", "classes.super-admin-id=1",
    "push.channel=SIMULATED", "push.retry-initial-delay-ms=3600000",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,"
        + "file:database/07_user_auth.sql,file:database/03_student_no.sql,file:database/04_application.sql,"
        + "file:database/05_push.sql,file:database/06_notice.sql,file:database/08_third_party_auth.sql,"
        + "file:database/09_account_email.sql,file:database/10_class_creator.sql"
})
@AutoConfigureMockMvc
class NoticeLoginTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ClassService classes;
    @Autowired PushService pushes;
    private static final String TOKEN = "X-CSRF-TOKEN";

    private record Login(MockHttpSession session, long id, String csrf) {}

    private long id(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray()).at("/data/id").longValue();
    }

    private Login register(String account, String name) throws Exception {
        var guest = new MockHttpSession();
        var csrf = mvc.perform(get("/api/auth/csrf").session(guest)).andReturn();
        var token = json.readTree(csrf.getResponse().getContentAsByteArray()).at("/data/token").asText();
        var body = json.writeValueAsString(Map.of("account", account, "displayName", name,
            "password", java.util.UUID.randomUUID().toString()));
        long userId = id(mvc.perform(post("/api/auth/register").session(guest).header(TOKEN, token)
            .contentType("application/json").content(body)).andExpect(status().isCreated()));
        var session = (MockHttpSession) mvc.perform(post("/api/auth/login").session(guest).header(TOKEN, token)
            .contentType("application/json").content(body)).andExpect(status().isOk())
            .andReturn().getRequest().getSession(false);
        var context = mvc.perform(get("/api/classes/context").session(session))
            .andExpect(jsonPath("$.data.samples").isEmpty()).andReturn();
        return new Login(session, userId,
            json.readTree(context.getResponse().getContentAsByteArray()).at("/data/csrf").asText());
    }

    @Test
    void registeredUsersJoinReceiveNoticeReadReplyAndLoseAccess() throws Exception {
        var admin = register("class_owner", "班长");
        var student = register("class_member", "同学");
        var created = mvc.perform(post("/api/classes").session(admin.session()).header(TOKEN,admin.csrf())
            .contentType("application/json").content("{\"name\":\"课程班\"}")).andExpect(status().isCreated());
        long classId = id(created);
        String invite = json.readTree(created.andReturn().getResponse().getContentAsByteArray())
            .at("/data/inviteCode").asText();
        String list = "/api/notices?classId=" + classId;
        long applicationId = id(mvc.perform(post("/api/applications").session(student.session())
            .header(TOKEN,student.csrf()).contentType("application/json")
            .content(json.writeValueAsString(Map.of("inviteCode", invite))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("PENDING")));
        mvc.perform(get(list).session(student.session())).andExpect(status().isForbidden());
        mvc.perform(patch("/api/applications/" + applicationId).session(admin.session())
            .header(TOKEN,admin.csrf()).contentType("application/json")
            .content("{\"decision\":\"APPROVED\",\"reason\":\"\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        String body = json.writeValueAsString(Map.of("classId",classId,"title","下周班会","body","请准时参加"));
        long noticeId = id(mvc.perform(post("/api/notices").session(admin.session()).header(TOKEN,admin.csrf())
            .contentType("application/json").content(body)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.author").value("班长")));
        String path = "/api/notices/" + noticeId;
        mvc.perform(get("/api/messages/mine").session(student.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[0].eventType").value("NOTICE"))
            .andExpect(jsonPath("$.data.items[0].eventId").value(noticeId))
            .andExpect(jsonPath("$.data.items[0].recipientId").value(student.id()))
            .andExpect(jsonPath("$.data.items[0].title").value("下周班会"))
            .andExpect(jsonPath("$.data.items[0].content").value("请准时参加"))
            .andExpect(jsonPath("$.data.items[0].status").value("ACCEPTED"));
        pushes.queueNotice(classId, noticeId);
        mvc.perform(get("/api/messages").param("classId", Long.toString(classId)).session(admin.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[?(@.eventType == 'NOTICE')].recipientId",
                org.hamcrest.Matchers.containsInAnyOrder((int) admin.id(), (int) student.id())));
        mvc.perform(get(list).session(student.session())).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.data.unreadCount").value(1));
        mvc.perform(get(path).session(student.session())).andExpect(jsonPath("$.data.classId").value(classId));
        mvc.perform(put(path+"/read").session(student.session()).header(TOKEN,admin.csrf()))
            .andExpect(status().isForbidden());
        mvc.perform(put(path+"/read").session(student.session()).header(TOKEN,student.csrf()))
            .andExpect(status().isOk());
        mvc.perform(get(list).session(student.session())).andExpect(jsonPath("$.data.unreadCount").value(0));
        mvc.perform(post(path+"/replies").session(student.session()).header(TOKEN,student.csrf())
            .contentType("application/json").content("{\"body\":\"收到\"}")).andExpect(status().isCreated());
        mvc.perform(get(path+"/replies").session(admin.session())).andExpect(jsonPath("$.data[0].author").value("同学"));
        classes.removeMember(classId,admin.id(),student.id());
        mvc.perform(get(path).session(student.session())).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(admin.session()).header(TOKEN,admin.csrf()))
            .andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }
}
