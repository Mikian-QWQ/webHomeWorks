-- Apply after 01_user.sql. Removing a grant never changes existing memberships.
CREATE TABLE IF NOT EXISTS class_creator (
    user_id BIGINT PRIMARY KEY,
    FOREIGN KEY (user_id) REFERENCES user_account(id)
);
