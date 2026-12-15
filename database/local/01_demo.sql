-- Never attach demo memberships to existing accounts or classes.
BEGIN;
SET @seed_empty = NOT EXISTS (SELECT 1 FROM user_account)
              AND NOT EXISTS (SELECT 1 FROM class_info)
              AND NOT EXISTS (SELECT 1 FROM class_member);
INSERT INTO user_account (id, display_name)
    SELECT 1, '甲班管理员' WHERE @seed_empty
    UNION ALL SELECT 2, '乙班管理员' WHERE @seed_empty
    UNION ALL SELECT 3, '待入班同学' WHERE @seed_empty
    UNION ALL SELECT 4, '甲班同学' WHERE @seed_empty;
INSERT INTO class_info (id, name, description, invite_code, creator_id)
    SELECT 12, '软件工程甲班', '软件工程专业 · 甲班', 'A7K29', 1 WHERE @seed_empty
    UNION ALL SELECT 13, '软件工程乙班', '软件工程专业 · 乙班', 'B8N36', 2 WHERE @seed_empty;
INSERT INTO class_member (class_id, user_id, member_role)
    SELECT 12, 1, 'ADMIN' WHERE @seed_empty
    UNION ALL SELECT 12, 4, 'MEMBER' WHERE @seed_empty
    UNION ALL SELECT 13, 2, 'ADMIN' WHERE @seed_empty;
COMMIT;
