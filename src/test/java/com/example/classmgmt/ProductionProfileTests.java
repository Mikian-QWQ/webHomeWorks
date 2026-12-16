package com.example.classmgmt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nonlocal;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always", "classes.creator-ids=51", "classes.demo-identities=true",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles({"local", "prod"})
class ProductionProfileTests {
    @Autowired MockMvc mvc;

    @Test
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.test.context.jdbc.Sql(statements =
        "INSERT INTO user_account (id,display_name) VALUES (51,'李老师'),(52,'周同学')")
    void authenticatedSessionUsesActualAccountAndConfiguredCreatorIds() throws Exception {
        mvc.perform(get("/api/classes/context").sessionAttr("userId", 51L))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.user.displayName").value("李老师"))
            .andExpect(jsonPath("$.data.canCreate").value(true))
            .andExpect(jsonPath("$.data.samples").isEmpty());
        mvc.perform(get("/api/classes/context").sessionAttr("userId", 52L))
            .andExpect(jsonPath("$.data.canCreate").value(false));
        mvc.perform(get("/api/classes").sessionAttr("userId", 52L))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void productionOverridesLocalDemo() throws Exception {
        mvc.perform(get("/api/demo/classes")).andExpect(status().isNotFound());
        mvc.perform(post("/api/demo/identity/1")).andExpect(status().isNotFound());
        mvc.perform(get("/api/classes/context")).andExpect(jsonPath("$.data.samples").isEmpty())
            .andExpect(jsonPath("$.data.canCreate").value(false));
        mvc.perform(get("/api/classes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/index.html")).andExpect(status().isOk())
            .andExpect(content().string(containsString("/class/home.js")))
            .andExpect(content().string(not(containsString("测试班级"))));
        mvc.perform(get("/api/health")).andExpect(status().isOk());
    }
}
