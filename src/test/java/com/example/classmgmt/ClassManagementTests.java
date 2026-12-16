package com.example.classmgmt;

import com.example.classmgmt.classmanage.entity.ClassModels.Settings;
import com.example.classmgmt.classmanage.service.ClassService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:management;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "classes.creator-ids=1,2", "classes.demo-identities=true",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql",
    "spring.sql.init.data-locations=file:database/local/01_demo.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class ClassManagementTests {
    @Autowired MockMvc mvc;
    @Autowired ClassService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager transactions;
    private final MockHttpSession session = new MockHttpSession();
    private static final String HEADER = "X-CSRF-TOKEN";

    private String token(long id) throws Exception {
        session.setAttribute("userId", id);
        return contextToken();
    }

    private String contextToken() throws Exception {
        String response = mvc.perform(get("/api/classes/context").session(session))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).at("/data/csrf").asText();
    }

    @Test
    void localSwitchRequiresTokenAndCannotOverrideLogin() throws Exception {
        mvc.perform(get("/api/classes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/demo/identity/1").session(session)).andExpect(status().isForbidden());
        String csrf = contextToken();
        mvc.perform(post("/api/demo/identity/99").session(session).header(HEADER, csrf)).andExpect(status().isForbidden());
        mvc.perform(post("/api/demo/identity/1").session(session).header(HEADER, csrf)).andExpect(status().isOk());
        mvc.perform(get("/api/classes").session(session)).andExpect(jsonPath("$.data[0].role").value("ADMIN"));
        mvc.perform(post("/api/demo/identity/4").session(session).header(HEADER, csrf)).andExpect(status().isForbidden());
        mvc.perform(post("/api/demo/identity/1").session(session).header(HEADER, token(4))).andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void createEditAndReload() throws Exception {
        String csrf = token(1);
        String result = mvc.perform(post("/api/classes").session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"name\":\" 新班级 \",\"creatorId\":4}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.name").value("新班级"))
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        var data = json.readTree(result).get("data");
        long id = data.get("id").asLong();
        String code = data.get("inviteCode").asText();
        assertEquals(8, code.length());
        assertTrue(service.isAdmin(id, 1L));
        assertFalse(service.isMember(id, 4L));
        assertEquals(id, service.findByInviteCode(code.toLowerCase(java.util.Locale.ROOT)).orElseThrow().id());
        mvc.perform(patch("/api/classes/" + id).session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"name\":\"改名\",\"description\":\"简介\"}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/classes").session(session)).andExpect(jsonPath("$.data[0].name").value("改名"))
            .andExpect(jsonPath("$.data[0].description").value("简介"));
    }

    @Test
    @Transactional
    void patchOnlyAffectsSuppliedFields() throws Exception {
        String csrf = token(1);
        mvc.perform(patch("/api/classes/12").session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"name\":\" 新班名 \"}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/classes/12").session(session))
            .andExpect(jsonPath("$.data.name").value("新班名"))
            .andExpect(jsonPath("$.data.description").value("软件工程专业 · 甲班"))
            .andExpect(jsonPath("$.data.inviteCode").value("A7K29"));
        mvc.perform(patch("/api/classes/12").session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"description\":\"\"}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/classes/12").session(session))
            .andExpect(jsonPath("$.data.name").value("新班名"))
            .andExpect(jsonPath("$.data.description").value(""));
    }

    @Test
    void rejectsInvalidPatchesAndIds() throws Exception {
        String csrf = token(1);
        for (String body : new String[]{"{}", "{\"name\":\"  \"}", "{\"role\":\"ADMIN\"}",
                "{\"description\":\"" + "字".repeat(256) + "\"}"}) {
            mvc.perform(patch("/api/classes/12").session(session).header(HEADER, csrf)
                .contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        for (String path : new String[]{"/0", "/-1/members", "/abc"}) {
            mvc.perform(get("/api/classes" + path).session(session))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @Transactional
    void oneAccountCanHaveDifferentRolesAcrossClasses() throws Exception {
        service.addMember(13L, 1L);
        String csrf = token(1);
        mvc.perform(get("/api/classes/13").session(session))
            .andExpect(jsonPath("$.data.role").value("MEMBER"))
            .andExpect(jsonPath("$.data.inviteCode").doesNotExist());
        mvc.perform(patch("/api/classes/13").session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"name\":\"错误修改\"}"))
            .andExpect(status().isForbidden());
        assertTrue(service.isAdmin(12L, 1L));
        assertFalse(service.isAdmin(13L, 1L));
        assertTrue(service.isMember(13L, 1L));
    }

    @Test
    void outsiderCannotReadOrChangeSettings() throws Exception {
        String csrf = token(3);
        mvc.perform(get("/api/classes").session(session)).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(get("/api/classes/12").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/classes/12/members").session(session)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/classes/12").session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"name\":\"错误修改\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void canRemoveOneOfTwoAdminsButCannotRepeat() throws Exception {
        jdbc.update("UPDATE class_member SET member_role='ADMIN' WHERE class_id=12 AND user_id=4");
        String csrf = token(4);
        mvc.perform(delete("/api/classes/12/members/1").session(session).header(HEADER, csrf))
            .andExpect(status().isOk());
        mvc.perform(delete("/api/classes/12/members/1").session(session).header(HEADER, csrf))
            .andExpect(status().isNotFound());
        assertEquals(java.util.List.of(4L), service.memberIds(12L));
        token(1);
        mvc.perform(get("/api/classes/12").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void invalidInputsAndMissingToken() throws Exception {
        String csrf = token(1);
        for (String value : new String[]{"  ", "a".repeat(81)}) {
            mvc.perform(post("/api/classes").session(session).header(HEADER, csrf)
                .contentType("application/json").content(json.writeValueAsString(new Settings(value, ""))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        mvc.perform(delete("/api/classes/12/members/4").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void memberCannotEditCreateOrSeeInvite() throws Exception {
        String csrf = token(4);
        mvc.perform(get("/api/classes").session(session)).andExpect(jsonPath("$.data[0].inviteCode").doesNotExist());
        mvc.perform(get("/api/classes/12/members").session(session))
            .andExpect(jsonPath("$.data[1].userId").value(4))
            .andExpect(jsonPath("$.data[1].displayName").value("甲班同学"))
            .andExpect(jsonPath("$.data[1].role").value("MEMBER"))
            .andExpect(jsonPath("$.data[1].length()").value(3));
        mvc.perform(patch("/api/classes/12").session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"name\":\"错误修改\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/classes").session(session).header(HEADER, csrf)
            .contentType("application/json").content("{\"name\":\"未授权\"}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/classes/12/members/1").session(session).header(HEADER, csrf))
            .andExpect(status().isForbidden());
    }

    @Test
    void adminCannotManageAnotherClassOrRemoveLastAdmin() throws Exception {
        String csrf = token(1);
        mvc.perform(get("/api/classes/13/members").session(session)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/classes/13/members/2").session(session).header(HEADER, csrf))
            .andExpect(status().isForbidden());
        mvc.perform(delete("/api/classes/12/members/1").session(session).header(HEADER, csrf))
            .andExpect(status().isConflict());
        assertTrue(service.isAdmin(12L, 1L));
    }

    @Test
    @Transactional
    void removalRevokesAccessImmediately() throws Exception {
        mvc.perform(delete("/api/classes/12/members/4").session(session).header(HEADER, token(1)))
            .andExpect(status().isOk());
        assertFalse(service.isMember(12L, 4L));
        token(4);
        mvc.perform(get("/api/classes/12/members").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void approvalIsIdempotentAndRollsBackWithCaller() {
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            service.addMember(12L, 3L);
            service.addMember(12L, 3L);
            service.addMember(12L, 1L);
            assertTrue(service.isAdmin(12L, 1L));
            assertEquals(java.util.List.of(1L, 3L, 4L), service.memberIds(12));
            tx.setRollbackOnly();
        });
        assertFalse(service.isMember(12L, 3L));
        assertTrue(service.findByInviteCode("NOPE").isEmpty());
    }

    @Test
    void membershipFailureRollsBackNewClass() {
        jdbc.execute("ALTER TABLE class_member ADD CONSTRAINT test_reject_new CHECK (class_id <= 13)");
        try {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> service.create(1L, new Settings("失败回滚", "")));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM class_info WHERE name='失败回滚'", Integer.class));
        } finally {
            jdbc.execute("ALTER TABLE class_member DROP CONSTRAINT test_reject_new");
        }
    }
}
