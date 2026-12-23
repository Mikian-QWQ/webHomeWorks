-- Minimal identities for local integration. Add authentication in a later migration.
CREATE TABLE IF NOT EXISTS user_account (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    display_name VARCHAR(50) NOT NULL,
    avatar_url VARCHAR(255) NULL
);
