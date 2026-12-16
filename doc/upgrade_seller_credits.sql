-- Existing databases only: run once after confirming the referral_reward and
-- customer_credit_ledger tables already exist and the indexes below are absent.
-- Do not execute this file for a database initialized from init_mysql56.sql.
-- MySQL DDL commits implicitly; take a backup and review before running.
-- The application does not execute this script automatically.

-- Add the fixed seller menu and grant it to existing merchant administrators.
-- Ordinary members keep their current permissions until a merchant administrator grants this menu.
INSERT INTO permission_menu(menu_code, name, sort_no)
SELECT 'credits', '抵扣金', 45
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM permission_menu WHERE menu_code = 'credits');

INSERT INTO seller_permission(seller_id, menu_code, created_by_type, updated_by_type)
SELECT s.id, 'credits', 'platform', 'platform'
FROM seller s
WHERE s.merchant_admin = 1
  AND s.deleted = 0
  AND NOT EXISTS (
    SELECT 1
    FROM seller_permission p
    WHERE p.seller_id = s.id
      AND p.menu_code = 'credits'
      AND p.deleted = 0
  );

-- Global merchant-scoped reward queries.
ALTER TABLE referral_reward
  ADD KEY idx_referral_reward_merchant_created (merchant_id, created_at, id);

ALTER TABLE customer_credit_ledger
  ADD KEY idx_credit_ledger_merchant_created (merchant_id, created_at, id),
  ADD KEY idx_credit_ledger_merchant_type_created (merchant_id, entry_type, created_at, id);
