package com.dailyactivity.reward;

import com.dailyactivity.common.ApiException;
import com.dailyactivity.auth.domain.Principal;
import com.dailyactivity.order.application.OrderService;
import com.dailyactivity.reward.application.ReferralRewardService;
import com.dailyactivity.support.PrdDatabaseTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("PRD 邀请注册奖励抵扣与清空")
class PrdReferralRewardTest extends PrdDatabaseTest {
    @Autowired
    private ReferralRewardService rewards;

    @Test
    @DisplayName("创建订单冻结奖励，审核通过转为已使用且不改变佣金基数")
    void orderCreationFreezesRewardAndApprovalUsesItWithoutChangingCommissionBase() {
        setBalance("10.00", "0.00");

        Map<String, Object> created = createRewardOrder(1, true);
        long id = orderId(created);

        assertThat((BigDecimal) created.get("creditAmount")).isEqualByComparingTo("10.00");
        assertThat((BigDecimal) created.get("preCreditTotal")).isEqualByComparingTo("110.00");
        assertThat((BigDecimal) created.get("total")).isEqualByComparingTo("100.00");
        assertThat(created).containsEntry("paymentStatus", "unpaid").containsEntry("creditAuditPending", false);
        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(accountBalance().get("frozen_balance")).isEqualTo(new BigDecimal("10.00"));
        assertThat(application(id)).containsEntry("status", "frozen").containsEntry("attempt_no", 1);

        Map<String, Object> approved = orders.decideAudit(seller(), id,
                new OrderService.AuditDecision("approved", "Reward checked", version(created)));

        assertThat(approved).containsEntry("creditAuditPending", false);
        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(accountBalance().get("frozen_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(application(id)).containsEntry("status", "used").containsEntry("attempt_no", 1);
        assertThat(jdbc.queryForObject(
                "SELECT base_amount FROM commission_accrual WHERE order_id=?", BigDecimal.class, id))
                .isEqualByComparingTo("90.00");
        assertThat(jdbc.queryForObject(
                "SELECT commission_amount FROM commission_accrual WHERE order_id=?", BigDecimal.class, id))
                .isEqualByComparingTo("4.50");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_credit_ledger WHERE merchant_id=? AND customer_id=? AND entry_type='freeze'",
                Long.class, data.customer().merchantId(), data.customerId())).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_credit_ledger WHERE merchant_id=? AND customer_id=? AND entry_type='use'",
                Long.class, data.customer().merchantId(), data.customerId())).isEqualTo(1L);
        Map<String, Object> summary = rewards.customerSummary(customer());
        assertThat((BigDecimal) summary.get("availableBalance")).isEqualByComparingTo("0.00");
        assertThat((BigDecimal) summary.get("totalUsed")).isEqualByComparingTo("10.00");
    }

    @Test
    @DisplayName("审核拒绝和客户取消都会退回冻结奖励")
    void rejectionAndCancellationReleaseFrozenReward() {
        setBalance("10.00", "0.00");
        Map<String, Object> rejectedOrder = createRewardOrder(1, true);
        long rejectedId = orderId(rejectedOrder);

        orders.decideAudit(seller(), rejectedId,
                new OrderService.AuditDecision("rejected", "Reward abuse", version(rejectedOrder)));

        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("10.00"));
        assertThat(accountBalance().get("frozen_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(application(rejectedId)).containsEntry("status", "refunded");

        Map<String, Object> cancelledOrder = createRewardOrder(1, true);
        long cancelledId = orderId(cancelledOrder);
        orders.cancel(customer(), cancelledId, "Changed mind", version(cancelledOrder));

        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("10.00"));
        assertThat(accountBalance().get("frozen_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(application(cancelledId)).containsEntry("status", "refunded");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_credit_ledger WHERE merchant_id=? AND customer_id=? AND entry_type='release'",
                Long.class, data.customer().merchantId(), data.customerId())).isEqualTo(2L);
    }

    @Test
    @DisplayName("打回审核重新冻结已使用奖励并递增尝试次数")
    void returningOrderToAuditRefreezesUsedReward() {
        setBalance("10.00", "0.00");
        Map<String, Object> created = createRewardOrder(1, true);
        long id = orderId(created);
        Map<String, Object> approved = orders.decideAudit(seller(), id,
                new OrderService.AuditDecision("approved", "Approved", version(created)));

        Map<String, Object> returned = orders.returnToAudit(seller(), id,
                new OrderService.ReturnToAudit(version(approved)));

        assertThat(returned).containsEntry("auditStatus", "pending").containsEntry("creditAuditPending", false);
        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(accountBalance().get("frozen_balance")).isEqualTo(new BigDecimal("10.00"));
        assertThat(application(id)).containsEntry("status", "frozen").containsEntry("attempt_no", 2);
        assertThat((BigDecimal) rewards.customerSummary(customer()).get("totalUsed")).isEqualByComparingTo("10.00");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_credit_ledger WHERE merchant_id=? AND customer_id=? AND entry_type='refreeze'",
                Long.class, data.customer().merchantId(), data.customerId())).isEqualTo(1L);

        orders.decideAudit(seller(), id, new OrderService.AuditDecision("approved", "Approved again", version(returned)));

        assertThat(application(id)).containsEntry("status", "used").containsEntry("attempt_no", 2);
        assertThat(accountBalance().get("frozen_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat((BigDecimal) rewards.customerSummary(customer()).get("totalUsed")).isEqualByComparingTo("10.00");
    }

    @Test
    @DisplayName("打回审核后最终退回的奖励不再计入已使用")
    void refundedRewardIsRemovedFromTotalUsed() {
        setBalance("10.00", "0.00");
        Map<String, Object> created = createRewardOrder(1, true);
        long id = orderId(created);
        Map<String, Object> approved = orders.decideAudit(seller(), id,
                new OrderService.AuditDecision("approved", "Approved", version(created)));
        Map<String, Object> returned = orders.returnToAudit(seller(), id,
                new OrderService.ReturnToAudit(version(approved)));

        orders.decideAudit(seller(), id, new OrderService.AuditDecision("rejected", "Rejected after return", version(returned)));

        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("10.00"));
        assertThat(accountBalance().get("frozen_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(application(id)).containsEntry("status", "refunded");
        assertThat((BigDecimal) rewards.customerSummary(customer()).get("totalUsed")).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("待核验付款申报存在时不能通过审核编辑或优惠将现金应付改为 0")
    void pendingSubmissionBlocksZeroCashAmount() {
        jdbc.update("UPDATE merchant SET shipping_fee_v1=0.00 WHERE id=?", data.customer().merchantId());
        setBalance("10.00", "0.00");
        Map<String, Object> created = createRewardOrder(1, true);
        long id = orderId(created);
        assertThat((BigDecimal) created.get("total")).isEqualByComparingTo("80.00");

        Map<String, Object> declared = submitPayment(customer(), id, new OrderService.PaymentRequest(
                data.channelId(), "pending-zero-cash", new BigDecimal("80.00"), version(created)));
        assertThat(declared).containsEntry("paymentStatus", "pending_verification");
        int stockBefore = jdbc.queryForObject("SELECT stock_available FROM product WHERE id=?", Integer.class, data.productId());

        assertThatThrownBy(() -> orders.updateAudit(seller(), id, new OrderService.AuditUpdate(
                List.of(new OrderService.AuditEditItem(data.productId(), 1, new BigDecimal("10.00"))),
                "协商减额", version(declared))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PAYMENT_SUBMISSION_PENDING");
        assertThatThrownBy(() -> orders.decideAudit(seller(), id, new OrderService.AuditDecision(
                "approved", null, version(declared), new BigDecimal("80.00"))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PAYMENT_SUBMISSION_PENDING");

        assertThat(jdbc.queryForObject("SELECT stock_available FROM product WHERE id=?", Integer.class, data.productId()))
                .isEqualTo(stockBefore);
        assertThat(jdbc.queryForObject("SELECT order_status FROM sales_order WHERE id=?", String.class, id)).isEqualTo("pending");
        assertThat(jdbc.queryForObject("SELECT audit_status FROM sales_order WHERE id=?", String.class, id)).isEqualTo("pending");
        assertThat(jdbc.queryForObject("SELECT payment_status FROM sales_order WHERE id=?", String.class, id))
                .isEqualTo("pending_verification");
        assertThat(jdbc.queryForObject("SELECT status FROM payment_submission WHERE order_id=?", String.class, id))
                .isEqualTo("pending");
    }

    @Test
    @DisplayName("全额奖励抵扣订单现金应付为 0，但仍需人工审核且通过后不可编辑或取消")
    void fullRewardCoverageStillRequiresManualAudit() {
        setBalance("110.00", "0.00");
        Map<String, Object> created = createRewardOrder(1, true);
        long id = orderId(created);

        assertThat((BigDecimal) created.get("creditAmount")).isEqualByComparingTo("110.00");
        assertThat((BigDecimal) created.get("total")).isEqualByComparingTo("0.00");
        assertThat(created).containsEntry("paymentStatus", "paid").containsEntry("creditAuditPending", true);
        assertThat(jdbc.queryForObject(
                "SELECT payment_status FROM sales_order WHERE id=?", String.class, id)).isEqualTo("paid");
        assertThat(jdbc.queryForObject(
                "SELECT audit_status FROM sales_order WHERE id=?", String.class, id)).isEqualTo("pending");
        assertThat(orders.adminOrders(seller(), null, null, null, null, null, 1).total()).isZero();
        assertThat(orders.auditOrders(seller(), "pending", null, 1).total()).isEqualTo(1);
        assertThatThrownBy(() -> orders.submitPayment(customer(), id,
                new OrderService.PaymentRequest(data.channelId(), "full-credit-tx", BigDecimal.ZERO, version(created))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PAYMENT_NOT_ALLOWED");

        Map<String, Object> approved = orders.decideAudit(seller(), id,
                new OrderService.AuditDecision("approved", "Full reward order reviewed", version(created)));

        assertThat(approved).containsEntry("creditAuditPending", false).containsEntry("paymentStatus", "paid");
        assertThat(orders.adminOrders(seller(), null, null, null, null, null, 1).total()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT amount FROM billing_entry WHERE order_id=? AND bill_type='order_receivable'",
                BigDecimal.class, id)).isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM billing_entry WHERE order_id=? AND bill_type='order_receivable'",
                String.class, id)).isEqualTo("paid");
        assertThatThrownBy(() -> orders.updateCustomer(customer(), id,
                new OrderService.CustomerUpdate(data.addressId(), "Too late",
                        List.of(new OrderService.OrderEditItem(data.productId(), 1, new BigDecimal("90.00"))),
                        version(approved))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("ORDER_NOT_EDITABLE");
        assertThatThrownBy(() -> orders.cancel(customer(), id, "Too late", version(approved)))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("ORDER_NOT_CANCELLABLE");
    }

    @Test
    @DisplayName("商家清空可用余额后禁止继续获奖并保留 blocked 记录")
    void clearingRewardsBlocksFutureRewards() {
        setBalance("25.00", "0.00");

        Map<String, Object> summary = rewards.clearRewards(seller(), data.customerId(), "Abuse detected");

        assertThat((BigDecimal) summary.get("availableBalance")).isEqualByComparingTo("0.00");
        assertThat(summary).containsEntry("blockedFromRewards", true);
        assertThat(accountBalance().get("blocked_from_rewards")).isEqualTo(true);
        assertThat(jdbc.queryForObject(
                "SELECT note FROM customer_credit_ledger WHERE merchant_id=? AND customer_id=? AND entry_type='clear'",
                String.class, data.customer().merchantId(), data.customerId())).isEqualTo("Abuse detected");

        String referredEmail = "blocked-referral-" + UUID.randomUUID() + "@test.local";
        String passwordHash = jdbc.queryForObject("SELECT password_hash FROM `user` WHERE id=?",
                String.class, data.customerId());
        jdbc.update("INSERT INTO `user`(merchant_id,email,name,password_hash,code,customer_type,price_tier,active,"
                        + "referrer_id,commission_rate,auth_version,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,?,?,?,CONCAT('BLK',SUBSTRING(REPLACE(UUID(),'-',''),1,5)),'regular','V1',1,?,0,0,?,?)",
                data.customer().merchantId(), referredEmail, "Blocked Referral Customer", passwordHash,
                data.customerId(), data.sellerId(), data.sellerId());
        long referredId = jdbc.queryForObject("SELECT id FROM `user` WHERE merchant_id=? AND email=?",
                Long.class, data.customer().merchantId(), referredEmail);

        rewards.issueOnRegistration(data.customer().merchantId(), data.customerId(), referredId,
                true, new BigDecimal("10.00"), Instant.now());

        Map<String, Object> after = rewards.customerSummary(customer());
        assertThat((BigDecimal) after.get("availableBalance")).isEqualByComparingTo("0.00");
        assertThat((BigDecimal) after.get("totalEarned")).isEqualByComparingTo("0.00");
        assertThat(((Number) after.get("invitationCount")).longValue()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM referral_reward WHERE merchant_id=? AND referrer_id=? AND referred_customer_id=?",
                String.class, data.customer().merchantId(), data.customerId(), referredId)).isEqualTo("blocked");
    }

    @Test
    @DisplayName("存在冻结余额或非法清空原因时拒绝清空")
    void clearingRewardsValidatesFrozenBalanceAndReason() {
        setBalance("10.00", "5.00");

        assertThatThrownBy(() -> rewards.clearRewards(seller(), data.customerId(), "Abuse detected"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("REFERRAL_REWARD_BALANCE_FROZEN");

        setBalance("10.00", "0.00");
        assertThatThrownBy(() -> rewards.clearRewards(seller(), data.customerId(), "   "))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_REFERRAL_REWARD_REASON");
        assertThatThrownBy(() -> rewards.clearRewards(seller(), data.customerId(), "x".repeat(501)))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_REFERRAL_REWARD_REASON");
        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("10.00"));
        assertThat(accountBalance().get("blocked_from_rewards")).isEqualTo(false);
    }

    @Test
    @DisplayName("商家撤回已发放奖励时扣减可用余额、更新状态并写入撤回流水")
    void withdrawIssuedRewardDeductsBalanceAndUpdatesStatus() {
        long merchantId = data.customer().merchantId();
        Instant issuedAt = Instant.parse("2026-12-03T10:00:00Z");
        rewards.issueOnRegistration(merchantId, data.referrerId(), data.customerId(),
                true, new BigDecimal("12.50"), issuedAt);
        long rewardId = jdbc.queryForObject(
                "SELECT id FROM referral_reward WHERE merchant_id=? AND referred_customer_id=?",
                Long.class, merchantId, data.customerId());

        Map<String, Object> withdrawn = rewards.withdrawReward(seller(), rewardId);

        assertThat(withdrawn)
                .containsEntry("id", rewardId)
                .containsEntry("status", "withdrawn");
        assertThat((BigDecimal) withdrawn.get("rewardAmount")).isEqualByComparingTo("12.50");
        Map<String, Object> account = jdbc.queryForMap(
                "SELECT available_balance,frozen_balance,blocked_from_rewards "
                        + "FROM customer_credit_account WHERE merchant_id=? AND customer_id=?",
                merchantId, data.referrerId());
        assertThat(account.get("available_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(account.get("frozen_balance")).isEqualTo(new BigDecimal("0.00"));
        assertThat(account.get("blocked_from_rewards")).isEqualTo(false);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM referral_reward WHERE merchant_id=? AND id=?",
                String.class, merchantId, rewardId)).isEqualTo("withdrawn");
        Map<String, Object> ledger = jdbc.queryForMap(
                "SELECT entry_type,amount,available_delta,frozen_delta,available_after,frozen_after,"
                        + "business_key,created_by_user_id,created_by_type FROM customer_credit_ledger "
                        + "WHERE merchant_id=? AND customer_id=? AND entry_type='withdraw'",
                merchantId, data.referrerId());
        assertThat(ledger)
                .containsEntry("entry_type", "withdraw")
                .containsEntry("business_key", "reward:withdraw:" + merchantId + ":" + rewardId)
                .containsEntry("created_by_user_id", data.sellerId())
                .containsEntry("created_by_type", "seller");
        assertThat((BigDecimal) ledger.get("amount")).isEqualByComparingTo("12.50");
        assertThat((BigDecimal) ledger.get("available_delta")).isEqualByComparingTo("-12.50");
        assertThat((BigDecimal) ledger.get("frozen_delta")).isEqualByComparingTo("0.00");
        assertThat((BigDecimal) ledger.get("available_after")).isEqualByComparingTo("0.00");
        assertThat((BigDecimal) ledger.get("frozen_after")).isEqualByComparingTo("0.00");

        assertThat(rewards.adminCreditRecords(seller(), "withdrawn", null, null, null, 1).total()).isEqualTo(1);
        assertThat(rewards.adminCreditLedger(seller(), "withdraw", null, null, null, 1).total()).isEqualTo(1);
        Map<String, Object> summary = rewards.adminSummary(seller(), data.referrerId());
        assertThat((BigDecimal) summary.get("availableBalance")).isEqualByComparingTo("0.00");
        assertThat((BigDecimal) summary.get("totalEarned")).isEqualByComparingTo("0.00");
        assertThat(((Number) summary.get("invitationCount")).longValue()).isEqualTo(1);
    }

    @Test
    @DisplayName("撤回奖励校验可用余额、状态、商户归属和 credits 权限")
    void withdrawRewardEnforcesBalanceStateMerchantScopeAndPermission() {
        long merchantId = data.customer().merchantId();
        rewards.issueOnRegistration(merchantId, data.referrerId(), data.customerId(),
                true, new BigDecimal("10.00"), Instant.parse("2026-12-03T10:00:00Z"));
        long rewardId = jdbc.queryForObject(
                "SELECT id FROM referral_reward WHERE merchant_id=? AND referred_customer_id=?",
                Long.class, merchantId, data.customerId());
        jdbc.update("UPDATE customer_credit_account SET available_balance=5.00 "
                + "WHERE merchant_id=? AND customer_id=?", merchantId, data.referrerId());

        assertThatThrownBy(() -> rewards.withdrawReward(seller(), rewardId))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("REFERRAL_REWARD_BALANCE_INSUFFICIENT");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM referral_reward WHERE merchant_id=? AND id=?",
                String.class, merchantId, rewardId)).isEqualTo("issued");

        var other = com.dailyactivity.support.PrdTestFixture.seed(jdbc,
                com.dailyactivity.support.PrdTestFixture.merchant(jdbc,
                        "W" + UUID.randomUUID().toString().replace("-", "").substring(0, 20)));
        assertThatThrownBy(() -> rewards.withdrawReward(other.seller(), rewardId))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("NOT_FOUND");

        Principal restricted = com.dailyactivity.support.PrdTestFixture.seedRestrictedSeller(jdbc, data.sellerId());
        assertThatThrownBy(() -> rewards.withdrawReward(restricted, rewardId))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("FORBIDDEN");

        jdbc.update("UPDATE customer_credit_account SET available_balance=10.00 "
                + "WHERE merchant_id=? AND customer_id=?", merchantId, data.referrerId());
        rewards.withdrawReward(seller(), rewardId);
        assertThatThrownBy(() -> rewards.withdrawReward(seller(), rewardId))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("REFERRAL_REWARD_NOT_WITHDRAWABLE");
        assertThat(jdbc.queryForObject(
                "SELECT available_balance FROM customer_credit_account WHERE merchant_id=? AND customer_id=?",
                BigDecimal.class, merchantId, data.referrerId())).isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_credit_ledger WHERE merchant_id=? AND customer_id=? AND entry_type='withdraw'",
                Long.class, merchantId, data.referrerId())).isEqualTo(1L);
    }

    @Test
    @DisplayName("跨商户不能查看或清空其他商户客户的奖励账户")
    void rewardAdministrationIsMerchantScoped() {
        var other = com.dailyactivity.support.PrdTestFixture.seed(jdbc,
                com.dailyactivity.support.PrdTestFixture.merchant(jdbc,
                        "R" + UUID.randomUUID().toString().replace("-", "").substring(0, 20)));
        setBalance("10.00", "0.00");

        assertThatThrownBy(() -> rewards.adminSummary(other.seller(), data.customerId()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> rewards.adminRecords(other.seller(), data.customerId(), 1))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> rewards.clearRewards(other.seller(), data.customerId(), "Foreign clear"))
                .isInstanceOf(ApiException.class);
        assertThat(accountBalance().get("available_balance")).isEqualTo(new BigDecimal("10.00"));
        assertThat(accountBalance().get("blocked_from_rewards")).isEqualTo(false);
    }

    @Test
    @DisplayName("卖家抵扣金获取记录支持筛选并严格按商户和菜单权限隔离")
    void sellerCreditRecordsSupportFiltersAndMerchantScope() {
        Instant createdAt = Instant.parse("2026-12-01T10:00:00Z");
        Instant lastVisitAt = Instant.parse("2026-11-30T08:15:00Z");
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE `user` SET last_visit_ip=?, last_login_at=? WHERE id=?",
                "203.0.113.44", Timestamp.from(lastVisitAt), data.customerId());
        rewards.issueOnRegistration(merchantId, data.referrerId(), data.customerId(),
                true, new BigDecimal("12.50"), createdAt);
        jdbc.update("UPDATE referral_reward SET created_at=? WHERE merchant_id=? AND referred_customer_id=?",
                Timestamp.from(createdAt), merchantId, data.customerId());

        var matching = rewards.adminCreditRecords(seller(), null, "Test Referrer", null, null, 1);

        assertThat(matching.total()).isEqualTo(1);
        assertThat(matching.items()).hasSize(1);
        Map<String, Object> item = matching.items().get(0);
        assertThat(item)
                .containsEntry("referrerName", "Test Referrer")
                .containsEntry("referredName", "Test Customer")
                .containsEntry("referredEmail", data.customerEmail())
                .containsEntry("referredLastVisitIp", "203.0.113.44")
                .containsEntry("referredLastVisitAt", lastVisitAt)
                .containsEntry("status", "issued");
        assertThat((String) item.get("referrerEmail")).contains("referrer-");
        assertThat((BigDecimal) item.get("rewardAmount")).isEqualByComparingTo("12.50");
        assertThat(rewards.adminRecords(seller(), data.referrerId(), 1).items().get(0))
                .containsEntry("referredLastVisitIp", "203.0.113.44")
                .containsEntry("referredLastVisitAt", lastVisitAt);
        Principal referrer = new Principal(data.referrerId(), "customer", 0, merchantId);
        assertThat(rewards.customerRecords(referrer, 1).items().get(0))
                .doesNotContainKey("referredLastVisitIp")
                .doesNotContainKey("referredLastVisitAt");
        assertThat(rewards.adminCreditRecords(seller(), "blocked", "Test Customer", null, null, 1).total()).isZero();
        assertThat(rewards.adminCreditRecords(seller(), "issued", "Test Customer",
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-02T00:00:00Z"), 1).total()).isEqualTo(1);
        assertThat(rewards.adminCreditRecords(seller(), "issued", "Test Customer",
                Instant.parse("2026-12-02T00:00:00Z"), null, 1).total()).isZero();

        assertThatThrownBy(() -> rewards.adminCreditRecords(seller(), "pending", null, null, null, 1))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_CREDIT_STATUS");
        assertThatThrownBy(() -> rewards.adminCreditRecords(seller(), null, null,
                Instant.parse("2026-12-02T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z"), 1))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_DATE_RANGE");

        var other = com.dailyactivity.support.PrdTestFixture.seed(jdbc,
                com.dailyactivity.support.PrdTestFixture.merchant(jdbc,
                        "R" + UUID.randomUUID().toString().replace("-", "").substring(0, 20)));
        assertThat(rewards.adminCreditRecords(other.seller(), null, "Test Referrer", null, null, 1).total()).isZero();

        Principal restricted = com.dailyactivity.support.PrdTestFixture.seedRestrictedSeller(jdbc, data.sellerId());
        assertThatThrownBy(() -> rewards.adminCreditRecords(restricted, null, null, null, null, 1))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("FORBIDDEN");
    }

    @Test
    @DisplayName("卖家抵扣金使用流水支持按类型、关键字和日期筛选并隔离商户")
    void sellerCreditLedgerSupportsFiltersAndMerchantScope() {
        long merchantId = data.customer().merchantId();
        setBalance("10.00", "0.00");
        Map<String, Object> created = createRewardOrder(1, true);
        long createdOrderId = orderId(created);
        String orderNo = jdbc.queryForObject("SELECT order_no FROM sales_order WHERE id=?", String.class, createdOrderId);
        orders.decideAudit(seller(), createdOrderId,
                new OrderService.AuditDecision("approved", "Reward checked", version(created)));
        Instant createdAt = Instant.parse("2026-12-01T10:00:00Z");
        jdbc.update("UPDATE customer_credit_ledger SET created_at=? WHERE merchant_id=? AND customer_id=?",
                Timestamp.from(createdAt), merchantId, data.customerId());

        var all = rewards.adminCreditLedger(seller(), null, null, null, null, 1);

        assertThat(all.total()).isEqualTo(2);
        assertThat(all.items()).allSatisfy(item -> {
            assertThat(item).containsEntry("customerName", "Test Customer");
            assertThat(item).containsEntry("customerCode", data.customerCode());
            assertThat(item).containsEntry("customerEmail", data.customerEmail());
            assertThat(item).containsEntry("orderNo", orderNo);
        });
        assertThat(rewards.adminCreditLedger(seller(), "freeze", null, null, null, 1).total()).isEqualTo(1);
        assertThat(rewards.adminCreditLedger(seller(), "use", null, null, null, 1).total()).isEqualTo(1);
        assertThat(rewards.adminCreditLedger(seller(), null, orderNo, null, null, 1).total()).isEqualTo(2);
        assertThat(rewards.adminCreditLedger(seller(), null, data.customerCode(), null, null, 1).total()).isEqualTo(2);
        assertThat(rewards.adminCreditLedger(seller(), null, null,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-02T00:00:00Z"), 1).total()).isEqualTo(2);
        assertThat(rewards.adminCreditLedger(seller(), null, null,
                Instant.parse("2026-12-02T00:00:00Z"), null, 1).total()).isZero();

        assertThat(rewards.adminCreditLedger(seller(), "withdraw", null, null, null, 1).total()).isZero();
        assertThatThrownBy(() -> rewards.adminCreditLedger(seller(), "pending", null, null, null, 1))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_CREDIT_ENTRY_TYPE");

        var other = com.dailyactivity.support.PrdTestFixture.seed(jdbc,
                com.dailyactivity.support.PrdTestFixture.merchant(jdbc,
                        "R" + UUID.randomUUID().toString().replace("-", "").substring(0, 20)));
        assertThat(rewards.adminCreditLedger(other.seller(), null, null, null, null, 1).total()).isZero();

        Principal restricted = com.dailyactivity.support.PrdTestFixture.seedRestrictedSeller(jdbc, data.sellerId());
        assertThatThrownBy(() -> rewards.adminCreditLedger(restricted, null, null, null, null, 1))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("FORBIDDEN");
    }

    private Map<String, Object> createRewardOrder(int quantity, boolean useReferralReward) {
        carts.set(customer(), data.productId(), quantity);
        Map<String, Object> quote = orders.quote(customer(),
                new OrderService.QuoteRequest(data.addressId(),
                        List.of(new OrderService.CartRequest(data.productId(), quantity))));
        return orders.create(customer(), new OrderService.CreateRequest(
                (String) quote.get("quoteToken"),
                "Referral reward order",
                List.of(new OrderService.CartRequest(data.productId(), quantity)),
                data.addressId(),
                useReferralReward));
    }

    private void setBalance(String available, String frozen) {
        jdbc.update("INSERT INTO customer_credit_account(merchant_id,customer_id,available_balance,"
                        + "frozen_balance,blocked_from_rewards) VALUES(?,?,?,?,0) "
                        + "ON DUPLICATE KEY UPDATE available_balance=VALUES(available_balance),"
                        + "frozen_balance=VALUES(frozen_balance),blocked_from_rewards=0",
                data.customer().merchantId(), data.customerId(),
                new BigDecimal(available), new BigDecimal(frozen));
    }

    private Map<String, Object> accountBalance() {
        return jdbc.queryForMap("SELECT available_balance,frozen_balance,blocked_from_rewards "
                        + "FROM customer_credit_account WHERE merchant_id=? AND customer_id=?",
                data.customer().merchantId(), data.customerId());
    }

    private Map<String, Object> application(long orderId) {
        return jdbc.queryForMap("SELECT status,attempt_no FROM order_credit_application "
                        + "WHERE merchant_id=? AND order_id=?",
                data.customer().merchantId(), orderId);
    }

    private Instant version(Map<String, Object> order) {
        return (Instant) order.get("updatedAt");
    }
}
