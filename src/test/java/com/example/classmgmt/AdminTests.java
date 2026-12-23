package com.example.classmgmt;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:admin;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always", "classes.super-admin-id=1", "classes.creator-ids=3",
    "classes.demo-identities=true",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,"
        + "file:database/07_user_auth.sql,file:database/03_student_no.sql,file:database/04_application.sql,"
        + "file:database/05_push.sql,file:database/08_third_party_auth.sql,file:database/09_account_email.sql,"
        + "file:database/10_class_creator.sql"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class AdminTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    private static final String CLASS = "/api/admin/classes/12";
    private static final String GRANT = "/api/admin/users/3/creation";
    private static final String STUDENT = "/api/admin/users/3";
    private static final String CONFIRM_STUDENT = "{\"account\":\"student\"}";
    private static final String LEAVE = "/api/classes/12/membership";
    private static final String CONFIRM = "{\"name\":\"甲班\"}";
    private final MockHttpSession root = login(1), teacher = login(2), student = login(3);

    private MockHttpSession login(long id) {
        var session = new MockHttpSession();
        session.setAttribute("userId", id);
        return session;
    }

    @BeforeEach
    void seed() throws Exception {
        // Let each HTTP request commit or roll back independently, as it does in the running app.
        for (var table : new String[]{"class_creator", "push_log", "class_application", "class_member",
                "class_info", "account_email", "third_party_account", "user_account"})
            db.update("DELETE FROM " + table);
        db.update("""
            INSERT INTO user_account(id,display_name,account,password_hash) VALUES
            (1,'甲班管理员','super','hash'),(2,'教师','teacher','hash'),(3,'学生','student','hash')
            """);
        db.update("INSERT INTO class_info(id,name,invite_code,creator_id) VALUES (12,'甲班','ABC',2),(13,'甲班','DEF',2)");
        db.update("INSERT INTO class_member VALUES (12,2,'ADMIN'),(12,3,'MEMBER'),(13,2,'ADMIN'),(13,3,'MEMBER')");
        db.update("""
            INSERT INTO class_application(id,class_id,applicant_id,status) VALUES
            (1,12,3,'APPROVED'),(2,12,1,'PENDING'),(3,13,3,'APPROVED')
            """);
        db.update("""
            INSERT INTO push_log(event_type,event_id,class_id,recipient_id,channel,title,content,status,dedupe_key) VALUES
            ('APPLICATION_RESULT',1,12,3,'SIMULATED','ok','ok','ACCEPTED','one'),
            ('NOTICE',2,12,3,'SIMULATED','test','test','RETRY','two'),
            ('APPLICATION_RESULT',3,13,3,'SIMULATED','ok','ok','ACCEPTED','three')
            """);
        for (var session : new MockHttpSession[]{root, teacher, student})
            mvc.perform(get("/api/classes/context").session(session)).andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder as(MockHttpSession user, MockHttpServletRequestBuilder request, String body) {
        return request.session(user).header("X-CSRF-TOKEN", user.getAttribute("class.csrf"))
            .contentType("application/json").content(body);
    }

    @Test
    void onlySignedInSuperAdminCanManage() throws Exception {
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users").session(teacher)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/classes").session(student)).andExpect(status().isForbidden());
        mvc.perform(get(CLASS + "/members").session(teacher)).andExpect(status().isForbidden());
        mvc.perform(as(teacher, delete(CLASS), CONFIRM)).andExpect(status().isForbidden());
        mvc.perform(as(student, put(GRANT), "{\"allowed\":true}")).andExpect(status().isForbidden());
        mvc.perform(delete(CLASS).session(root).contentType("application/json").content(CONFIRM))
            .andExpect(status().isForbidden());
        mvc.perform(put(GRANT).session(root).contentType("application/json").content("{\"allowed\":true}"))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users").sessionAttr("class.demoId", 1L)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/classes/context").sessionAttr("class.demoId", 1L))
            .andExpect(jsonPath("$.data.superAdmin").value(false)).andExpect(jsonPath("$.data.canCreate").value(false));
        mvc.perform(get("/api/classes/context").session(root))
            .andExpect(jsonPath("$.data.superAdmin").value(true)).andExpect(jsonPath("$.data.canCreate").value(true));
        mvc.perform(get("/api/admin/users").session(root)).andExpect(jsonPath("$.data.length()").value(3))
            .andExpect(jsonPath("$.data[0].account").value("super"))
            .andExpect(jsonPath("$.data[0].passwordHash").doesNotExist());
    }

    @Test
    void deletionRequiresSuperAdminCsrfAndExactLocalAccount() throws Exception {
        db.update("INSERT INTO user_account(id,display_name) VALUES (4,'演示')");
        mvc.perform(delete(STUDENT).contentType("application/json").content(CONFIRM_STUDENT))
            .andExpect(status().isUnauthorized());
        mvc.perform(as(teacher, delete(STUDENT), CONFIRM_STUDENT)).andExpect(status().isForbidden());
        mvc.perform(delete(STUDENT).session(root).contentType("application/json").content(CONFIRM_STUDENT))
            .andExpect(status().isForbidden());
        mvc.perform(as(root, delete(STUDENT), "{}")).andExpect(status().isBadRequest());
        mvc.perform(as(root, delete(STUDENT), "{\"account\":\"学生\"}")).andExpect(status().isConflict());
        mvc.perform(as(root, delete(STUDENT), "{\"account\":\"Student\"}")).andExpect(status().isConflict());
        mvc.perform(as(root, delete("/api/admin/users/1"), "{\"account\":\"super\"}")).andExpect(status().isConflict());
        mvc.perform(as(root, delete("/api/admin/users/4"), CONFIRM_STUDENT)).andExpect(status().isNotFound());
        assertEquals(4, count("user_account", "id > 0"));
    }

    @Test
    void deletingAccountCleansOnlyItsDataAndExpiresExistingLogin() throws Exception {
        db.update("UPDATE user_account SET password_hash=? WHERE id=3", new BCryptPasswordEncoder().encode("TestPassword123"));
        var session = (MockHttpSession) mvc.perform(as(student, post("/api/auth/login"),
                "{\"account\":\"student\",\"password\":\"TestPassword123\"}"))
            .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk());
        db.update("INSERT INTO class_creator(user_id) VALUES (3)");
        db.update("INSERT INTO account_email(user_id,email) VALUES (3,'student@example.test')");
        db.update("INSERT INTO third_party_account(user_id,provider,provider_user_id,provider_login) VALUES (3,'github','42','test')");
        db.update("UPDATE class_application SET reviewer_id=3,status='APPROVED' WHERE id=2");
        db.update("UPDATE push_log SET recipient_id=1 WHERE dedupe_key='two'");
        mvc.perform(as(root, delete(STUDENT), CONFIRM_STUDENT)).andExpect(status().isOk());
        mvc.perform(as(root, delete(STUDENT), CONFIRM_STUDENT)).andExpect(status().isNotFound());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        for (var table : new String[]{"class_creator", "class_member", "account_email", "third_party_account"})
            assertEquals(0, count(table, "user_id=3"));
        assertEquals(0, count("class_application", "applicant_id=3"));
        assertEquals(1, count("class_application", "id=2 AND reviewer_id IS NULL AND status='APPROVED'"));
        assertEquals(0, count("push_log", "recipient_id=3"));
        assertEquals(1, count("push_log", "recipient_id=1"));
        assertEquals(2, count("user_account", "id IN (1,2)"));
        assertEquals(2, count("class_info", "creator_id=2"));
        assertEquals(2, count("class_member", "user_id=2"));
    }

    @Test
    void creatorDeletionRequiresASuccessorInEveryClassAndPreservesClasses() throws Exception {
        String path = "/api/admin/users/2", body = "{\"account\":\"teacher\"}";
        db.update("UPDATE class_member SET member_role='ADMIN' WHERE class_id=12 AND user_id=3");
        mvc.perform(as(root, delete(path), body)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("编号 13")));
        assertEquals(2, count("class_info", "creator_id=2"));
        db.update("UPDATE class_member SET member_role='ADMIN' WHERE class_id=13 AND user_id=3");
        db.update("INSERT INTO class_member VALUES (12,1,'ADMIN')");
        db.update("DELETE FROM class_member WHERE class_id=13 AND user_id=2");
        mvc.perform(as(root, delete(path), body)).andExpect(status().isOk());
        assertEquals(1, count("class_info", "id=12 AND creator_id=1"));
        assertEquals(1, count("class_info", "id=13 AND creator_id=3"));
        assertEquals(0, count("user_account", "id=2"));
    }

    @Test
    void accountDeletionRollsBackWhenAForeignKeyBlocksIt() throws Exception {
        db.execute("CREATE TABLE account_reference (user_id BIGINT REFERENCES user_account(id))");
        try {
            db.update("INSERT INTO account_reference VALUES (3)");
            mvc.perform(as(root, delete(STUDENT), CONFIRM_STUDENT)).andExpect(status().isServiceUnavailable());
            assertEquals(2, count("class_member", "user_id=3"));
            assertEquals(2, count("class_application", "applicant_id=3"));
            assertEquals(3, count("push_log", "recipient_id=3"));
        } finally {
            db.execute("DROP TABLE account_reference");
        }
    }

    @Test
    void grantsAndRevocationsTakeEffectInAnExistingSession() throws Exception {
        var body = "{\"name\":\"新班级\"}";
        mvc.perform(as(student, post("/api/classes"), body)).andExpect(status().isForbidden());
        mvc.perform(as(root, put(GRANT), "{}")).andExpect(status().isBadRequest());
        mvc.perform(as(root, put("/api/admin/users/1/creation"), "{\"allowed\":false}")).andExpect(status().isConflict());
        mvc.perform(as(root, put("/api/admin/users/99/creation"), "{\"allowed\":true}")).andExpect(status().isNotFound());
        for (int i=0; i<2; i++)
            mvc.perform(as(root, put(GRANT), "{\"allowed\":true}")).andExpect(status().isOk());
        mvc.perform(get("/api/classes/context").session(student)).andExpect(jsonPath("$.data.canCreate").value(true));
        mvc.perform(as(student, post("/api/classes"), body)).andExpect(status().isCreated());
        mvc.perform(as(root, put(GRANT), "{\"allowed\":false}")).andExpect(status().isOk());
        mvc.perform(as(student, post("/api/classes"), body)).andExpect(status().isForbidden());
        assertEquals(1, count("class_info","creator_id=3"));
    }

    @Test
    void rolesAreScopedAndTheLastAdminIsProtected() throws Exception {
        String path = CLASS + "/members/";
        String promote = "{\"role\":\"ADMIN\"}", demote = "{\"role\":\"MEMBER\"}";
        mvc.perform(as(teacher, put(path+"3"), promote)).andExpect(status().isForbidden());
        mvc.perform(as(root, put(path+"3"), "{\"role\":\"SUPER_ADMIN\"}")).andExpect(status().isBadRequest());
        mvc.perform(as(root, put(path+"1"), promote)).andExpect(status().isNotFound());
        mvc.perform(as(root, put(path+"2"), demote)).andExpect(status().isConflict());
        mvc.perform(as(root, put(path+"3"), promote)).andExpect(status().isOk());
        mvc.perform(as(root, put(path+"2"), demote)).andExpect(status().isOk());
        mvc.perform(get("/api/classes/12").session(student)).andExpect(jsonPath("$.data.role").value("ADMIN"));
        mvc.perform(get("/api/classes/13").session(student)).andExpect(jsonPath("$.data.role").value("MEMBER"));
        mvc.perform(as(root, put(path+"3"), demote)).andExpect(status().isConflict());
    }

    @Test
    void leaveOnlyAffectsTheSignedInMemberAndReapplicationWorks() throws Exception {
        mvc.perform(delete(LEAVE).session(student)).andExpect(status().isForbidden());
        mvc.perform(as(root, delete(LEAVE), "")).andExpect(status().isForbidden());
        mvc.perform(as(teacher, delete(LEAVE), "")).andExpect(status().isConflict());
        mvc.perform(as(student, delete(LEAVE), "{\"userId\":2}")).andExpect(status().isOk());
        mvc.perform(get("/api/classes/12/members").session(student)).andExpect(status().isForbidden());
        mvc.perform(get("/api/classes/13/members").session(student)).andExpect(status().isOk());
        assertEquals(1, count("class_member","class_id=12 AND user_id=2"));
        assertEquals(2, count("class_application","class_id=12"));
        assertEquals(2, count("push_log","class_id=12"));
        mvc.perform(as(student, post("/api/applications"), "{\"inviteCode\":\"ABC\"}")).andExpect(status().isCreated());
    }

    @Test
    void dissolveRequiresCurrentExactNameAndOnlyDeletesSelectedClass() throws Exception {
        mvc.perform(as(root, delete(CLASS), "{}")).andExpect(status().isBadRequest());
        mvc.perform(as(root, delete(CLASS), "{\"name\":\"甲班 \"}")).andExpect(status().isConflict());
        db.update("UPDATE class_info SET name='新名称' WHERE id=12");
        mvc.perform(as(root, delete(CLASS), CONFIRM)).andExpect(status().isConflict());
        assertEquals(2, count("push_log","class_id=12"));
        db.update("UPDATE class_info SET name='甲班' WHERE id=12");
        mvc.perform(as(root, delete(CLASS), CONFIRM)).andExpect(status().isOk());
        mvc.perform(as(root, delete(CLASS), CONFIRM)).andExpect(status().isNotFound());
        assertEquals(0,count("class_info","id=12"));
        for (String table : new String[]{"class_member","class_application","push_log"}) {
            assertEquals(0,count(table,"class_id=12"));
        }
        assertEquals(2,count("class_member","class_id=13"));
        assertEquals(1,count("class_application","class_id=13"));
        assertEquals(1,count("push_log","class_id=13"));
        assertEquals(3,count("user_account","password_hash='hash'"));
    }

    @Test
    void failedFinalDeleteRollsBackAllCleanup() throws Exception {
        db.execute("CREATE TABLE class_reference (class_id BIGINT REFERENCES class_info(id))");
        try {
            db.update("INSERT INTO class_reference VALUES (12)");
            mvc.perform(as(root, delete(CLASS), CONFIRM)).andExpect(status().isServiceUnavailable());
            for (String table : new String[]{"class_member", "class_application", "push_log"}) {
                assertEquals(2, count(table, "class_id=12"));
            }
        } finally {
            db.execute("DROP TABLE class_reference");
        }
    }

    private int count(String table, String condition) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + condition, Integer.class);
    }
}
