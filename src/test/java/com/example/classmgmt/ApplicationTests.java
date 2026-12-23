package com.example.classmgmt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:classes;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,file:database/03_student_no.sql",
    "spring.sql.init.data-locations=file:database/local/01_demo.sql,file:database/local/02_student_no.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class ApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void rootServesClassWorkspace() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
        mvc.perform(get("/index.html")).andExpect(content().string(org.hamcrest.Matchers.containsString("/class/home.js")));
        mvc.perform(get("/class/home.js")).andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("/api/classes/context")))
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("/api/demo/classes"))));
    }

    @Test
    void browserRevalidatesPageAndScriptVersionsBeforeReuse() throws Exception {
        for (String path : new String[]{"/index.html", "/user/profile.html", "/common/ui.js",
                "/common/api.js", "/class/home.js", "/user/account.js"}) {
            mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-cache")));
        }
    }

    @Test
    void backendRuns() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void demoUsesSeedDataWithoutExposingInvites() throws Exception {
        mvc.perform(get("/api/demo/classes")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].name").value("软件工程甲班"))
            .andExpect(jsonPath("$.data[0].memberCount").value(2))
            .andExpect(jsonPath("$.data[1].memberCount").value(1))
            .andExpect(jsonPath("$.data[0].inviteCode").doesNotExist());
    }

    @Test
    @Transactional
    void sameIdInAnotherDatasetIsNotADemoClass() throws Exception {
        jdbc.update("UPDATE class_info SET invite_code = 'OTHER' WHERE id = 12");
        mvc.perform(get("/api/demo/classes")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].id").value(13));
    }

    @Test
    @Transactional
    void classesWithoutMembersHaveZeroCount() throws Exception {
        jdbc.update("DELETE FROM class_member WHERE class_id = 13");
        mvc.perform(get("/api/demo/classes")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data[1].memberCount").value(0));
    }

    @Test
    @Transactional
    void noMatchingDemoRecordsReturnsEmptyList() throws Exception {
        jdbc.update("UPDATE class_info SET invite_code = CONCAT('OTHER', id)");
        mvc.perform(get("/api/demo/classes")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @Sql("file:database/local/01_demo.sql")
    void rerunningSeedKeepsExistingData() {
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM user_account", Integer.class));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM class_info", Integer.class));
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM class_member", Integer.class));
    }

    @Test
    @Transactional
    void databaseRejectsInvalidMembershipsAndDuplicateInvites() {
        for (Object[] values : new Object[][]{{12,1,"MEMBER"}, {12,3,"UNKNOWN"}, {99,3,"MEMBER"}, {12,99,"MEMBER"}}) {
            assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO class_member (class_id,user_id,member_role) VALUES (?,?,?)", values));
        }
        assertThrows(DataIntegrityViolationException.class,
            () -> jdbc.update("UPDATE class_info SET invite_code = 'A7K29' WHERE id = 13"));
    }

    @Test
    void localAssetsAvailable() throws Exception {
        for (String path : new String[]{"/class/manage.html", "/class/manage.css", "/class/manage.js",
                "/class/home.css", "/class/campus.svg", "/common/api.js", "/class/home.js",
                "/webjars/jquery/3.7.1/jquery.min.js", "/webjars/bootstrap/5.3.3/css/bootstrap.min.css"}) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
    }
}
