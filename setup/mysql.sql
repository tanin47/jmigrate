CREATE USER IF NOT EXISTS 'jmigrate_test_user'@'%' IDENTIFIED BY 'test';
CREATE DATABASE IF NOT EXISTS jmigrate_test;
GRANT ALL PRIVILEGES ON jmigrate_test.* TO 'jmigrate_test_user'@'%';
