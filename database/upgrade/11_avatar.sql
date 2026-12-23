-- 仅用于缺少 avatar_url 的旧库。新库已由 01_user.sql 建好该字段。
ALTER TABLE user_account ADD COLUMN avatar_url VARCHAR(255) NULL;
