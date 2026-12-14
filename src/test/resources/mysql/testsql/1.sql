# --- !Ups

CREATE TABLE `jmigrate_test_user`
(
    id VARCHAR(64) PRIMARY KEY DEFAULT (UUID()),
    username TEXT NOT NULL,
    hashed_password TEXT NOT NULL,
    password_expired_at DATETIME
);

# --- !Downs

DROP TABLE `jmigrate_test_user`;
