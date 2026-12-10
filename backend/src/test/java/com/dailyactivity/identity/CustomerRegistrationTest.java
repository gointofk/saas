package com.dailyactivity.identity;

import com.dailyactivity.common.ApiException;
import com.dailyactivity.identity.application.CustomerRegistrationService;
import com.dailyactivity.merchant.domain.port.MerchantSecretProtector;
import com.dailyactivity.support.PrdDatabaseTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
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
    @DisplayName("填写有效邀请码时默认佣金率为 7%")
    void invitationCodeUsesSevenPercentDefaultCommissionRate() {
        long merchantId = data.customer().merchantId();
        jdbc.update("UPDATE merchant SET customer_registration_enabled=1, commission_enabled=1 WHERE id=?", merchantId);
        String email = "seven-percent-invite-" + UUID.randomUUID() + "@test.local";
        issueChallenge(merchantId, email, "123456");
        register(merchantId, email, data.customerCode());

        Map<String, Object> created = jdbc.queryForMap(
                "SELECT referrer_id,commission_rate FROM `user` WHERE merchant_id=? AND email=?", merchantId, email);
        assertThat(((Number) created.get("referrer_id")).longValue()).isEqualTo(data.customerId());
        assertThat((BigDecimal) created.get("commission_rate")).isEqualByComparingTo(new BigDecimal("7.00"));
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
}
