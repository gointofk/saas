-- Existing databases only: run once after confirming merchant.referral_reward_enabled,
-- merchant.referral_reward_amount, sales_order.credit_amount, and the four referral reward
-- tables are absent.
-- Do not execute this file for a database initialized from init_mysql56.sql.
-- MySQL DDL commits implicitly; take a backup and review before running.
-- Existing merchants remain disabled by default and existing orders get credit_amount = 0.00.
-- The application does not execute this script automatically.

ALTER TABLE merchant
  ADD COLUMN `referral_reward_enabled` TINYINT NOT NULL DEFAULT 0 COMMENT '是否启用邀请注册奖励' AFTER `commission_enabled`,
  ADD COLUMN `referral_reward_amount` DECIMAL(18,2) NOT NULL DEFAULT 10.00 COMMENT '每邀请 1 人注册的奖励金额' AFTER `referral_reward_enabled`;

ALTER TABLE `sales_order`
  ADD COLUMN `credit_amount` DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '邀请奖励抵扣金额' AFTER `discount_amount`;

-- 邀请注册奖励发放记录，同一商户内同一被邀请客户只发一次
CREATE TABLE `referral_reward` (
  `merchant_id` BIGINT NOT NULL COMMENT '所属商户ID',
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `referrer_id` BIGINT NOT NULL COMMENT '邀请人客户ID',
  `referred_customer_id` BIGINT NOT NULL COMMENT '被邀请客户ID',
  `reward_amount` DECIMAL(18,2) NOT NULL COMMENT '注册时奖励金额快照',
  `status` VARCHAR(16) NOT NULL DEFAULT 'issued' COMMENT '状态：issued已发放，blocked邀请人已禁止获奖',
  `issued_at` DATETIME(6) NULL COMMENT '发放时间（UTC）',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_referral_reward_referred` (`merchant_id`,`referred_customer_id`),
  KEY `idx_referral_reward_referrer` (`merchant_id`,`referrer_id`,`created_at`,`id`),
  KEY `idx_referral_reward_status` (`merchant_id`,`status`,`created_at`,`id`)
) ENGINE=InnoDB ROW_FORMAT=COMPACT DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='邀请注册奖励发放记录';

-- 客户邀请奖励账户；只能用于本商户订单抵扣，不可提现
CREATE TABLE `customer_credit_account` (
  `merchant_id` BIGINT NOT NULL COMMENT '所属商户ID',
  `customer_id` BIGINT NOT NULL COMMENT '客户用户ID',
  `available_balance` DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '可用抵扣余额',
  `frozen_balance` DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '待审核订单冻结余额',
  `blocked_from_rewards` TINYINT NOT NULL DEFAULT 0 COMMENT '是否禁止继续获得邀请奖励',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间（UTC）',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '更新时间（UTC）',
  PRIMARY KEY (`merchant_id`,`customer_id`),
  KEY `idx_credit_account_blocked` (`merchant_id`,`blocked_from_rewards`,`customer_id`)
) ENGINE=InnoDB ROW_FORMAT=COMPACT DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='客户邀请奖励账户';

-- 客户抵扣金追加流水；不删除历史
CREATE TABLE `customer_credit_ledger` (
  `merchant_id` BIGINT NOT NULL COMMENT '所属商户ID',
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `customer_id` BIGINT NOT NULL COMMENT '客户用户ID',
  `order_id` BIGINT NULL COMMENT '关联订单ID',
  `entry_type` VARCHAR(16) NOT NULL COMMENT '流水类型：issued/freeze/use/release/refreeze/clear',
  `amount` DECIMAL(18,2) NOT NULL COMMENT '本次发生金额',
  `available_delta` DECIMAL(18,2) NOT NULL COMMENT '可用余额变动',
  `frozen_delta` DECIMAL(18,2) NOT NULL COMMENT '冻结余额变动',
  `available_after` DECIMAL(18,2) NOT NULL COMMENT '变动后可用余额',
  `frozen_after` DECIMAL(18,2) NOT NULL COMMENT '变动后冻结余额',
  `business_key` VARCHAR(128) NOT NULL COMMENT '业务唯一键',
  `note` VARCHAR(500) NULL COMMENT '备注或原因',
  `created_by_user_id` BIGINT NULL COMMENT '操作人ID',
  `created_by_type` VARCHAR(16) NOT NULL DEFAULT 'system' COMMENT '操作人类型',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_credit_ledger_business` (`business_key`),
  KEY `idx_credit_ledger_customer` (`merchant_id`,`customer_id`,`created_at`,`id`),
  KEY `idx_credit_ledger_order` (`merchant_id`,`order_id`,`id`)
) ENGINE=InnoDB ROW_FORMAT=COMPACT DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='客户抵扣金追加流水';

-- 订单邀请奖励抵扣申请；一订单一行，随审核状态冻结、使用或退回
CREATE TABLE `order_credit_application` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `merchant_id` BIGINT NOT NULL COMMENT '所属商户ID',
  `order_id` BIGINT NOT NULL COMMENT '订单ID',
  `customer_id` BIGINT NOT NULL COMMENT '客户用户ID',
  `amount` DECIMAL(18,2) NOT NULL COMMENT '本订单抵扣金额',
  `status` VARCHAR(16) NOT NULL DEFAULT 'frozen' COMMENT '状态：frozen待审核冻结，used已使用，refunded已退回',
  `attempt_no` INT NOT NULL DEFAULT 1 COMMENT '审核尝试次数，用于打回审核后生成唯一流水',
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间（UTC）',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '更新时间（UTC）',
  `updated_by_user_id` BIGINT NULL COMMENT '最后更新用户ID',
  `updated_by_type` VARCHAR(16) NOT NULL DEFAULT 'customer' COMMENT '最后更新用户类型',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_credit_order` (`order_id`),
  KEY `idx_order_credit_customer` (`merchant_id`,`customer_id`,`status`,`id`)
) ENGINE=InnoDB ROW_FORMAT=COMPACT DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单邀请奖励抵扣申请';
