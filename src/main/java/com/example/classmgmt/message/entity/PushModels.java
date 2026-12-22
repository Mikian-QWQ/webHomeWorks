package com.example.classmgmt.message.entity;

import java.time.LocalDateTime;

public final class PushModels {
    private PushModels() {
    }

    /** push_log 的一行，包含发送所需的全部字段。 */
    public record PushTask(Long id, String eventType, Long eventId, Long classId, Long recipientId,
                           String channel, String title, String content, String status, int attempts,
                           String dedupeKey, String receipt, String lastError,
                           LocalDateTime nextAttemptAt, LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    /** 页面展示用的推送记录，附带收件人姓名。 */
    public record PushView(Long id, String eventType, Long eventId, Long classId, Long recipientId,
                           String recipientName, String channel, String title, String content, String status,
                           int attempts, String receipt, String lastError, LocalDateTime nextAttemptAt,
                           LocalDateTime createdAt, LocalDateTime updatedAt) {
    }
}
