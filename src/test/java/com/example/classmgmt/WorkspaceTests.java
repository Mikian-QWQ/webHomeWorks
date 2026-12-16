package com.example.classmgmt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:workspace;MODE=MySQL",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always", "classes.creator-ids=1",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,file:database/07_user_auth.sql"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class WorkspaceTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private MockHttpSession registerAndLogin(String account) throws Exception {
        var guest = new MockHttpSession();
        var credentials = """
            {"account":"%s","displayName":"同学","password":"WorkspaceTest123","role":"ADMIN"}
            """.formatted(account);
        mvc.perform(get("/api/auth/csrf").session(guest)).andExpect(status().isOk());
        String token = (String) guest.getAttribute("class.csrf");
        mvc.perform(post("/api/auth/register").session(guest).header("X-CSRF-TOKEN", token)
            .contentType("application/json").content(credentials)).andExpect(status().isCreated());
        return (MockHttpSession) mvc.perform(post("/api/auth/login").session(guest)
            .header("X-CSRF-TOKEN", token).contentType("application/json").content(credentials))
            .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    private String context(MockHttpSession session, boolean canCreate) throws Exception {
        var result = mvc.perform(get("/api/classes/context").session(session))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.samples").isEmpty())
            .andExpect(jsonPath("$.data.canCreate").value(canCreate)).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).at("/data/csrf").asText();
    }

    @Test
    void loginCreateEditProtectAndLogout() throws Exception {
        mvc.perform(post("/api/demo/identity/1")).andExpect(status().isNotFound());
        var admin = registerAndLogin("teacher");
        var token = context(admin, true);
        var created = mvc.perform(post("/api/classes").session(admin).header("X-CSRF-TOKEN", token)
            .contentType("application/json").content("{\"name\":\"课程班\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.inviteCode").isNotEmpty())
            .andExpect(jsonPath("$.data.role").value("ADMIN")).andReturn();
        String path = "/api/classes/" + json.readTree(created.getResponse().getContentAsByteArray()).at("/data/id").asLong();
        mvc.perform(patch(path).session(admin).header("X-CSRF-TOKEN", token)
            .contentType("application/json").content("{\"name\":\"周一班\"}")).andExpect(status().isOk());
        mvc.perform(get(path).session(admin)).andExpect(jsonPath("$.data.name").value("周一班"));
        mvc.perform(get(path + "/members").session(admin)).andExpect(jsonPath("$.data[0].role").value("ADMIN"));
        var other = registerAndLogin("student");
        var otherToken = context(other, false);
        mvc.perform(get("/api/classes").session(other)).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(get(path).session(other)).andExpect(status().isForbidden());
        mvc.perform(post("/api/classes").session(other).header("X-CSRF-TOKEN", otherToken)
            .contentType("application/json").content("{\"name\":\"越权\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(admin).header("X-CSRF-TOKEN", token))
            .andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }
}
