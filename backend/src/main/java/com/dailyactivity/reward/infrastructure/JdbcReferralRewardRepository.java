package com.dailyactivity.reward.infrastructure;

import com.dailyactivity.auth.domain.Actor;
import com.dailyactivity.common.ApiException;
import com.dailyactivity.reward.domain.port.ReferralRewardRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcReferralRewardRepository implements ReferralRewardRepository {
    private static final String REWARD_SELECT = "SELECT rr.id,rr.referrer_id,ru.name referrer_name,"
            + "ru.code referrer_code,ru.email referrer_email,rr.referred_customer_id,"
            + "cu.name referred_name,cu.code referred_code,cu.email referred_email,"
            + "cu.last_visit_ip referred_last_visit_ip,cu.last_login_at referred_last_visit_at,"
            + "rr.reward_amount,rr.status,rr.issued_at,rr.created_at "
            + "FROM referral_reward rr "
            + "JOIN `user` ru ON ru.id=rr.referrer_id AND ru.merchant_id=rr.merchant_id "
            + "JOIN `user` cu ON cu.id=rr.referred_customer_id AND cu.merchant_id=rr.merchant_id";
    private static final String LEDGER_SELECT = "SELECT l.id,l.customer_id,u.name customer_name,"
            + "u.code customer_code,u.email customer_email,l.order_id,o.order_no,l.entry_type,l.amount,"
            + "l.available_delta,l.frozen_delta,l.available_after,l.frozen_after,l.note,l.created_at "
            + "FROM customer_credit_ledger l "
            + "JOIN `user` u ON u.id=l.customer_id AND u.merchant_id=l.merchant_id "
            + "LEFT JOIN sales_order o ON o.id=l.order_id AND o.merchant_id=l.merchant_id";

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcReferralRewardRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean rewardExists(long merchantId, long referredCustomerId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM referral_reward WHERE merchant_id=:merchantId AND referred_customer_id=:referredCustomerId)",
                new MapSqlParameterSource().addValue("merchantId", merchantId)
                        .addValue("referredCustomerId", referredCustomerId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public void insertReward(long merchantId, long referrerId, long referredCustomerId, BigDecimal rewardAmount,
                             String status, Instant issuedAt) {
        jdbc.update("INSERT INTO referral_reward(merchant_id,referrer_id,referred_customer_id,reward_amount,status,issued_at) "
                        + "VALUES(:merchantId,:referrerId,:referredCustomerId,:rewardAmount,:status,:issuedAt)",
                new MapSqlParameterSource().addValue("merchantId", merchantId)
                        .addValue("referrerId", referrerId)
                        .addValue("referredCustomerId", referredCustomerId)
                        .addValue("rewardAmount", rewardAmount)
                        .addValue("status", status)
                        .addValue("issuedAt", issuedAt == null ? null : Timestamp.from(issuedAt)));
    }

    @Override
    public void ensureAccount(long merchantId, long customerId) {
        try {
            jdbc.update("INSERT INTO customer_credit_account(merchant_id,customer_id) VALUES(:merchantId,:customerId)",
                    new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("customerId", customerId));
        } catch (DuplicateKeyException ignored) {
            // The account already exists; the caller locks and updates it next.
        }
    }

    @Override
    public Optional<CreditAccount> account(long merchantId, long customerId) {
        return one("SELECT merchant_id,customer_id,available_balance,frozen_balance,blocked_from_rewards "
                        + "FROM customer_credit_account WHERE merchant_id=:merchantId AND customer_id=:customerId",
                accountParams(merchantId, customerId));
    }

    @Override
    public Optional<CreditAccount> lockAccount(long merchantId, long customerId) {
        return one("SELECT merchant_id,customer_id,available_balance,frozen_balance,blocked_from_rewards "
                        + "FROM customer_credit_account WHERE merchant_id=:merchantId AND customer_id=:customerId FOR UPDATE",
                accountParams(merchantId, customerId));
    }

    @Override
    public void updateAccount(long merchantId, long customerId, BigDecimal availableBalance,
                              BigDecimal frozenBalance, boolean blockedFromRewards) {
        int changed = jdbc.update("UPDATE customer_credit_account SET available_balance=:available,frozen_balance=:frozen,"
                        + "blocked_from_rewards=:blocked,updated_at=UTC_TIMESTAMP(6) "
                        + "WHERE merchant_id=:merchantId AND customer_id=:customerId",
                accountParams(merchantId, customerId)
                        .addValue("available", availableBalance)
                        .addValue("frozen", frozenBalance)
                        .addValue("blocked", blockedFromRewards));
        if (changed != 1) throw ApiException.conflict("REFERRAL_REWARD_ACCOUNT_CHANGED", "Referral reward account changed. Refresh and try again.");
    }

    @Override
    public void insertLedger(LedgerEntry entry) {
        jdbc.update("INSERT INTO customer_credit_ledger(merchant_id,customer_id,order_id,entry_type,amount,"
                        + "available_delta,frozen_delta,available_after,frozen_after,business_key,note,created_by_user_id,created_by_type) "
                        + "VALUES(:merchantId,:customerId,:orderId,:entryType,:amount,:availableDelta,:frozenDelta,"
                        + ":availableAfter,:frozenAfter,:businessKey,:note,:actorId,:actorType)",
                new MapSqlParameterSource().addValue("merchantId", entry.merchantId())
                        .addValue("customerId", entry.customerId())
                        .addValue("orderId", entry.orderId())
                        .addValue("entryType", entry.entryType())
                        .addValue("amount", entry.amount())
                        .addValue("availableDelta", entry.availableDelta())
                        .addValue("frozenDelta", entry.frozenDelta())
                        .addValue("availableAfter", entry.availableAfter())
                        .addValue("frozenAfter", entry.frozenAfter())
                        .addValue("businessKey", entry.businessKey())
                        .addValue("note", entry.note())
                        .addValue("actorId", entry.actorId())
                        .addValue("actorType", entry.actorType()));
    }

    @Override
    public void insertOrderApplication(long merchantId, long orderId, long customerId, BigDecimal amount, Actor actor) {
        jdbc.update("INSERT INTO order_credit_application(merchant_id,order_id,customer_id,amount,status,attempt_no,"
                        + "updated_by_user_id,updated_by_type) VALUES(:merchantId,:orderId,:customerId,:amount,'frozen',1,"
                        + ":actorId,:actorType)",
                new MapSqlParameterSource().addValue("merchantId", merchantId)
                        .addValue("orderId", orderId)
                        .addValue("customerId", customerId)
                        .addValue("amount", amount)
                        .addValue("actorId", actor.id())
                        .addValue("actorType", actor.type()));
    }

    @Override
    public Optional<OrderCreditApplication> lockOrderApplication(long merchantId, long orderId) {
        return jdbc.query("SELECT id,merchant_id,order_id,customer_id,amount,status,attempt_no "
                        + "FROM order_credit_application WHERE merchant_id=:merchantId AND order_id=:orderId FOR UPDATE",
                new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("orderId", orderId),
                rows -> rows.next() ? Optional.of(new OrderCreditApplication(
                        rows.getLong("id"), rows.getLong("merchant_id"), rows.getLong("order_id"),
                        rows.getLong("customer_id"), rows.getBigDecimal("amount"), rows.getString("status"),
                        rows.getInt("attempt_no"))) : Optional.empty());
    }

    @Override
    public void updateOrderApplication(long merchantId, long orderId, String status, int attemptNo, Actor actor) {
        int changed = jdbc.update("UPDATE order_credit_application SET status=:status,attempt_no=:attemptNo,"
                        + "updated_at=UTC_TIMESTAMP(6),updated_by_user_id=:actorId,updated_by_type=:actorType "
                        + "WHERE merchant_id=:merchantId AND order_id=:orderId",
                new MapSqlParameterSource().addValue("merchantId", merchantId)
                        .addValue("orderId", orderId)
                        .addValue("status", status)
                        .addValue("attemptNo", attemptNo)
                        .addValue("actorId", actor.id())
                        .addValue("actorType", actor.type()));
        if (changed != 1) throw ApiException.conflict("ORDER_CREDIT_CHANGED", "Order reward application changed. Refresh and try again.");
    }

    @Override
    public Optional<LockedReward> lockReward(long merchantId, long rewardId) {
        return jdbc.query("SELECT id,referrer_id,reward_amount,status FROM referral_reward "
                        + "WHERE merchant_id=:merchantId AND id=:id FOR UPDATE",
                new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("id", rewardId),
                rows -> rows.next() ? Optional.of(new LockedReward(rows.getLong("id"), rows.getLong("referrer_id"),
                        rows.getBigDecimal("reward_amount"), rows.getString("status"))) : Optional.empty());
    }

    @Override
    public Optional<RewardRow> reward(long merchantId, long rewardId) {
        return jdbc.query(REWARD_SELECT + " WHERE rr.merchant_id=:merchantId AND rr.id=:id",
                new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("id", rewardId),
                rows -> rows.next() ? Optional.of(rewardRow(rows)) : Optional.empty());
    }

    @Override
    public void updateRewardStatus(long merchantId, long rewardId, String expectedStatus, String nextStatus) {
        int changed = jdbc.update("UPDATE referral_reward SET status=:nextStatus "
                        + "WHERE merchant_id=:merchantId AND id=:id AND status=:expectedStatus",
                new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("id", rewardId)
                        .addValue("expectedStatus", expectedStatus).addValue("nextStatus", nextStatus));
        if (changed != 1) {
            throw ApiException.conflict("REFERRAL_REWARD_CHANGED",
                    "The reward record changed. Refresh and try again.");
        }
    }

    @Override
    public List<RewardRow> rewards(long merchantId, long referrerId, int page) {
        String sql = REWARD_SELECT
                + " WHERE rr.merchant_id=:merchantId AND rr.referrer_id=:referrerId "
                + "ORDER BY rr.created_at DESC,rr.id DESC LIMIT 10 OFFSET :offset";
        return jdbc.query(sql, new MapSqlParameterSource().addValue("merchantId", merchantId)
                        .addValue("referrerId", referrerId).addValue("offset", (page - 1) * 10),
                (rs, row) -> rewardRow(rs));
    }

    @Override
    public long countRewards(long merchantId, long referrerId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM referral_reward "
                        + "WHERE merchant_id=:merchantId AND referrer_id=:referrerId",
                new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("referrerId", referrerId),
                Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<LedgerRow> ledger(long merchantId, long customerId, int page) {
        String sql = LEDGER_SELECT
                + " WHERE l.merchant_id=:merchantId AND l.customer_id=:customerId "
                + "ORDER BY l.created_at DESC,l.id DESC LIMIT 10 OFFSET :offset";
        return jdbc.query(sql, new MapSqlParameterSource().addValue("merchantId", merchantId)
                        .addValue("customerId", customerId).addValue("offset", (page - 1) * 10),
                (rs, row) -> ledgerRow(rs));
    }

    @Override
    public long countLedger(long merchantId, long customerId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM customer_credit_ledger "
                        + "WHERE merchant_id=:merchantId AND customer_id=:customerId",
                new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("customerId", customerId),
                Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<RewardRow> adminRewards(long merchantId, RewardFilter filter, int page) {
        String sql = REWARD_SELECT + " WHERE rr.merchant_id=:merchantId" + rewardFilter(filter)
                + " ORDER BY rr.created_at DESC,rr.id DESC LIMIT 10 OFFSET :offset";
        return jdbc.query(sql, rewardFilterParams(merchantId, filter).addValue("offset", (page - 1) * 10),
                (rs, row) -> rewardRow(rs));
    }

    @Override
    public long countAdminRewards(long merchantId, RewardFilter filter) {
        String sql = "SELECT COUNT(*) FROM referral_reward rr "
                + "JOIN `user` ru ON ru.id=rr.referrer_id AND ru.merchant_id=rr.merchant_id "
                + "JOIN `user` cu ON cu.id=rr.referred_customer_id AND cu.merchant_id=rr.merchant_id "
                + "WHERE rr.merchant_id=:merchantId" + rewardFilter(filter);
        Long count = jdbc.queryForObject(sql, rewardFilterParams(merchantId, filter), Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<LedgerRow> adminLedger(long merchantId, LedgerFilter filter, int page) {
        String sql = LEDGER_SELECT + " WHERE l.merchant_id=:merchantId" + ledgerFilter(filter)
                + " ORDER BY l.created_at DESC,l.id DESC LIMIT 10 OFFSET :offset";
        return jdbc.query(sql, ledgerFilterParams(merchantId, filter).addValue("offset", (page - 1) * 10),
                (rs, row) -> ledgerRow(rs));
    }

    @Override
    public long countAdminLedger(long merchantId, LedgerFilter filter) {
        String sql = "SELECT COUNT(*) FROM customer_credit_ledger l "
                + "JOIN `user` u ON u.id=l.customer_id AND u.merchant_id=l.merchant_id "
                + "LEFT JOIN sales_order o ON o.id=l.order_id AND o.merchant_id=l.merchant_id "
                + "WHERE l.merchant_id=:merchantId" + ledgerFilter(filter);
        Long count = jdbc.queryForObject(sql, ledgerFilterParams(merchantId, filter), Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public Totals totals(long merchantId, long customerId) {
        String sql = "SELECT "
                + "(SELECT COALESCE(SUM(reward_amount),0) FROM referral_reward "
                + " WHERE merchant_id=:merchantId AND referrer_id=:customerId AND status='issued') total_earned,"
                + "(SELECT COALESCE(SUM(a.amount),0) FROM order_credit_application a "
                + " WHERE a.merchant_id=:merchantId AND a.customer_id=:customerId "
                + " AND a.status IN ('used','frozen') "
                + " AND EXISTS (SELECT 1 FROM customer_credit_ledger l "
                + " WHERE l.merchant_id=a.merchant_id AND l.customer_id=a.customer_id "
                + " AND l.order_id=a.order_id AND l.entry_type='use')) total_used,"
                + "(SELECT COUNT(*) FROM referral_reward "
                + " WHERE merchant_id=:merchantId AND referrer_id=:customerId) invitation_count";
        return jdbc.queryForObject(sql, accountParams(merchantId, customerId), (rs, row) ->
                new Totals(rs.getBigDecimal("total_earned"), rs.getBigDecimal("total_used"),
                        rs.getLong("invitation_count")));
    }

    private MapSqlParameterSource accountParams(long merchantId, long customerId) {
        return new MapSqlParameterSource().addValue("merchantId", merchantId).addValue("customerId", customerId);
    }

    private String rewardFilter(RewardFilter filter) {
        if (filter == null) return "";
        StringBuilder sql = new StringBuilder();
        if (filter.status() != null && !filter.status().isBlank()) sql.append(" AND rr.status=:status");
        if (filter.from() != null) sql.append(" AND rr.created_at>=:from");
        if (filter.to() != null) sql.append(" AND rr.created_at<:to");
        if (filter.query() != null && !filter.query().isBlank()) {
            sql.append(" AND (ru.name LIKE :query OR ru.code LIKE :query OR ru.email LIKE :query"
                    + " OR cu.name LIKE :query OR cu.code LIKE :query OR cu.email LIKE :query)");
        }
        return sql.toString();
    }

    private MapSqlParameterSource rewardFilterParams(long merchantId, RewardFilter filter) {
        RewardFilter value = filter == null ? new RewardFilter(null, null, null, null) : filter;
        return new MapSqlParameterSource().addValue("merchantId", merchantId)
                .addValue("status", value.status())
                .addValue("from", value.from() == null ? null : Timestamp.from(value.from()))
                .addValue("to", value.to() == null ? null : Timestamp.from(value.to()))
                .addValue("query", value.query() == null || value.query().isBlank()
                        ? null : "%" + value.query().trim() + "%");
    }

    private String ledgerFilter(LedgerFilter filter) {
        if (filter == null) return "";
        StringBuilder sql = new StringBuilder();
        if (filter.entryType() != null && !filter.entryType().isBlank()) sql.append(" AND l.entry_type=:entryType");
        if (filter.from() != null) sql.append(" AND l.created_at>=:from");
        if (filter.to() != null) sql.append(" AND l.created_at<:to");
        if (filter.query() != null && !filter.query().isBlank()) {
            sql.append(" AND (u.name LIKE :query OR u.code LIKE :query OR u.email LIKE :query"
                    + " OR o.order_no LIKE :query OR l.note LIKE :query)");
        }
        return sql.toString();
    }

    private MapSqlParameterSource ledgerFilterParams(long merchantId, LedgerFilter filter) {
        LedgerFilter value = filter == null ? new LedgerFilter(null, null, null, null) : filter;
        return new MapSqlParameterSource().addValue("merchantId", merchantId)
                .addValue("entryType", value.entryType())
                .addValue("from", value.from() == null ? null : Timestamp.from(value.from()))
                .addValue("to", value.to() == null ? null : Timestamp.from(value.to()))
                .addValue("query", value.query() == null || value.query().isBlank()
                        ? null : "%" + value.query().trim() + "%");
    }

    private RewardRow rewardRow(ResultSet rs) throws SQLException {
        Timestamp issued = rs.getTimestamp("issued_at");
        Timestamp created = rs.getTimestamp("created_at");
        Timestamp lastVisitAt = rs.getTimestamp("referred_last_visit_at");
        return new RewardRow(rs.getLong("id"), rs.getLong("referrer_id"), rs.getString("referrer_name"),
                rs.getString("referrer_code"), rs.getString("referrer_email"),
                rs.getLong("referred_customer_id"), rs.getString("referred_name"),
                rs.getString("referred_code"), rs.getString("referred_email"),
                rs.getString("referred_last_visit_ip"), lastVisitAt == null ? null : lastVisitAt.toInstant(),
                rs.getBigDecimal("reward_amount"), rs.getString("status"),
                issued == null ? null : issued.toInstant(), created == null ? null : created.toInstant());
    }

    private LedgerRow ledgerRow(ResultSet rs) throws SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        return new LedgerRow(rs.getLong("id"), rs.getLong("customer_id"),
                rs.getString("customer_name"), rs.getString("customer_code"), rs.getString("customer_email"),
                (Long) rs.getObject("order_id"), rs.getString("order_no"), rs.getString("entry_type"),
                rs.getBigDecimal("amount"), rs.getBigDecimal("available_delta"), rs.getBigDecimal("frozen_delta"),
                rs.getBigDecimal("available_after"), rs.getBigDecimal("frozen_after"),
                rs.getString("note"), created == null ? null : created.toInstant());
    }

    private Optional<CreditAccount> one(String sql, MapSqlParameterSource params) {
        return jdbc.query(sql, params, rows -> rows.next() ? Optional.of(new CreditAccount(
                rows.getLong("merchant_id"), rows.getLong("customer_id"),
                rows.getBigDecimal("available_balance"), rows.getBigDecimal("frozen_balance"),
                rows.getBoolean("blocked_from_rewards"))) : Optional.empty());
    }
}
