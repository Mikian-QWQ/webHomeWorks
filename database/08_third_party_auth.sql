-- Apply after 07_user_auth.sql. Only stable provider identities are unique.
CREATE TABLE IF NOT EXISTS third_party_account (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    provider VARCHAR(32) NOT NULL,
    provider_user_id VARCHAR(64) NOT NULL,
    provider_login VARCHAR(100) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_third_party_user FOREIGN KEY (user_id) REFERENCES user_account(id),
    CONSTRAINT uk_third_party_identity UNIQUE (provider, provider_user_id),
    CONSTRAINT uk_third_party_local_user UNIQUE (user_id, provider)
);
