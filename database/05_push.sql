-- C 魏建宇：推送任务与发送记录。
-- dedupe_key 由事件类型、事件编号、收件人和渠道组成，保证同一事件不会被重复创建。
CREATE TABLE IF NOT EXISTS push_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_type VARCHAR(32) NOT NULL,
    event_id BIGINT NOT NULL,
    class_id BIGINT NULL,
    recipient_id BIGINT NOT NULL,
    channel VARCHAR(32) NOT NULL,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(500) NOT NULL,
    status VARCHAR(16) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    dedupe_key VARCHAR(128) NOT NULL,
    receipt VARCHAR(128) NULL,
    last_error VARCHAR(255) NULL,
    next_attempt_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_push_dedupe UNIQUE (dedupe_key),
    CONSTRAINT fk_push_recipient FOREIGN KEY (recipient_id) REFERENCES user_account(id),
    CONSTRAINT chk_push_status CHECK (status IN ('PENDING', 'SENDING', 'RETRY', 'ACCEPTED', 'FAILED', 'UNKNOWN'))
);

CREATE INDEX idx_push_status_next ON push_log (status, next_attempt_at);
CREATE INDEX idx_push_recipient ON push_log (recipient_id, created_at);
CREATE INDEX idx_push_class ON push_log (class_id, created_at);
