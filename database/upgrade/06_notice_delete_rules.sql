-- MySQL 8: only for tables created with the original 06_notice.sql (unnamed keys).
-- Run once after checking the constraint names in docs/notice-backend.md.
ALTER TABLE notice
    DROP FOREIGN KEY notice_ibfk_1, DROP FOREIGN KEY notice_ibfk_2,
    MODIFY author_id BIGINT NULL,
    ADD CONSTRAINT fk_notice_class FOREIGN KEY (class_id) REFERENCES class_info(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_notice_author FOREIGN KEY (author_id) REFERENCES user_account(id) ON DELETE SET NULL;

ALTER TABLE notice_read
    DROP FOREIGN KEY notice_read_ibfk_1, DROP FOREIGN KEY notice_read_ibfk_2,
    ADD CONSTRAINT fk_notice_read_notice FOREIGN KEY (notice_id) REFERENCES notice(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_notice_read_user FOREIGN KEY (user_id) REFERENCES user_account(id) ON DELETE CASCADE;

ALTER TABLE notice_reply
    DROP FOREIGN KEY notice_reply_ibfk_1, DROP FOREIGN KEY notice_reply_ibfk_2,
    MODIFY author_id BIGINT NULL,
    ADD CONSTRAINT fk_notice_reply_notice FOREIGN KEY (notice_id) REFERENCES notice(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_notice_reply_author FOREIGN KEY (author_id) REFERENCES user_account(id) ON DELETE SET NULL;

ALTER TABLE notice_event
    DROP FOREIGN KEY notice_event_ibfk_1, DROP FOREIGN KEY notice_event_ibfk_2,
    ADD CONSTRAINT fk_notice_event_notice FOREIGN KEY (notice_id) REFERENCES notice(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_notice_event_class FOREIGN KEY (class_id) REFERENCES class_info(id) ON DELETE CASCADE;
