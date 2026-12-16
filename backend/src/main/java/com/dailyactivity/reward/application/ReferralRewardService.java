package com.dailyactivity.reward.application;

import com.dailyactivity.auth.application.AccountService;
import com.dailyactivity.auth.domain.Account;
import com.dailyactivity.auth.domain.Actor;
import com.dailyactivity.auth.domain.Principal;
import com.dailyactivity.common.ApiException;
import com.dailyactivity.common.PageResponse;
import com.dailyactivity.common.RequestValidation;
import com.dailyactivity.identity.domain.port.CustomerRepository;
import com.dailyactivity.merchant.domain.port.MerchantRepository;
import com.dailyactivity.reward.domain.port.ReferralRewardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class ReferralRewardService {
    private static final Set<String> CREDIT_REWARD_STATUSES = Set.of("issued", "blocked", "withdrawn");
    private static final Set<String> CREDIT_LEDGER_ENTRY_TYPES = Set.of(
            "issued", "freeze", "use", "release", "refreeze", "clear", "withdraw");

    private final ReferralRewardRepository rewards;
    private final MerchantRepository merchants;
    private final CustomerRepository customers;
    private final AccountService accounts;

    public ReferralRewardService(ReferralRewardRepository rewards, MerchantRepository merchants,
                                 CustomerRepository customers, AccountService accounts) {
        this.rewards = rewards;
        this.merchants = merchants;
        this.customers = customers;
        this.accounts = accounts;
    }

    @Transactional
    public void issueOnRegistration(long merchantId, Long referrerId, long referredCustomerId,
                                    boolean referralRewardEnabled, BigDecimal rewardAmount, Instant now) {
        if (referrerId == null || !referralRewardEnabled || rewardAmount == null || rewardAmount.signum() <= 0) return;
        if (rewards.rewardExists(merchantId, referredCustomerId)) return;
        rewards.ensureAccount(merchantId, referrerId);
        var account = rewards.lockAccount(merchantId, referrerId)
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED", "Referral reward account changed. Refresh and try again."));
        if (account.blockedFromRewards()) {
            rewards.insertReward(merchantId, referrerId, referredCustomerId, rewardAmount, "blocked", null);
            return;
        }
        BigDecimal amount = rewardAmount.setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal available = account.availableBalance().add(amount);
        rewards.insertReward(merchantId, referrerId, referredCustomerId, amount, "issued", now);
        rewards.updateAccount(merchantId, referrerId, available, account.frozenBalance(), false);
        rewards.insertLedger(new ReferralRewardRepository.LedgerEntry(
                merchantId, referrerId, null, "issued", amount, amount, BigDecimal.ZERO,
                available, account.frozenBalance(),
                "reward:issue:" + merchantId + ":" + referredCustomerId,
                "Referral registration reward", null, "system"));
    }

    @Transactional
    public BigDecimal prepareOrderCredit(long merchantId, long customerId, BigDecimal preCreditTotal,
                                         boolean requested) {
        if (!requested) return BigDecimal.ZERO;
        var account = rewards.lockAccount(merchantId, customerId)
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_UNAVAILABLE",
                        "Referral reward balance is unavailable. Refresh and try again."));
        if (account.availableBalance().signum() <= 0) {
            throw ApiException.conflict("REFERRAL_REWARD_UNAVAILABLE",
                    "Referral reward balance is unavailable. Refresh and try again.");
        }
        BigDecimal maximum = preCreditTotal.max(BigDecimal.ZERO).setScale(2, RoundingMode.UNNECESSARY);
        return account.availableBalance().min(maximum).setScale(2, RoundingMode.UNNECESSARY);
    }

    @Transactional
    public void freezeForOrder(long merchantId, long orderId, long customerId, BigDecimal amount, Actor actor) {
        if (amount == null || amount.signum() <= 0) return;
        var account = rewards.lockAccount(merchantId, customerId)
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_UNAVAILABLE",
                        "Referral reward balance is unavailable. Refresh and try again."));
        if (account.availableBalance().compareTo(amount) < 0) {
            throw ApiException.conflict("REFERRAL_REWARD_UNAVAILABLE",
                    "Referral reward balance changed. Refresh and try again.");
        }
        BigDecimal available = account.availableBalance().subtract(amount);
        BigDecimal frozen = account.frozenBalance().add(amount);
        rewards.updateAccount(merchantId, customerId, available, frozen, account.blockedFromRewards());
        rewards.insertOrderApplication(merchantId, orderId, customerId, amount, actor);
        rewards.insertLedger(new ReferralRewardRepository.LedgerEntry(
                merchantId, customerId, orderId, "freeze", amount, amount.negate(), amount,
                available, frozen, "order:" + orderId + ":freeze:1",
                "Referral reward frozen for order", actor.id(), actor.type()));
    }

    @Transactional
    public void approveOrder(long merchantId, long orderId, Actor actor) {
        var application = rewards.lockOrderApplication(merchantId, orderId).orElse(null);
        if (application == null || "used".equals(application.status())) return;
        if (!"frozen".equals(application.status())) {
            throw ApiException.conflict("ORDER_CREDIT_CHANGED", "Order reward application changed. Refresh and try again.");
        }
        var account = rewards.lockAccount(merchantId, application.customerId())
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED",
                        "Referral reward account changed. Refresh and try again."));
        if (account.frozenBalance().compareTo(application.amount()) < 0) {
            throw ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED",
                    "Referral reward account changed. Refresh and try again.");
        }
        BigDecimal frozen = account.frozenBalance().subtract(application.amount());
        rewards.updateAccount(merchantId, application.customerId(), account.availableBalance(), frozen,
                account.blockedFromRewards());
        rewards.updateOrderApplication(merchantId, orderId, "used", application.attemptNo(), actor);
        rewards.insertLedger(new ReferralRewardRepository.LedgerEntry(
                merchantId, application.customerId(), orderId, "use", application.amount(),
                BigDecimal.ZERO, application.amount().negate(), account.availableBalance(), frozen,
                "order:" + orderId + ":use:" + application.attemptNo(),
                "Referral reward used for approved order", actor.id(), actor.type()));
    }

    @Transactional
    public void refreezeForOrder(long merchantId, long orderId, Actor actor) {
        var application = rewards.lockOrderApplication(merchantId, orderId).orElse(null);
        if (application == null || "frozen".equals(application.status())) return;
        if (!"used".equals(application.status())) {
            throw ApiException.conflict("ORDER_CREDIT_CHANGED", "Order reward application changed. Refresh and try again.");
        }
        int nextAttempt = application.attemptNo() + 1;
        var account = rewards.lockAccount(merchantId, application.customerId())
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED",
                        "Referral reward account changed. Refresh and try again."));
        BigDecimal frozen = account.frozenBalance().add(application.amount());
        rewards.updateAccount(merchantId, application.customerId(), account.availableBalance(), frozen,
                account.blockedFromRewards());
        rewards.updateOrderApplication(merchantId, orderId, "frozen", nextAttempt, actor);
        rewards.insertLedger(new ReferralRewardRepository.LedgerEntry(
                merchantId, application.customerId(), orderId, "refreeze", application.amount(),
                BigDecimal.ZERO, application.amount(), account.availableBalance(), frozen,
                "order:" + orderId + ":refreeze:" + nextAttempt,
                "Referral reward frozen again after return to audit", actor.id(), actor.type()));
    }

    @Transactional
    public void releaseOrder(long merchantId, long orderId, Actor actor, String note) {
        var application = rewards.lockOrderApplication(merchantId, orderId).orElse(null);
        if (application == null || "refunded".equals(application.status())) return;
        boolean frozenApplication = "frozen".equals(application.status());
        if (!frozenApplication && !"used".equals(application.status())) {
            throw ApiException.conflict("ORDER_CREDIT_CHANGED", "Order reward application changed. Refresh and try again.");
        }
        var account = rewards.lockAccount(merchantId, application.customerId())
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED",
                        "Referral reward account changed. Refresh and try again."));
        BigDecimal available = account.availableBalance().add(application.amount());
        BigDecimal frozen = frozenApplication
                ? account.frozenBalance().subtract(application.amount()) : account.frozenBalance();
        if (frozen.signum() < 0) {
            throw ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED",
                    "Referral reward account changed. Refresh and try again.");
        }
        rewards.updateAccount(merchantId, application.customerId(), available, frozen,
                account.blockedFromRewards());
        rewards.updateOrderApplication(merchantId, orderId, "refunded", application.attemptNo(), actor);
        rewards.insertLedger(new ReferralRewardRepository.LedgerEntry(
                merchantId, application.customerId(), orderId, "release", application.amount(),
                application.amount(), frozenApplication ? application.amount().negate() : BigDecimal.ZERO,
                available, frozen, "order:" + orderId + ":release:" + application.attemptNo(),
                note, actor.id(), actor.type()));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> customerSummary(Principal principal) {
        Account account = accounts.customer(principal);
        return summaryView(principal.merchantId(), account.id(), account.name(), account.email(), account.code());
    }

    @Transactional(readOnly = true)
    public PageResponse<Map<String, Object>> customerRecords(Principal principal, Integer page) {
        Account account = accounts.customer(principal);
        return records(principal.merchantId(), account.id(), page, false);
    }

    @Transactional(readOnly = true)
    public PageResponse<Map<String, Object>> customerLedger(Principal principal, Integer page) {
        Account account = accounts.customer(principal);
        return ledger(principal.merchantId(), account.id(), page);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> adminSummary(Principal principal, long customerId) {
        accounts.requireMenu(principal, "customers");
        var customer = findCustomer(principal.merchantId(), customerId);
        return summaryView(principal.merchantId(), customer.id(), customer.name(), customer.email(), customer.code());
    }

    @Transactional(readOnly = true)
    public PageResponse<Map<String, Object>> adminRecords(Principal principal, long customerId, Integer page) {
        accounts.requireMenu(principal, "customers");
        findCustomer(principal.merchantId(), customerId);
        return records(principal.merchantId(), customerId, page, true);
    }

    @Transactional(readOnly = true)
    public PageResponse<Map<String, Object>> adminLedger(Principal principal, long customerId, Integer page) {
        accounts.requireMenu(principal, "customers");
        findCustomer(principal.merchantId(), customerId);
        return ledger(principal.merchantId(), customerId, page);
    }

    @Transactional(readOnly = true)
    public PageResponse<Map<String, Object>> adminCreditRecords(Principal principal, String status, String query,
                                                                Instant from, Instant to, Integer page) {
        accounts.requireMenu(principal, "credits");
        String normalizedStatus = normalizeRewardStatus(status);
        validateDateRange(from, to);
        int current = RequestValidation.page(page);
        var filter = new ReferralRewardRepository.RewardFilter(normalizeQuery(query), normalizedStatus, from, to);
        List<Map<String, Object>> items = rewards.adminRewards(principal.merchantId(), filter, current)
                .stream().map(row -> rewardView(row, true)).toList();
        return PageResponse.of(items, current, rewards.countAdminRewards(principal.merchantId(), filter));
    }

    @Transactional(readOnly = true)
    public PageResponse<Map<String, Object>> adminCreditLedger(Principal principal, String entryType, String query,
                                                               Instant from, Instant to, Integer page) {
        accounts.requireMenu(principal, "credits");
        String normalizedEntryType = normalizeLedgerEntryType(entryType);
        validateDateRange(from, to);
        int current = RequestValidation.page(page);
        var filter = new ReferralRewardRepository.LedgerFilter(normalizeQuery(query), normalizedEntryType, from, to);
        List<Map<String, Object>> items = rewards.adminLedger(principal.merchantId(), filter, current)
                .stream().map(this::ledgerView).toList();
        return PageResponse.of(items, current, rewards.countAdminLedger(principal.merchantId(), filter));
    }

    @Transactional
    public Map<String, Object> withdrawReward(Principal principal, long rewardId) {
        accounts.requireMenu(principal, "credits");
        long merchantId = principal.merchantId();
        var reward = rewards.lockReward(merchantId, rewardId)
                .orElseThrow(() -> ApiException.notFound("Reward record not found."));
        if (!"issued".equals(reward.status())) {
            throw ApiException.conflict("REFERRAL_REWARD_NOT_WITHDRAWABLE",
                    "Only an issued reward can be withdrawn.");
        }
        var account = rewards.lockAccount(merchantId, reward.referrerId())
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_BALANCE_INSUFFICIENT",
                        "The customer's available store credit is insufficient to withdraw this reward."));
        if (account.availableBalance().compareTo(reward.rewardAmount()) < 0) {
            throw ApiException.conflict("REFERRAL_REWARD_BALANCE_INSUFFICIENT",
                    "The customer's available store credit is insufficient to withdraw this reward.");
        }
        BigDecimal available = account.availableBalance().subtract(reward.rewardAmount());
        rewards.updateAccount(merchantId, reward.referrerId(), available,
                account.frozenBalance(), account.blockedFromRewards());
        rewards.updateRewardStatus(merchantId, rewardId, "issued", "withdrawn");
        Actor actor = principal.actor();
        rewards.insertLedger(new ReferralRewardRepository.LedgerEntry(
                merchantId, reward.referrerId(), null, "withdraw", reward.rewardAmount(),
                reward.rewardAmount().negate(), BigDecimal.ZERO, available, account.frozenBalance(),
                "reward:withdraw:" + merchantId + ":" + rewardId,
                "Referral registration reward withdrawn", actor.id(), actor.type()));
        return rewardView(rewards.reward(merchantId, rewardId)
                .orElseThrow(() -> ApiException.notFound("Reward record not found.")), true);
    }

    @Transactional
    public Map<String, Object> clearRewards(Principal principal, long customerId, String reasonInput) {
        accounts.requireMenu(principal, "customers");
        var customer = findCustomer(principal.merchantId(), customerId);
        String reason = reasonInput == null ? "" : reasonInput.trim();
        if (reason.isEmpty() || reason.length() > 500) {
            throw ApiException.badRequest("INVALID_REFERRAL_REWARD_REASON",
                    "A reason of 1 to 500 characters is required.");
        }
        rewards.ensureAccount(principal.merchantId(), customerId);
        var account = rewards.lockAccount(principal.merchantId(), customerId)
                .orElseThrow(() -> ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED",
                        "Referral reward account changed. Refresh and try again."));
        if (account.frozenBalance().signum() > 0) {
            throw ApiException.conflict("REFERRAL_REWARD_BALANCE_FROZEN",
                    "The customer has frozen referral rewards. Process pending audit orders before clearing.");
        }
        BigDecimal cleared = account.availableBalance();
        rewards.updateAccount(principal.merchantId(), customerId, BigDecimal.ZERO, account.frozenBalance(), true);
        Actor actor = principal.actor();
        rewards.insertLedger(new ReferralRewardRepository.LedgerEntry(
                principal.merchantId(), customerId, null, "clear", cleared, cleared.negate(),
                BigDecimal.ZERO, BigDecimal.ZERO, account.frozenBalance(),
                "reward:clear:" + principal.merchantId() + ":" + customerId + ":" + UUID.randomUUID(),
                reason, actor.id(), actor.type()));
        return summaryView(principal.merchantId(), customer.id(), customer.name(), customer.email(), customer.code());
    }

    private CustomerRepository.Customer findCustomer(long merchantId, long customerId) {
        return customers.find(merchantId, customerId)
                .orElseThrow(() -> ApiException.notFound("Customer not found."));
    }

    private Map<String, Object> summaryView(long merchantId, long customerId, String name,
                                            String email, String code) {
        var merchant = merchants.find(merchantId)
                .orElseThrow(() -> ApiException.notFound("Merchant not found."));
        var account = rewards.account(merchantId, customerId).orElse(null);
        var totals = rewards.totals(merchantId, customerId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customerId", customerId);
        result.put("name", name);
        result.put("email", email);
        result.put("userCode", code);
        result.put("inviteCode", code);
        result.put("availableBalance", account == null ? BigDecimal.ZERO : account.availableBalance());
        result.put("frozenBalance", account == null ? BigDecimal.ZERO : account.frozenBalance());
        result.put("blockedFromRewards", account != null && account.blockedFromRewards());
        result.put("totalEarned", totals.totalEarned());
        result.put("totalUsed", totals.totalUsed());
        result.put("invitationCount", totals.invitationCount());
        result.put("referralRewardEnabled", merchant.referralRewardEnabled());
        result.put("referralRewardAmount", merchant.referralRewardAmount());
        return result;
    }

    private PageResponse<Map<String, Object>> records(long merchantId, long referrerId, Integer page,
                                                      boolean includeReferredVisit) {
        int current = RequestValidation.page(page);
        List<Map<String, Object>> items = rewards.rewards(merchantId, referrerId, current).stream()
                .map(row -> rewardView(row, includeReferredVisit)).toList();
        return PageResponse.of(items, current, rewards.countRewards(merchantId, referrerId));
    }

    private PageResponse<Map<String, Object>> ledger(long merchantId, long customerId, Integer page) {
        int current = RequestValidation.page(page);
        List<Map<String, Object>> items = rewards.ledger(merchantId, customerId, current).stream()
                .map(this::ledgerView).toList();
        return PageResponse.of(items, current, rewards.countLedger(merchantId, customerId));
    }

    private Map<String, Object> rewardView(ReferralRewardRepository.RewardRow row, boolean includeReferredVisit) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", row.id());
        value.put("referrerId", row.referrerId());
        value.put("referrerName", row.referrerName());
        value.put("referrerCode", row.referrerCode());
        value.put("referrerEmail", row.referrerEmail());
        value.put("referredCustomerId", row.referredCustomerId());
        value.put("referredName", row.referredName());
        value.put("referredCode", row.referredCode());
        value.put("referredEmail", row.referredEmail());
        if (includeReferredVisit) {
            value.put("referredLastVisitIp", row.referredLastVisitIp());
            value.put("referredLastVisitAt", row.referredLastVisitAt());
        }
        value.put("rewardAmount", row.rewardAmount());
        value.put("status", row.status());
        value.put("issuedAt", row.issuedAt());
        value.put("createdAt", row.createdAt());
        return value;
    }

    private Map<String, Object> ledgerView(ReferralRewardRepository.LedgerRow row) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", row.id());
        value.put("customerId", row.customerId());
        value.put("customerName", row.customerName());
        value.put("customerCode", row.customerCode());
        value.put("customerEmail", row.customerEmail());
        value.put("orderId", row.orderId());
        value.put("orderNo", row.orderNo());
        value.put("entryType", row.entryType());
        value.put("amount", row.amount());
        value.put("availableDelta", row.availableDelta());
        value.put("frozenDelta", row.frozenDelta());
        value.put("availableAfter", row.availableAfter());
        value.put("frozenAfter", row.frozenAfter());
        value.put("note", row.note());
        value.put("createdAt", row.createdAt());
        return value;
    }

    private String normalizeQuery(String query) {
        if (query == null) return null;
        String value = query.trim();
        return value.isEmpty() ? null : value;
    }

    private String normalizeRewardStatus(String status) {
        if (status == null || status.isBlank()) return null;
        String value = status.trim().toLowerCase(Locale.ROOT);
        if (!CREDIT_REWARD_STATUSES.contains(value)) {
            throw ApiException.badRequest("INVALID_CREDIT_STATUS", "Credit status filter is invalid.");
        }
        return value;
    }

    private String normalizeLedgerEntryType(String entryType) {
        if (entryType == null || entryType.isBlank()) return null;
        String value = entryType.trim().toLowerCase(Locale.ROOT);
        if (!CREDIT_LEDGER_ENTRY_TYPES.contains(value)) {
            throw ApiException.badRequest("INVALID_CREDIT_ENTRY_TYPE", "Credit ledger entry type filter is invalid.");
        }
        return value;
    }

    private void validateDateRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "The start date must not be after the end date.");
        }
    }
}
