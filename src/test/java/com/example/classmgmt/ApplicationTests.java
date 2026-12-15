package com.example.classmgmt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:classes;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql",
    "spring.sql.init.data-locations=file:database/local/01_demo.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class ApplicationTests {
    @Autowired MockMvc mvc;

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
    void localAssetsAvailable() throws Exception {
        for (String path : new String[]{"/index.html", "/common/api.js", "/class/home.js",
                "/webjars/jquery/3.7.1/jquery.min.js", "/webjars/bootstrap/5.3.3/css/bootstrap.min.css"}) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
    }
}
