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

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:nonlocal")
@AutoConfigureMockMvc
@ActiveProfiles({"local", "prod"})
class ProductionProfileTests {
    @Autowired MockMvc mvc;

    @Test
    void productionOverridesLocalDemo() throws Exception {
        mvc.perform(get("/api/demo/classes")).andExpect(status().isNotFound());
        mvc.perform(post("/api/demo/identity/1")).andExpect(status().isNotFound());
        mvc.perform(get("/api/classes/context")).andExpect(jsonPath("$.data.samples").isEmpty())
            .andExpect(jsonPath("$.data.canCreate").value(false));
        mvc.perform(get("/api/classes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/index.html")).andExpect(status().isOk())
            .andExpect(content().string(not(containsString("/class/home.js"))));
        mvc.perform(get("/api/health")).andExpect(status().isOk());
    }
}
