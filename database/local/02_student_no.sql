-- Only the four sample identities receive fictional student numbers.
UPDATE user_account SET student_no = CONCAT('DEMO-00', id)
WHERE student_no IS NULL AND (
    (id = 1 AND display_name = '甲班管理员') OR (id = 2 AND display_name = '乙班管理员')
    OR (id = 3 AND display_name = '待入班同学') OR (id = 4 AND display_name = '甲班同学')
);
