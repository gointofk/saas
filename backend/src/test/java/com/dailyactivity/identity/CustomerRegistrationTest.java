package com.dailyactivity.identity;

import com.dailyactivity.common.ApiException;
import com.dailyactivity.identity.application.CustomerRegistrationService;
import com.dailyactivity.merchant.domain.port.MerchantSecretProtector;
import com.dailyactivity.support.PrdDatabaseTest;
import com.dailyactivity.support.PrdTestFixture;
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

@DisplayName("买家自助注册邀请码与默认佣金率")
class CustomerRegistrationTest extends PrdDatabaseTest {
    private static final String PASSWORD = "RegistrationPass123!";

    @Autowired
    private CustomerRegistrationService registrations;

    @Autowired
    private MerchantSecretProtector secrets;

    @Test
    @DisplayName("佣金开启时邀请码可留空且不建立推荐关系")
    void invitationCodeIsOptionalWhenCommissionIsEnabled() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=1 WHERE id=?", merchantId);
        String email = "optional-invite-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");

        register(merchantId, email, null);

        Map<String, Object> created = jdbc.queryForMap(
                "SELECT referrer_id,commission_rate FROM `user` WHERE merchant_id=? AND email=?", merchantId, email);
        assertThat(created.get("referrer_id")).isNull();
        assertThat(created.get("commission_rate")).isNull();
        assertThat(customerCount(merchantId, email)).isOne();
        assertThat(challengeConsumedAt(merchantId, email)).isNotNull();
    }

    @Test
    @DisplayName("填写有效邀请码时默认佣金率为 0%")
    void invitationCodeUsesZeroDefaultCommissionRate() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=1 WHERE id=?", merchantId);
        String email = "zero-percent-invite-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");
        register(merchantId, email, data.customerCode());

        Map<String, Object> created = jdbc.queryForMap(
                "SELECT referrer_id,commission_rate FROM `user` WHERE merchant_id=? AND email=?", merchantId, email);
        assertThat(((Number) created.get("referrer_id")).longValue()).isEqualTo(data.customerId());
        assertThat((BigDecimal) created.get("commission_rate")).isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(challengeConsumedAt(merchantId, email)).isNotNull();
    }

    @Test
    @DisplayName("佣金关闭时沿用无邀请码注册且不建立推荐关系")
    void invitationCodeIsNotPresentWhenCommissionIsDisabled() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=0 WHERE id=?", merchantId);
        String email = "commission-off-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");

        register(merchantId, email, null);

        Map<String, Object> created = jdbc.queryForMap(
                "SELECT referrer_id,commission_rate FROM `user` WHERE merchant_id=? AND email=?", merchantId, email);
        assertThat(created.get("referrer_id")).isNull();
        assertThat(created.get("commission_rate")).isNull();
    }

    @Test
    @DisplayName("邀请奖励开启、佣金关闭时有效邀请码仍可注册并获得奖励")
    void referralRewardCanIssueWhenCommissionIsDisabled() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=0, "
                        + "referral_reward_enabled=1, referral_reward_amount=10.00 WHERE id=?",
                merchantId);
        String email = "reward-only-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");

        register(merchantId, email, data.customerCode());

        Map<String, Object> created = jdbc.queryForMap(
                "SELECT id,referrer_id,commission_rate FROM `user` WHERE merchant_id=? AND email=?", merchantId, email);
        assertThat(((Number) created.get("referrer_id")).longValue()).isEqualTo(data.customerId());
        assertThat((BigDecimal) created.get("commission_rate")).isEqualByComparingTo("0.00");
        long referredId = ((Number) created.get("id")).longValue();
        Map<String, Object> reward = jdbc.queryForMap(
                "SELECT reward_amount,status,issued_at FROM referral_reward "
                        + "WHERE merchant_id=? AND referrer_id=? AND referred_customer_id=?",
                merchantId, data.customerId(), referredId);
        assertThat((BigDecimal) reward.get("reward_amount")).isEqualByComparingTo("10.00");
        assertThat(reward.get("status")).isEqualTo("issued");
        assertThat(reward.get("issued_at")).isNotNull();
        assertThat(accountBalance(merchantId, data.customerId())).isEqualByComparingTo("10.00");
    }

    @Test
    @DisplayName("佣金和邀请奖励同时开启时推荐关系、0% 佣金率和奖励可叠加")
    void commissionAndReferralRewardCanStackOnRegistration() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=1, "
                        + "referral_reward_enabled=1, referral_reward_amount=12.50 WHERE id=?",
                merchantId);
        String email = "stacked-reward-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");

        register(merchantId, email, data.customerCode());

        Map<String, Object> created = jdbc.queryForMap(
                "SELECT id,referrer_id,commission_rate FROM `user` WHERE merchant_id=? AND email=?", merchantId, email);
        assertThat(((Number) created.get("referrer_id")).longValue()).isEqualTo(data.customerId());
        assertThat((BigDecimal) created.get("commission_rate")).isEqualByComparingTo("0.00");
        assertThat(rewards(merchantId, data.customerId())).hasSize(1);
        assertThat(accountBalance(merchantId, data.customerId())).isEqualByComparingTo("12.50");
    }

    @Test
    @DisplayName("无效与跨商户邀请码不建号、不消费验证码且不发奖")
    void invalidAndCrossMerchantCodesDoNotCreateCustomersOrRewards() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=1, "
                        + "referral_reward_enabled=1, referral_reward_amount=10.00 WHERE id=?",
                merchantId);
        var other = PrdTestFixture.seed(jdbc, PrdTestFixture.merchant(jdbc,
                "X" + UUID.randomUUID().toString().replace("-", "").substring(0, 20)));

        String invalidEmail = "invalid-reward-code-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, invalidEmail, "123456");
        assertThatThrownBy(() -> register(merchantId, invalidEmail, "ZZZZZZ"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_INVITATION_CODE");

        String foreignEmail = "foreign-reward-code-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, foreignEmail, "123456");
        assertThatThrownBy(() -> register(merchantId, foreignEmail, other.customerCode()))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_INVITATION_CODE");

        assertThat(customerCount(merchantId, invalidEmail)).isZero();
        assertThat(customerCount(merchantId, foreignEmail)).isZero();
        assertThat(challengeConsumedAt(merchantId, invalidEmail)).isNull();
        assertThat(challengeConsumedAt(merchantId, foreignEmail)).isNull();
        assertThat(rewards(merchantId, data.customerId())).isEmpty();
        assertThat(accountBalance(merchantId, data.customerId())).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("已禁止继续获奖的邀请人只记录 blocked 奖励且余额不增加")
    void blockedReferrerRecordsBlockedRewardWithoutBalance() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=1, "
                        + "referral_reward_enabled=1, referral_reward_amount=10.00 WHERE id=?",
                merchantId);
        jdbc.update("INSERT INTO customer_credit_account(merchant_id,customer_id,available_balance,"
                        + "frozen_balance,blocked_from_rewards) VALUES(?,?,0,0,1)",
                merchantId, data.customerId());
        String email = "blocked-referrer-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");

        register(merchantId, email, data.customerCode());

        long referredId = jdbc.queryForObject("SELECT id FROM `user` WHERE merchant_id=? AND email=?",
                Long.class, merchantId, email);
        Map<String, Object> reward = jdbc.queryForMap(
                "SELECT reward_amount,status,issued_at FROM referral_reward "
                        + "WHERE merchant_id=? AND referrer_id=? AND referred_customer_id=?",
                merchantId, data.customerId(), referredId);
        assertThat((BigDecimal) reward.get("reward_amount")).isEqualByComparingTo("10.00");
        assertThat(reward.get("status")).isEqualTo("blocked");
        assertThat(reward.get("issued_at")).isNull();
        assertThat(accountBalance(merchantId, data.customerId())).isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_credit_ledger WHERE merchant_id=? AND customer_id=?",
                Long.class, merchantId, data.customerId())).isZero();
    }

    @Test
    @DisplayName("佣金和邀请奖励均关闭时拒绝非空邀请码")
    void invitationCodeIsRejectedWhenBothFeaturesAreDisabled() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=0, "
                        + "referral_reward_enabled=0 WHERE id=?",
                merchantId);
        String email = "all-referral-features-off-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");

        assertThatThrownBy(() -> register(merchantId, email, data.customerCode()))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("COMMISSION_FEATURE_DISABLED");
        assertThat(customerCount(merchantId, email)).isZero();
        assertThat(challengeConsumedAt(merchantId, email)).isNull();
        assertThat(rewards(merchantId, data.customerId())).isEmpty();
    }

    @Test
    @DisplayName("注册发放的奖励金额按注册当时商户配置快照保存")
    void rewardAmountSnapshotDoesNotChangeWithMerchantConfig() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=0, "
                        + "referral_reward_enabled=1, referral_reward_amount=10.00 WHERE id=?",
                merchantId);
        String firstEmail = "snapshot-first-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, firstEmail, "123456");
        register(merchantId, firstEmail, data.customerCode());

        jdbc.update("UPDATE merchant SET referral_reward_amount=25.00 WHERE id=?", merchantId);
        String secondEmail = "snapshot-second-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, secondEmail, "123456");
        register(merchantId, secondEmail, data.customerCode());

        Map<String, Object> first = jdbc.queryForMap(
                "SELECT rr.reward_amount FROM referral_reward rr JOIN `user` u ON u.id=rr.referred_customer_id "
                        + "WHERE rr.merchant_id=? AND u.email=?",
                merchantId, firstEmail);
        Map<String, Object> second = jdbc.queryForMap(
                "SELECT rr.reward_amount FROM referral_reward rr JOIN `user` u ON u.id=rr.referred_customer_id "
                        + "WHERE rr.merchant_id=? AND u.email=?",
                merchantId, secondEmail);
        assertThat((BigDecimal) first.get("reward_amount")).isEqualByComparingTo("10.00");
        assertThat((BigDecimal) second.get("reward_amount")).isEqualByComparingTo("25.00");
        assertThat(accountBalance(merchantId, data.customerId())).isEqualByComparingTo("35.00");
    }

    @Test
    @DisplayName("停用用户的邀请码无效")
    void disabledCustomerCodeCannotBeUsedAsInvitation() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=1 WHERE id=?", merchantId);
        jdbc.update("UPDATE `user` SET active=0 WHERE id=?", data.customerId());
        String email = "disabled-invite-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");

        assertThatThrownBy(() -> register(merchantId, email, data.customerCode()))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_INVITATION_CODE");

        assertThat(customerCount(merchantId, email)).isZero();
        assertThat(challengeConsumedAt(merchantId, email)).isNull();
    }

    private void register(long merchantId, String email, String inviteCode) {
        registrations.register(merchantId, email, "New Buyer", PASSWORD, PASSWORD, "123456", inviteCode, "127.0.0.1");
    }

    private void issueChallenge(long merchantId, String email, String code) {
        Instant now = Instant.now();
        String hash = secrets.hmacHex("customer-registration-code:v1", merchantId + "\n" + email + "\n" + code);
        jdbc.update("INSERT INTO customer_registration_challenge(merchant_id,email,code_hmac,expires_at,resend_after,attempt_count,consumed_at) "
                        + "VALUES(?,?,?,?,?,0,NULL)",
                merchantId, email, hash, Timestamp.from(now.plusSeconds(600)), Timestamp.from(now));
    }

    private long customerCount(long merchantId, String email) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM `user` WHERE merchant_id=? AND email=?", Long.class, merchantId, email);
    }

    private Object challengeConsumedAt(long merchantId, String email) {
        return jdbc.queryForMap("SELECT consumed_at FROM customer_registration_challenge WHERE merchant_id=? AND email=?",
                merchantId, email).get("consumed_at");
    }

    private List<Map<String, Object>> rewards(long merchantId, long referrerId) {
        return jdbc.queryForList("SELECT * FROM referral_reward WHERE merchant_id=? AND referrer_id=?",
                merchantId, referrerId);
    }

    private BigDecimal accountBalance(long merchantId, long customerId) {
        return jdbc.queryForObject("SELECT COALESCE((SELECT available_balance FROM customer_credit_account "
                        + "WHERE merchant_id=? AND customer_id=?),0)",
                BigDecimal.class, merchantId, customerId);
    }
}
