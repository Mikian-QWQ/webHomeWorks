-- Apply once after 01_user.sql. Existing demo identities cannot log in.
ALTER TABLE user_account ADD COLUMN account VARCHAR(32) UNIQUE;
ALTER TABLE user_account ADD COLUMN password_hash VARCHAR(60);
