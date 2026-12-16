package com.dailyactivity.merchant.infrastructure;

import com.dailyactivity.auth.domain.Actor;
import com.dailyactivity.common.ApiException;
import com.dailyactivity.merchant.domain.FreeShippingThresholds;
import com.dailyactivity.merchant.domain.ShippingFees;
import com.dailyactivity.merchant.domain.port.MerchantRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcMerchantRepository implements MerchantRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public JdbcMerchantRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    private Merchant row(java.sql.ResultSet r) throws java.sql.SQLException {
        ShippingFees fees = new ShippingFees(r.getBigDecimal("shipping_fee_v1"), r.getBigDecimal("shipping_fee_v2"),
                r.getBigDecimal("shipping_fee_v3"), r.getBigDecimal("shipping_fee_v4"), r.getBigDecimal("shipping_fee_v5"),
                r.getBigDecimal("shipping_fee_v6"));
        FreeShippingThresholds thresholds = new FreeShippingThresholds(
                r.getBigDecimal("free_shipping_threshold_v1"), r.getBigDecimal("free_shipping_threshold_v2"),
                r.getBigDecimal("free_shipping_threshold_v3"), r.getBigDecimal("free_shipping_threshold_v4"),
                r.getBigDecimal("free_shipping_threshold_v5"), r.getBigDecimal("free_shipping_threshold_v6"));
        return new Merchant(r.getLong("id"), r.getString("code"), r.getString("name"), r.getBoolean("active"), fees, thresholds,
                r.getTimestamp("updated_at").toInstant(), r.getString("domain"), r.getString("logo_url"), r.getString("theme"),
                r.getBoolean("customer_registration_enabled"), r.getString("customer_registration_default_tier"), r.getBoolean("commission_enabled"),
                r.getBoolean("crypto_payment_enabled"), r.getBoolean("online_payment_link_enabled"),
                r.getString("whatsapp_number"), r.getString("telegram_url"),
                r.getBoolean("referral_reward_enabled"), r.getBigDecimal("referral_reward_amount"));
    }
    public Optional<Merchant> find(long id) {
        return jdbc.query("SELECT * FROM merchant WHERE id=:id", new MapSqlParameterSource("id", id), r -> r.next() ? Optional.of(row(r)) : Optional.empty());
    }
    public Optional<Merchant> findByDomain(String domain) {
        return jdbc.query("SELECT * FROM merchant WHERE domain=:domain", new MapSqlParameterSource("domain",domain), r -> r.next() ? Optional.of(row(r)) : Optional.empty());
    }
    public void branding(long id, String domain, String logoUrl, String theme) {
        try {
            jdbc.update("UPDATE merchant SET domain=:domain,logo_url=:logo,theme=:theme WHERE id=:id", new MapSqlParameterSource("id",id).addValue("domain",domain).addValue("logo",logoUrl).addValue("theme",theme));
        } catch (DuplicateKeyException e) { throw ApiException.conflict("MERCHANT_DOMAIN_EXISTS","Domain is already in use."); }
    }
    public void updateWhatsAppNumber(long id, String whatsappNumber, long actor) {
        jdbc.update("UPDATE merchant SET whatsapp_number=:number,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor,updated_by_type='platform' WHERE id=:id",
                new MapSqlParameterSource("id",id).addValue("number",whatsappNumber).addValue("actor",actor));
    }
    public void updateTelegramUrl(long id, String telegramUrl, long actor) {
        jdbc.update("UPDATE merchant SET telegram_url=:url,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor,updated_by_type='platform' WHERE id=:id",
                new MapSqlParameterSource("id",id).addValue("url",telegramUrl).addValue("actor",actor));
    }
    public Merchant lock(long id) {
        return jdbc.query("SELECT * FROM merchant WHERE id=:id FOR UPDATE", new MapSqlParameterSource("id", id), r -> {
            if (!r.next()) throw ApiException.notFound("Merchant not found.");
            return row(r);
        });
    }
    public List<Merchant> page(int page) {
        return jdbc.query("SELECT * FROM merchant ORDER BY id LIMIT 10 OFFSET :offset", new MapSqlParameterSource("offset", (page-1)*10), (r,n) -> row(r));
    }
    public long count() { return jdbc.queryForObject("SELECT COUNT(*) FROM merchant", new MapSqlParameterSource(), Long.class); }
    public long create(String code, String name, ShippingFees fees, FreeShippingThresholds thresholds, String domain,
                       String logoUrl, String theme, long actor, boolean registrationEnabled,
                       String registrationDefaultTier, boolean commissionEnabled, boolean cryptoEnabled,
                       boolean onlinePaymentLinkEnabled, boolean referralRewardEnabled, BigDecimal referralRewardAmount) {
        try {
            var key = new GeneratedKeyHolder();
            jdbc.update("INSERT INTO merchant(code,name,shipping_fee_v1,shipping_fee_v2,shipping_fee_v3,shipping_fee_v4,shipping_fee_v5,shipping_fee_v6,free_shipping_threshold_v1,free_shipping_threshold_v2,free_shipping_threshold_v3,free_shipping_threshold_v4,free_shipping_threshold_v5,free_shipping_threshold_v6,domain,logo_url,theme,customer_registration_enabled,customer_registration_default_tier,commission_enabled,referral_reward_enabled,referral_reward_amount,crypto_payment_enabled,online_payment_link_enabled,created_by_user_id,updated_by_user_id) VALUES(:code,:name,:feeV1,:feeV2,:feeV3,:feeV4,:feeV5,:feeV6,:thresholdV1,:thresholdV2,:thresholdV3,:thresholdV4,:thresholdV5,:thresholdV6,:domain,:logo,:theme,:registrationEnabled,:registrationDefaultTier,:commissionEnabled,:referralRewardEnabled,:referralRewardAmount,:cryptoEnabled,:onlinePaymentLinkEnabled,:actor,:actor)",
                    new MapSqlParameterSource("code",code).addValue("name",name).addValue("feeV1",fees.v1()).addValue("feeV2",fees.v2())
                            .addValue("feeV3",fees.v3()).addValue("feeV4",fees.v4()).addValue("feeV5",fees.v5()).addValue("feeV6",fees.v6())
                            .addValue("thresholdV1",thresholds.v1()).addValue("thresholdV2",thresholds.v2())
                            .addValue("thresholdV3",thresholds.v3()).addValue("thresholdV4",thresholds.v4())
                            .addValue("thresholdV5",thresholds.v5()).addValue("thresholdV6",thresholds.v6())
                            .addValue("domain",domain).addValue("logo",logoUrl).addValue("theme",theme)
                            .addValue("registrationEnabled",registrationEnabled).addValue("registrationDefaultTier",registrationDefaultTier).addValue("commissionEnabled",commissionEnabled)
                            .addValue("referralRewardEnabled",referralRewardEnabled).addValue("referralRewardAmount",referralRewardAmount)
                            .addValue("cryptoEnabled",cryptoEnabled).addValue("onlinePaymentLinkEnabled",onlinePaymentLinkEnabled)
                            .addValue("actor",actor),key,new String[]{"id"});
            return key.getKey().longValue();
        } catch (DuplicateKeyException e) { throw ApiException.conflict("MERCHANT_IDENTIFIER_EXISTS", "Merchant code or domain is already in use."); }
    }
    public void update(long id, String name, ShippingFees fees, FreeShippingThresholds thresholds,
                       boolean active, long actor) {
        if (!active) {
            jdbc.update("UPDATE `user` SET auth_version=auth_version+1 WHERE merchant_id=:id",new MapSqlParameterSource("id",id));
            jdbc.update("UPDATE seller SET auth_version=auth_version+1 WHERE merchant_id=:id",new MapSqlParameterSource("id",id));
        }
        jdbc.update("UPDATE merchant SET name=:name,shipping_fee_v1=:feeV1,shipping_fee_v2=:feeV2,shipping_fee_v3=:feeV3,shipping_fee_v4=:feeV4,shipping_fee_v5=:feeV5,shipping_fee_v6=:feeV6,free_shipping_threshold_v1=:thresholdV1,free_shipping_threshold_v2=:thresholdV2,free_shipping_threshold_v3=:thresholdV3,free_shipping_threshold_v4=:thresholdV4,free_shipping_threshold_v5=:thresholdV5,free_shipping_threshold_v6=:thresholdV6,active=:active,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor WHERE id=:id",
                new MapSqlParameterSource("id",id).addValue("name",name).addValue("feeV1",fees.v1()).addValue("feeV2",fees.v2())
                        .addValue("feeV3",fees.v3()).addValue("feeV4",fees.v4()).addValue("feeV5",fees.v5()).addValue("feeV6",fees.v6())
                        .addValue("thresholdV1",thresholds.v1()).addValue("thresholdV2",thresholds.v2())
                        .addValue("thresholdV3",thresholds.v3()).addValue("thresholdV4",thresholds.v4())
                        .addValue("thresholdV5",thresholds.v5()).addValue("thresholdV6",thresholds.v6())
                        .addValue("active",active).addValue("actor",actor));
    }
    public void updateRegistrationEnabled(long id, boolean enabled, long actor) {
        jdbc.update("UPDATE merchant SET customer_registration_enabled=:enabled,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor WHERE id=:id",new MapSqlParameterSource("id",id).addValue("enabled",enabled).addValue("actor",actor));
    }
    public void updateRegistrationDefaultTier(long id, String tier, long actor) {
        jdbc.update("UPDATE merchant SET customer_registration_default_tier=:tier,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor,updated_by_type='platform' WHERE id=:id",new MapSqlParameterSource("id",id).addValue("tier",tier).addValue("actor",actor));
    }
    public void updateCommissionEnabled(long id, boolean enabled, long actor) {
        jdbc.update("UPDATE merchant SET commission_enabled=:enabled,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor WHERE id=:id",new MapSqlParameterSource("id",id).addValue("enabled",enabled).addValue("actor",actor));
    }
    public void updateReferralRewardConfig(long id, boolean enabled, BigDecimal amount, long actor) {
        jdbc.update("UPDATE merchant SET referral_reward_enabled=:enabled,referral_reward_amount=:amount,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor,updated_by_type='platform' WHERE id=:id",
                new MapSqlParameterSource("id",id).addValue("enabled",enabled).addValue("amount",amount).addValue("actor",actor));
    }
    public void updatePaymentMethods(long id, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled, long actor) {
        jdbc.update("UPDATE merchant SET crypto_payment_enabled=:cryptoEnabled,online_payment_link_enabled=:onlinePaymentLinkEnabled,updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actor,updated_by_type='platform' WHERE id=:id",new MapSqlParameterSource("id",id).addValue("cryptoEnabled",cryptoEnabled).addValue("onlinePaymentLinkEnabled",onlinePaymentLinkEnabled).addValue("actor",actor));
    }
    public void audit(long merchantId,Actor actor,String action,String detail) {
        jdbc.update("INSERT INTO merchant_event(merchant_id,actor_user_id,actor_type,action,detail) VALUES(:merchant,:actor,:actorType,:action,:detail)",new MapSqlParameterSource("merchant",merchantId).addValue("actor",actor.id()).addValue("actorType",actor.type()).addValue("action",action).addValue("detail",detail));
    }
}
