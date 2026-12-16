package com.dailyactivity.identity.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface CustomerRepository {
    List<Customer> page(long merchantId, String query, String customerType, boolean unpaidOnly,
                        String sortBy, String sortDirection, int page);

    long count(long merchantId, String query, String customerType, boolean unpaidOnly);

    Optional<Customer> find(long merchantId, long id);

    long create(long merchantId, CustomerInput input, String code, long actorId);

    long createSelfRegistered(long merchantId, String email, String name, String passwordHash, String code, String priceTier,
                              Long referrerId, BigDecimal commissionRate, Instant verifiedAt);

    java.util.Optional<Long> lockActiveReferrerIdByCode(long merchantId, String code);

    boolean codeExists(String code);

    boolean emailExists(long merchantId, String email);

    void update(long merchantId, long id, CustomerInput input, long actorId);

    void setActive(long merchantId, long id, boolean active, long actorId);

    void setPassword(long merchantId, long id, String passwordHash, long actorId);

    int softDelete(long merchantId, List<Long> ids, long actorId);

    void addDailyRequestCounts(LocalDate requestDate, Instant accessedAt, Map<Long, Long> counts,
                               Map<Long, Visit> latestVisits);

    List<Customer> directReferrals(long merchantId, long referrerId);

    List<Customer> directReferrals(long merchantId, long referrerId, int page);

    List<ReferralCustomer> customerReferrals(long merchantId, long referrerId);

    long directReferralCount(long merchantId, long referrerId);

    ReferralSummary referralSummary(long merchantId, long referrerId);

    record Visit(String clientIp, Instant visitedAt) {
    }

    record Customer(long id, String code, String name, String email, String customerType, String priceTier,
                    boolean active, Long referrerId, BigDecimal commissionRate, long orderCount,
                    long referralCount, BigDecimal totalAmount, long unpaidCount, BigDecimal unpaidAmount,
                    Instant lastLoginAt, Instant createdAt, String referrerName, long dailyRequestCount,
                    LocalDate requestCountDate, BigDecimal creditBalance, String lastVisitIp) {
        public Customer(long id, String code, String name, String email, String customerType, String priceTier,
                        boolean active, Long referrerId, BigDecimal commissionRate, long orderCount,
                        long referralCount, BigDecimal totalAmount, long unpaidCount, BigDecimal unpaidAmount,
                        Instant lastLoginAt, Instant createdAt, String referrerName, long dailyRequestCount,
                        LocalDate requestCountDate) {
            this(id, code, name, email, customerType, priceTier, active, referrerId, commissionRate, orderCount,
                    referralCount, totalAmount, unpaidCount, unpaidAmount, lastLoginAt, createdAt, referrerName,
                    dailyRequestCount, requestCountDate, BigDecimal.ZERO, null);
        }

        public Customer(long id, String code, String name, String email, String customerType, String priceTier,
                        boolean active, Long referrerId, BigDecimal commissionRate, long orderCount,
                        long referralCount, BigDecimal totalAmount, long unpaidCount, BigDecimal unpaidAmount,
                        Instant lastLoginAt, Instant createdAt, String referrerName) {
            this(id, code, name, email, customerType, priceTier, active, referrerId, commissionRate, orderCount,
                    referralCount, totalAmount, unpaidCount, unpaidAmount, lastLoginAt, createdAt, referrerName,
                    0, null, BigDecimal.ZERO, null);
        }

        public Customer(long id, String code, String name, String email, String customerType, String priceTier,
                        boolean active, Long referrerId, BigDecimal commissionRate, long orderCount,
                        long referralCount, BigDecimal totalAmount, long unpaidCount, BigDecimal unpaidAmount,
                        Instant lastLoginAt, Instant createdAt) {
            this(id, code, name, email, customerType, priceTier, active, referrerId, commissionRate, orderCount,
                    referralCount, totalAmount, unpaidCount, unpaidAmount, lastLoginAt, createdAt, null,
                    0, null, BigDecimal.ZERO, null);
        }
    }

    record CustomerInput(String email, String name, String passwordHash, String customerType, String priceTier,
                         Long referrerId, BigDecimal commissionRate, String code) {
        public CustomerInput(String email, String name, String passwordHash, String customerType, String priceTier,
                             Long referrerId, BigDecimal commissionRate) {
            this(email, name, passwordHash, customerType, priceTier, referrerId, commissionRate, null);
        }
    }

    record ReferralCustomer(Customer customer, boolean currentRelation, long historicalRateCount,
                            BigDecimal historicalRate, BigDecimal pendingBase, BigDecimal pendingCommission,
                            BigDecimal settledCommissionAmount) {
    }

    record ReferralSummary(long currentCount, BigDecimal pendingBase, BigDecimal pendingCommission,
                           BigDecimal settledAmount, long orderCount, long pendingVerificationOrderCount,
                           long pendingPaymentOrderCount, long paidOrderCount, BigDecimal commissionAmount,
                           BigDecimal estimatedCommissionAmount, BigDecimal payableCommissionAmount,
                           BigDecimal settledCommissionAmount) {
    }
}
