package com.dailyactivity.reward.domain.port;

import com.dailyactivity.auth.domain.Actor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ReferralRewardRepository {
    boolean rewardExists(long merchantId, long referredCustomerId);

    void insertReward(long merchantId, long referrerId, long referredCustomerId, BigDecimal rewardAmount,
                      String status, Instant issuedAt);

    void ensureAccount(long merchantId, long customerId);

    Optional<CreditAccount> account(long merchantId, long customerId);

    Optional<CreditAccount> lockAccount(long merchantId, long customerId);

    void updateAccount(long merchantId, long customerId, BigDecimal availableBalance,
                       BigDecimal frozenBalance, boolean blockedFromRewards);

    void insertLedger(LedgerEntry entry);

    void insertOrderApplication(long merchantId, long orderId, long customerId, BigDecimal amount, Actor actor);

    Optional<OrderCreditApplication> lockOrderApplication(long merchantId, long orderId);

    void updateOrderApplication(long merchantId, long orderId, String status, int attemptNo, Actor actor);

    Optional<LockedReward> lockReward(long merchantId, long rewardId);

    Optional<RewardRow> reward(long merchantId, long rewardId);

    void updateRewardStatus(long merchantId, long rewardId, String expectedStatus, String nextStatus);

    List<RewardRow> rewards(long merchantId, long referrerId, int page);

    long countRewards(long merchantId, long referrerId);

    List<LedgerRow> ledger(long merchantId, long customerId, int page);

    long countLedger(long merchantId, long customerId);

    List<RewardRow> adminRewards(long merchantId, RewardFilter filter, int page);

    long countAdminRewards(long merchantId, RewardFilter filter);

    List<LedgerRow> adminLedger(long merchantId, LedgerFilter filter, int page);

    long countAdminLedger(long merchantId, LedgerFilter filter);

    Totals totals(long merchantId, long customerId);

    record CreditAccount(long merchantId, long customerId, BigDecimal availableBalance,
                         BigDecimal frozenBalance, boolean blockedFromRewards) {
    }

    record OrderCreditApplication(long id, long merchantId, long orderId, long customerId,
                                  BigDecimal amount, String status, int attemptNo) {
    }

    record RewardRow(long id, long referrerId, String referrerName, String referrerCode, String referrerEmail,
                     long referredCustomerId, String referredName, String referredCode, String referredEmail,
                     String referredLastVisitIp, Instant referredLastVisitAt, BigDecimal rewardAmount, String status,
                     Instant issuedAt, Instant createdAt) {
    }

    record LockedReward(long id, long referrerId, BigDecimal rewardAmount, String status) {
    }

    record LedgerRow(long id, long customerId, String customerName, String customerCode, String customerEmail,
                     Long orderId, String orderNo, String entryType,
                     BigDecimal amount, BigDecimal availableDelta, BigDecimal frozenDelta,
                     BigDecimal availableAfter, BigDecimal frozenAfter, String note, Instant createdAt) {
    }

    record LedgerEntry(long merchantId, long customerId, Long orderId, String entryType,
                       BigDecimal amount, BigDecimal availableDelta, BigDecimal frozenDelta,
                       BigDecimal availableAfter, BigDecimal frozenAfter, String businessKey,
                       String note, Long actorId, String actorType) {
    }

    record Totals(BigDecimal totalEarned, BigDecimal totalUsed, long invitationCount) {
    }

    record RewardFilter(String query, String status, Instant from, Instant to) {
    }

    record LedgerFilter(String query, String entryType, Instant from, Instant to) {
    }
}
