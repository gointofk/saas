-- Existing databases only: run once after confirming the registration columns,
-- merchant_email_settings and customer_registration_challenge are absent.
-- Do not execute this file for a database initialized from init_mysql56.sql.
-- The application does not execute this script automatically.

ALTER TABLE merchant
  ADD COLUMN `customer_registration_enabled` TINYINT NOT NULL DEFAULT 0 AFTER `active`,
  ADD COLUMN `customer_registration_default_tier` CHAR(2) NOT NULL DEFAULT 'V1'
    COMMENT '新自助注册客户默认价格等级：V1～V6' AFTER `customer_registration_enabled`;

CREATE TABLE merchant_email_settings (
  merchant_id BIGINT NOT NULL,
  smtp_host VARCHAR(253) NOT NULL,
  smtp_port INT NOT NULL,
  smtp_username VARCHAR(255) NOT NULL,
  smtp_password_ciphertext VARCHAR(1024) NULL,
  tls_mode VARCHAR(16) NOT NULL,
  sender_email VARCHAR(254) NOT NULL,
  sender_name VARCHAR(100) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (merchant_id)
) ENGINE=InnoDB ROW_FORMAT=COMPACT DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE `user`
  ADD COLUMN `email_verified_at` DATETIME(6) NULL AFTER `auth_version`;

CREATE TABLE customer_registration_challenge (
  merchant_id BIGINT NOT NULL,
  email VARCHAR(128) NOT NULL,
  code_hmac CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  resend_after DATETIME(6) NOT NULL,
  attempt_count INT NOT NULL DEFAULT 0,
  consumed_at DATETIME(6) NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (merchant_id,email),
  KEY idx_customer_registration_expiry (expires_at)
) ENGINE=InnoDB ROW_FORMAT=COMPACT DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
