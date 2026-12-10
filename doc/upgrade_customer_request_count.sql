-- Existing databases only: run once after confirming user.daily_request_count,
-- user.request_count_date and idx_user_request_count are absent.
-- Do not execute this file for a database initialized from init_mysql56.sql.
-- The application does not execute this script automatically.

ALTER TABLE `user`
  ADD COLUMN `daily_request_count` BIGINT UNSIGNED NOT NULL DEFAULT 0 AFTER `last_login_at`,
  ADD COLUMN `request_count_date` DATE NULL AFTER `daily_request_count`,
  ADD KEY `idx_user_request_count` (`request_count_date`,`daily_request_count`);
