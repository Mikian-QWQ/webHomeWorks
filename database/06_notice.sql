CREATE TABLE IF NOT EXISTS notice (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    class_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    title VARCHAR(50) NOT NULL,
    body VARCHAR(2000) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notice_class (class_id, id),
    FOREIGN KEY (class_id) REFERENCES class_info(id),
    FOREIGN KEY (author_id) REFERENCES user_account(id)
);

CREATE TABLE IF NOT EXISTS notice_read (
    notice_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    read_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (notice_id, user_id),
    FOREIGN KEY (notice_id) REFERENCES notice(id),
    FOREIGN KEY (user_id) REFERENCES user_account(id)
);

CREATE TABLE IF NOT EXISTS notice_reply (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    notice_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    body VARCHAR(300) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_reply_notice (notice_id, id),
    FOREIGN KEY (notice_id) REFERENCES notice(id),
    FOREIGN KEY (author_id) REFERENCES user_account(id)
);

-- One durable event per publication, pending handoff to the message module.
CREATE TABLE IF NOT EXISTS notice_event (
    notice_id BIGINT PRIMARY KEY,
    class_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handed_off_at DATETIME NULL,
    FOREIGN KEY (notice_id) REFERENCES notice(id),
    FOREIGN KEY (class_id) REFERENCES class_info(id)
);
