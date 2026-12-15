-- Only run on an empty local development database, once.
BEGIN;
INSERT INTO user_account (id, display_name) VALUES
    (1, '甲班管理员'), (2, '乙班管理员'), (3, '待入班同学'), (4, '甲班同学');
INSERT INTO class_info (id, name, description, invite_code, creator_id) VALUES
    (12, '软件工程甲班', '软件工程专业 · 甲班', 'A7K29', 1),
    (13, '软件工程乙班', '软件工程专业 · 乙班', 'B8N36', 2);
INSERT INTO class_member (class_id, user_id, member_role) VALUES
    (12, 1, 'ADMIN'), (12, 4, 'MEMBER'), (13, 2, 'ADMIN');
COMMIT;
