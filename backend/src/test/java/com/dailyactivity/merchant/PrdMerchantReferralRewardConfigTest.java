package com.dailyactivity.merchant;

import com.dailyactivity.common.ApiException;
import com.dailyactivity.merchant.application.MerchantService;
import com.dailyactivity.merchant.domain.port.MerchantRepository;
import com.dailyactivity.support.PrdDatabaseTest;
import com.dailyactivity.support.PrdTestFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("平台商户邀请注册奖励配置")
class PrdMerchantReferralRewardConfigTest extends PrdDatabaseTest {
    @Autowired
    private MerchantService merchants;

    @Autowired
    private MerchantRepository repository;

    @Test
    @DisplayName("平台可开启并保存邀请奖励金额，且写入商户审计")
    void updatePersistsReferralRewardConfiguration() {
        var platform = PrdTestFixture.platform(jdbc);
        var existing = repository.find(data.seller().merchantId()).orElseThrow();

        var updated = merchants.update(platform, existing.id(), update(existing, true, new BigDecimal("12.50")));

        assertThat(updated.referralRewardEnabled()).isTrue();
        assertThat(updated.referralRewardAmount()).isEqualByComparingTo("12.50");
        var stored = repository.find(existing.id()).orElseThrow();
        assertThat(stored.referralRewardEnabled()).isTrue();
        assertThat(stored.referralRewardAmount()).isEqualByComparingTo("12.50");
        assertThat(jdbc.queryForObject(
                "SELECT detail FROM merchant_event WHERE merchant_id=? AND action='merchant_updated' ORDER BY id DESC LIMIT 1",
                String.class, existing.id()))
                .contains("referralRewardEnabled=true")
                .contains("referralRewardAmount=12.50");
    }

    @Test
    @DisplayName("邀请奖励金额必须为非负且最多两位小数，开启时必须大于零")
    void rejectsInvalidReferralRewardAmounts() {
        var platform = PrdTestFixture.platform(jdbc);
        var existing = repository.find(data.seller().merchantId()).orElseThrow();

        for (var amount : new BigDecimal[]{
                new BigDecimal("0.00"),
                new BigDecimal("-1.00"),
                new BigDecimal("12.345")
        }) {
            assertThatThrownBy(() -> merchants.update(platform, existing.id(), update(existing, true, amount)))
                    .isInstanceOf(ApiException.class)
                    .extracting("code")
                    .isEqualTo("INVALID_REFERRAL_REWARD_AMOUNT");
        }

        var stored = repository.find(existing.id()).orElseThrow();
        assertThat(stored.referralRewardEnabled()).isFalse();
        assertThat(stored.referralRewardAmount()).isEqualByComparingTo("10.00");
    }

    private MerchantService.Update update(MerchantRepository.Merchant merchant, boolean enabled, BigDecimal amount) {
        return new MerchantService.Update(
                merchant.name(),
                merchant.active(),
                merchant.shippingFees(),
                merchant.freeShippingThresholds(),
                merchant.updatedAt(),
                merchant.domain(),
                merchant.logoUrl(),
                merchant.theme(),
                merchant.registrationEnabled(),
                null,
                null,
                null,
                merchant.commissionEnabled(),
                merchant.cryptoEnabled(),
                merchant.onlinePaymentLinkEnabled(),
                merchant.registrationDefaultTier(),
                merchant.whatsappNumber(),
                merchant.telegramUrl(),
                enabled,
                amount);
    }
}
