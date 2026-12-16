package com.dailyactivity.merchant.domain.port;

import com.dailyactivity.auth.domain.Actor;
import com.dailyactivity.merchant.domain.FreeShippingThresholds;
import com.dailyactivity.merchant.domain.ShippingFees;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MerchantRepository {
    Optional<Merchant> find(long id);
    Optional<Merchant> findByDomain(String domain);
    void branding(long id, String domain, String logoUrl, String theme);
    void updateWhatsAppNumber(long id, String whatsappNumber, long actor);
    void updateTelegramUrl(long id, String telegramUrl, long actor);
    Merchant lock(long id);
    List<Merchant> page(int page);
    long count();
    default long create(String code, String name, ShippingFees shippingFees, FreeShippingThresholds freeShippingThresholds,
                        String domain, String logoUrl, String theme, long actor, boolean registrationEnabled,
                        String registrationDefaultTier, boolean commissionEnabled, boolean cryptoEnabled,
                        boolean onlinePaymentLinkEnabled) {
        return create(code, name, shippingFees, freeShippingThresholds, domain, logoUrl, theme, actor,
                registrationEnabled, registrationDefaultTier, commissionEnabled, cryptoEnabled,
                onlinePaymentLinkEnabled, false, new BigDecimal("10.00"));
    }
    long create(String code, String name, ShippingFees shippingFees, FreeShippingThresholds freeShippingThresholds,
                String domain, String logoUrl, String theme, long actor, boolean registrationEnabled,
                String registrationDefaultTier, boolean commissionEnabled, boolean cryptoEnabled,
                boolean onlinePaymentLinkEnabled, boolean referralRewardEnabled, BigDecimal referralRewardAmount);
    default long create(String code, String name, ShippingFees shippingFees, String domain, String logoUrl,
                        String theme, long actor, boolean registrationEnabled, String registrationDefaultTier,
                        boolean commissionEnabled, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled) {
        return create(code, name, shippingFees, FreeShippingThresholds.disabled(), domain, logoUrl, theme, actor,
                registrationEnabled, registrationDefaultTier, commissionEnabled, cryptoEnabled,
                onlinePaymentLinkEnabled);
    }
    default long create(String code, String name, ShippingFees shippingFees, String domain, String logoUrl, String theme, long actor, boolean registrationEnabled, boolean commissionEnabled, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled) {
        return create(code, name, shippingFees, domain, logoUrl, theme, actor, registrationEnabled, "V1", commissionEnabled, cryptoEnabled, onlinePaymentLinkEnabled);
    }
    default long create(String code, String name, ShippingFees shippingFees, String domain, String logoUrl, String theme, long actor, boolean registrationEnabled) {
        return create(code, name, shippingFees, domain, logoUrl, theme, actor, registrationEnabled, "V1", true, true, false);
    }
    default long create(String code, String name, ShippingFees shippingFees, String domain, String logoUrl, String theme, long actor, boolean registrationEnabled, boolean commissionEnabled) {
        return create(code, name, shippingFees, domain, logoUrl, theme, actor, registrationEnabled, "V1", commissionEnabled, true, false);
    }
    default long create(String code, String name, ShippingFees shippingFees, String domain, String logoUrl, String theme, long actor) {
        return create(code, name, shippingFees, domain, logoUrl, theme, actor, false, "V1", true, true, false);
    }
    void update(long id, String name, ShippingFees shippingFees, FreeShippingThresholds freeShippingThresholds,
                boolean active, long actor);
    void updateRegistrationEnabled(long id, boolean enabled, long actor);
    void updateRegistrationDefaultTier(long id, String tier, long actor);
    void updateCommissionEnabled(long id, boolean enabled, long actor);
    void updateReferralRewardConfig(long id, boolean enabled, BigDecimal amount, long actor);
    void updatePaymentMethods(long id, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled, long actor);
    void audit(long merchantId, Actor actor, String action, String detail);
    record Merchant(long id, String code, String name, boolean active, ShippingFees shippingFees,
                    FreeShippingThresholds freeShippingThresholds, Instant updatedAt, String domain,
                    String logoUrl, String theme, boolean registrationEnabled, String registrationDefaultTier,
                    boolean commissionEnabled, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled,
                    String whatsappNumber, String telegramUrl, boolean referralRewardEnabled,
                    BigDecimal referralRewardAmount) {
        public Merchant(long id, String code, String name, boolean active, ShippingFees shippingFees,
                        FreeShippingThresholds freeShippingThresholds, Instant updatedAt, String domain,
                        String logoUrl, String theme, boolean registrationEnabled, String registrationDefaultTier,
                        boolean commissionEnabled, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled,
                        String whatsappNumber, String telegramUrl) {
            this(id, code, name, active, shippingFees, freeShippingThresholds, updatedAt, domain, logoUrl, theme,
                    registrationEnabled, registrationDefaultTier, commissionEnabled, cryptoEnabled,
                    onlinePaymentLinkEnabled, whatsappNumber, telegramUrl, false, new BigDecimal("10.00"));
        }
        public Merchant(long id, String code, String name, boolean active, ShippingFees shippingFees,
                        FreeShippingThresholds freeShippingThresholds, Instant updatedAt, String domain,
                        String logoUrl, String theme, boolean registrationEnabled, String registrationDefaultTier,
                        boolean commissionEnabled, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled) {
            this(id, code, name, active, shippingFees, freeShippingThresholds, updatedAt, domain, logoUrl, theme,
                    registrationEnabled, registrationDefaultTier, commissionEnabled, cryptoEnabled,
                    onlinePaymentLinkEnabled, null, null);
        }
        public Merchant(long id, String code, String name, boolean active, ShippingFees shippingFees,
                        FreeShippingThresholds freeShippingThresholds, Instant updatedAt, String domain,
                        String logoUrl, String theme, boolean registrationEnabled, String registrationDefaultTier,
                        boolean commissionEnabled, boolean cryptoEnabled, boolean onlinePaymentLinkEnabled,
                        String whatsappNumber) {
            this(id, code, name, active, shippingFees, freeShippingThresholds, updatedAt, domain, logoUrl, theme,
                    registrationEnabled, registrationDefaultTier, commissionEnabled, cryptoEnabled,
                    onlinePaymentLinkEnabled, whatsappNumber, null);
        }
        public Merchant(long id, String code, String name, boolean active, ShippingFees fees, Instant time,
                        String domain, String logoUrl, String theme, boolean registrationEnabled,
                        String registrationDefaultTier, boolean commissionEnabled, boolean cryptoEnabled,
                        boolean onlinePaymentLinkEnabled) {
            this(id, code, name, active, fees, FreeShippingThresholds.disabled(), time, domain, logoUrl, theme,
                    registrationEnabled, registrationDefaultTier, commissionEnabled, cryptoEnabled,
                    onlinePaymentLinkEnabled, null, null);
        }
        public Merchant(long id,String code,String name,boolean active,ShippingFees fees,Instant time,String domain,String logoUrl,String theme,boolean registrationEnabled,boolean commissionEnabled,boolean cryptoEnabled,boolean onlinePaymentLinkEnabled) {
            this(id,code,name,active,fees,FreeShippingThresholds.disabled(),time,domain,logoUrl,theme,registrationEnabled,"V1",commissionEnabled,cryptoEnabled,onlinePaymentLinkEnabled,null,null);
        }
        public Merchant(long id,String code,String name,boolean active,ShippingFees fees,Instant time,String domain,String logoUrl,String theme,boolean registrationEnabled,boolean commissionEnabled) {
            this(id,code,name,active,fees,FreeShippingThresholds.disabled(),time,domain,logoUrl,theme,registrationEnabled,"V1",commissionEnabled,true,false,null,null);
        }
        public Merchant(long id,String code,String name,boolean active,ShippingFees fees,Instant time,String domain,String logoUrl,String theme,boolean registrationEnabled) {
            this(id,code,name,active,fees,FreeShippingThresholds.disabled(),time,domain,logoUrl,theme,registrationEnabled,"V1",true,true,false,null,null);
        }
        public Merchant(long id,String code,String name,boolean active,ShippingFees fees,Instant time,String domain,String logoUrl,String theme) {
            this(id,code,name,active,fees,FreeShippingThresholds.disabled(),time,domain,logoUrl,theme,false,"V1",true,true,false,null,null);
        }
        public Merchant(long id,String code,String name,boolean active,ShippingFees fees,Instant time) {
            this(id,code,name,active,fees,FreeShippingThresholds.disabled(),time,null,"/dailyactivity-logo.svg","classic",false,"V1",true,true,false,null,null);
        }
    }
}
