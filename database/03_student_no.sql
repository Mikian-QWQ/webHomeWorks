-- Apply once after 02_class.sql. Existing accounts keep their IDs and credentials.
ALTER TABLE user_account ADD COLUMN student_no VARCHAR(32) UNIQUE;
