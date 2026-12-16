package com.example.classmgmt.message.mapper;

import com.example.classmgmt.message.entity.PushModels.PushTask;
import com.example.classmgmt.message.entity.PushModels.PushView;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PushMapper {
    String TASK_COLUMNS = """
        id, event_type AS eventType, event_id AS eventId, class_id AS classId,
        recipient_id AS recipientId, channel, title, content, status, attempts,
        dedupe_key AS dedupeKey, receipt, last_error AS lastError,
        next_attempt_at AS nextAttemptAt, created_at AS createdAt, updated_at AS updatedAt
        """;
    String VIEW_COLUMNS = """
        p.id, p.event_type AS eventType, p.event_id AS eventId, p.class_id AS classId,
        p.recipient_id AS recipientId, u.display_name AS recipientName, p.channel, p.title,
        p.content, p.status, p.attempts, p.receipt, p.last_error AS lastError,
        p.next_attempt_at AS nextAttemptAt, p.created_at AS createdAt, p.updated_at AS updatedAt
        """;

    @Insert("""
        INSERT INTO push_log
            (event_type, event_id, class_id, recipient_id, channel, title, content, status, attempts,
             dedupe_key, created_at, updated_at)
        VALUES
            (#{eventType}, #{eventId}, #{classId}, #{recipientId}, #{channel}, #{title}, #{content},
             'PENDING', 0, #{dedupeKey}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
        """)
    int insert(@Param("eventType") String eventType, @Param("eventId") long eventId,
               @Param("classId") Long classId, @Param("recipientId") long recipientId,
               @Param("channel") String channel, @Param("title") String title,
               @Param("content") String content, @Param("dedupeKey") String dedupeKey);

    @Select("SELECT " + TASK_COLUMNS + " FROM push_log WHERE dedupe_key = #{dedupeKey}")
    PushTask findByDedupeKey(String dedupeKey);

    @Select("SELECT " + TASK_COLUMNS + " FROM push_log WHERE id = #{id}")
    PushTask findById(long id);

    @Select("SELECT " + TASK_COLUMNS + " FROM push_log WHERE event_type = #{eventType} AND event_id = #{eventId} ORDER BY id")
    List<PushTask> listByEvent(@Param("eventType") String eventType, @Param("eventId") long eventId);

    @Update("""
        UPDATE push_log SET status = 'SENDING', attempts = attempts + 1, updated_at = CURRENT_TIMESTAMP
        WHERE id = #{id} AND status IN ('PENDING', 'RETRY')
        """)
    int claim(long id);

    @Update("""
        UPDATE push_log SET status = 'ACCEPTED', receipt = #{receipt}, last_error = NULL,
            next_attempt_at = NULL, updated_at = CURRENT_TIMESTAMP
        WHERE id = #{id}
        """)
    int markAccepted(@Param("id") long id, @Param("receipt") String receipt);

    @Update("""
        UPDATE push_log SET status = 'RETRY', last_error = #{error}, next_attempt_at = #{nextAttemptAt},
            updated_at = CURRENT_TIMESTAMP
        WHERE id = #{id}
        """)
    int markRetry(@Param("id") long id, @Param("error") String error,
                  @Param("nextAttemptAt") LocalDateTime nextAttemptAt);

    @Update("""
        UPDATE push_log SET status = 'FAILED', last_error = #{error}, next_attempt_at = NULL,
            updated_at = CURRENT_TIMESTAMP
        WHERE id = #{id}
        """)
    int markFailed(@Param("id") long id, @Param("error") String error);

    @Update("""
        UPDATE push_log SET status = 'UNKNOWN', last_error = #{error}, next_attempt_at = NULL,
            updated_at = CURRENT_TIMESTAMP
        WHERE id = #{id}
        """)
    int markUnknown(@Param("id") long id, @Param("error") String error);

    @Select("""
        SELECT id FROM push_log
        WHERE status IN ('PENDING', 'RETRY') AND attempts < #{maxAttempts}
          AND (next_attempt_at IS NULL OR next_attempt_at <= CURRENT_TIMESTAMP)
        ORDER BY id LIMIT #{limit}
        """)
    List<Long> findDueIds(@Param("maxAttempts") int maxAttempts, @Param("limit") int limit);

    @Update("""
        UPDATE push_log SET status = 'UNKNOWN',
            last_error = '进程中断，发送结果未知；请核对渠道回执后再决定是否重发。',
            updated_at = CURRENT_TIMESTAMP
        WHERE status = 'SENDING' AND updated_at < #{cutoff}
        """)
    int markStaleSendingUnknown(LocalDateTime cutoff);

    @Select("SELECT " + VIEW_COLUMNS + """
        FROM push_log p JOIN user_account u ON u.id = p.recipient_id
        WHERE p.recipient_id = #{recipientId}
        ORDER BY p.created_at DESC, p.id DESC LIMIT #{limit} OFFSET #{offset}
        """)
    List<PushView> listMine(@Param("recipientId") long recipientId, @Param("limit") int limit,
                            @Param("offset") int offset);

    @Select("SELECT COUNT(*) FROM push_log WHERE recipient_id = #{recipientId}")
    long countMine(long recipientId);

    @Select("SELECT " + VIEW_COLUMNS + """
        FROM push_log p JOIN user_account u ON u.id = p.recipient_id
        WHERE p.class_id = #{classId}
        ORDER BY p.created_at DESC, p.id DESC LIMIT #{limit} OFFSET #{offset}
        """)
    List<PushView> listByClass(@Param("classId") long classId, @Param("limit") int limit,
                               @Param("offset") int offset);

    @Select("SELECT COUNT(*) FROM push_log WHERE class_id = #{classId}")
    long countByClass(long classId);
}
