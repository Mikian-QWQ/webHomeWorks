CREATE TABLE IF NOT EXISTS class_info (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(80) NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    invite_code VARCHAR(16) NOT NULL UNIQUE,
    creator_id BIGINT NOT NULL,
    FOREIGN KEY (creator_id) REFERENCES user_account(id)
);

CREATE TABLE IF NOT EXISTS class_member (
    class_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    member_role VARCHAR(16) NOT NULL,
    PRIMARY KEY (class_id, user_id),
    FOREIGN KEY (class_id) REFERENCES class_info(id),
    FOREIGN KEY (user_id) REFERENCES user_account(id),
    CHECK (member_role IN ('ADMIN', 'MEMBER'))
);
