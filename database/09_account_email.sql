-- Verified recovery addresses only. Apply after 07_user_auth.sql.
CREATE TABLE IF NOT EXISTS account_email (
    user_id BIGINT PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    verified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_email_user FOREIGN KEY (user_id) REFERENCES user_account(id)
);
