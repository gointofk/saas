-- Existing databases only: run once after confirming user.last_visit_ip is absent.
-- Do not execute this file for a database initialized from init_mysql56.sql.
-- MySQL DDL commits implicitly; take a backup and review before running.
-- The application does not execute this script automatically.

ALTER TABLE `user`
  ADD COLUMN `last_visit_ip` VARCHAR(64) NULL COMMENT '最近一次登录或已认证访问的客户端IP' AFTER `last_login_at`;
