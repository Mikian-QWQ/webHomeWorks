-- C 魏建宇：入班申请与审核记录。
-- pending_key 只在待审核时写入 classId:userId，其他状态为 NULL。
-- MySQL 与测试用 H2 都允许多个 NULL，因此同一申请人可以保留多条历史记录，
-- 但同一班级同一时间只能有一条待审核申请。
CREATE TABLE IF NOT EXISTS class_application (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    class_id BIGINT NOT NULL,
    applicant_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    pending_key VARCHAR(64) NULL,
    reviewer_id BIGINT NULL,
    decision_reason VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at DATETIME NULL,
    CONSTRAINT uq_application_pending UNIQUE (pending_key),
    CONSTRAINT fk_application_class FOREIGN KEY (class_id) REFERENCES class_info(id),
    CONSTRAINT fk_application_applicant FOREIGN KEY (applicant_id) REFERENCES user_account(id),
    CONSTRAINT fk_application_reviewer FOREIGN KEY (reviewer_id) REFERENCES user_account(id),
    CONSTRAINT chk_application_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

-- 常用查询：管理员按班级与状态分页，申请人查看自己的进度。
-- 索引在建表时创建，重复执行脚本不会再次添加。
CREATE INDEX idx_application_class_status ON class_application (class_id, status);
CREATE INDEX idx_application_applicant ON class_application (applicant_id, created_at);
