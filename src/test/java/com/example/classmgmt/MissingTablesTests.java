package com.example.classmgmt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:empty")
@AutoConfigureMockMvc
@ActiveProfiles("local")
class MissingTablesTests {
    @Autowired MockMvc mvc;

    @Test
    void unavailableSchemaDoesNotLeakSqlOrBreakHealth() throws Exception {
        mvc.perform(get("/api/demo/classes")).andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"))
            .andExpect(jsonPath("$.message").value("无法读取测试班级，请检查 MySQL、连接配置和建表脚本。"))
            .andExpect(jsonPath("$.trace").doesNotExist());
        mvc.perform(get("/api/classes").sessionAttr("userId", 1L))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"))
            .andExpect(jsonPath("$.trace").doesNotExist());
        mvc.perform(get("/api/health")).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }
}
