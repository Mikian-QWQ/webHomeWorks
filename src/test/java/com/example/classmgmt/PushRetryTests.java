package com.example.classmgmt;

import com.example.classmgmt.message.service.PushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:pushretry;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "classes.creator-ids=1,2",
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:database/01_user.sql,file:database/02_class.sql,"
        + "file:database/03_student_no.sql,file:database/04_application.sql,file:database/05_push.sql",
    "spring.sql.init.data-locations=file:database/local/01_demo.sql,file:database/local/02_student_no.sql",
    "push.channel=WECOM",
    "push.wecom.webhook-url=",
    "push.max-attempts=3",
    "push.retry-delay-seconds=0",
    "push.retry-initial-delay-ms=3600000",
    "push.retry-interval-ms=3600000"
})
@ActiveProfiles("local")
class PushRetryTests {
    @Autowired PushService pushes;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM push_log");
    }

    @Test
    void definiteFailureRetriesThenStopsAtLimit() {
        pushes.queueNotice(12L, 901L, "重试测试", "内容");
        long id = jdbc.queryForObject(
            "SELECT id FROM push_log WHERE event_type='NOTICE' AND event_id=901 AND recipient_id=1", Long.class);
        assertEquals("RETRY", jdbc.queryForObject("SELECT status FROM push_log WHERE id=?", String.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT attempts FROM push_log WHERE id=?", Integer.class, id));

        pushes.dispatch(id);
        assertEquals("RETRY", jdbc.queryForObject("SELECT status FROM push_log WHERE id=?", String.class, id));
        assertEquals(2, jdbc.queryForObject("SELECT attempts FROM push_log WHERE id=?", Integer.class, id));

        pushes.dispatch(id);
        assertEquals("FAILED", jdbc.queryForObject("SELECT status FROM push_log WHERE id=?", String.class, id));
        assertEquals(3, jdbc.queryForObject("SELECT attempts FROM push_log WHERE id=?", Integer.class, id));

        pushes.dispatch(id);
        assertEquals(3, jdbc.queryForObject("SELECT attempts FROM push_log WHERE id=?", Integer.class, id));
    }
}
