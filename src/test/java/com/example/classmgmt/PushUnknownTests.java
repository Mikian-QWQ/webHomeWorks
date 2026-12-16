package com.example.classmgmt;

import com.example.classmgmt.message.channel.PushChannel;
import com.example.classmgmt.message.channel.SendResult;
import com.example.classmgmt.message.entity.PushModels.PushTask;
import com.example.classmgmt.message.service.PushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:pushunknown;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "classes.creator-ids=1,2",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,"
        + "file:database/03_student_no.sql,file:database/04_application.sql,file:database/05_push.sql",
    "spring.sql.init.data-locations=file:database/local/01_demo.sql,file:database/local/02_student_no.sql",
    "push.channel=UNKNOWN",
    "push.max-attempts=3",
    "push.retry-initial-delay-ms=3600000",
    "push.retry-interval-ms=3600000"
})
@ActiveProfiles("local")
@Import(PushUnknownTests.UnknownChannelConfig.class)
class PushUnknownTests {
    @TestConfiguration
    static class UnknownChannelConfig {
        @Bean
        PushChannel unknownChannel() {
            return new PushChannel() {
                @Override
                public String name() {
                    return "UNKNOWN";
                }

                @Override
                public SendResult send(PushTask task) {
                    return SendResult.unknown("模拟超时，结果未知。");
                }
            };
        }
    }

    @Autowired PushService pushes;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM push_log");
    }

    @Test
    void unknownOutcomeIsNotRetriedAutomatically() {
        pushes.queueNotice(12L, 902L, "未知测试", "内容");
        long id = jdbc.queryForObject(
            "SELECT id FROM push_log WHERE event_type='NOTICE' AND event_id=902 AND recipient_id=1", Long.class);
        assertEquals("UNKNOWN", jdbc.queryForObject("SELECT status FROM push_log WHERE id=?", String.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT attempts FROM push_log WHERE id=?", Integer.class, id));

        pushes.dispatch(id);
        assertEquals("UNKNOWN", jdbc.queryForObject("SELECT status FROM push_log WHERE id=?", String.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT attempts FROM push_log WHERE id=?", Integer.class, id));
    }
}
