package com.example.classmgmt.application.entity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 入班申请与审核的数据传输对象。对外只使用这些结构，避免把 Mapper 行直接暴露给页面。
 */
public final class ApplicationModels {
    private ApplicationModels() {
    }

    public record ApplyRequest(@NotBlank(message = "请输入邀请码") @Size(max = 32) String inviteCode) {
        public ApplyRequest {
            inviteCode = inviteCode == null ? "" : inviteCode.strip();
        }
    }

    public record DecisionRequest(@NotBlank(message = "请选择审核结果") String decision,
                                  @Size(max = 255) String reason) {
        public DecisionRequest {
            decision = decision == null ? "" : decision.strip().toUpperCase(Locale.ROOT);
            reason = reason == null ? "" : reason.strip();
        }
    }

    /** class_application 的一行；只在 Mapper 与服务层之间使用。 */
    public record ApplicationRow(Long id, Long classId, Long applicantId, String status, String pendingKey,
                                 Long reviewerId, String reason, LocalDateTime createdAt,
                                 LocalDateTime reviewedAt) {
    }

    public record ApplicationView(Long id, Long classId, String className, String status, Long applicantId,
                                  String applicantName, String studentNo, Long reviewerId,
                                  String reviewerName, String reason, LocalDateTime createdAt,
                                  LocalDateTime reviewedAt) {
    }

    public record Submitted(Long id, Long classId, String className, String status, LocalDateTime createdAt) {
    }
}
