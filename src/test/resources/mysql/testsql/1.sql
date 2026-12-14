# --- !Ups

CREATE TABLE `jmigrate_test_user`
(
    id VARCHAR(64) PRIMARY KEY DEFAULT (UUID()),
    username TEXT NOT NULL,
    hashed_password TEXT NOT NULL,
    password_expired_at DATETIME
);

CREATE INDEX jmigrate_test_user_username ON `jmigrate_test_user` (username(255));

# --- !Downs

DROP TABLE `jmigrate_test_user`;
