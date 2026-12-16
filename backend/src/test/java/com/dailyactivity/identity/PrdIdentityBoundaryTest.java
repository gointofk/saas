package com.dailyactivity.identity;

import com.dailyactivity.auth.application.AccountService;
import com.dailyactivity.auth.domain.Principal;
import com.dailyactivity.common.ApiException;
import com.dailyactivity.identity.application.AddressService;
import com.dailyactivity.identity.application.CustomerAccessSyncService;
import com.dailyactivity.identity.application.CustomerService;
import com.dailyactivity.identity.application.MemberService;
import com.dailyactivity.identity.domain.port.CustomerRepository;
import com.dailyactivity.support.PrdDatabaseTest;
import com.dailyactivity.support.PrdTestFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("PRD C-01/C-09/C-10 身份、地址与成员边界")
class PrdIdentityBoundaryTest extends PrdDatabaseTest {
    @Autowired
    private AccountService accounts;

    @Autowired
    private AddressService addresses;

    @Autowired
    private CustomerService customers;

    @Autowired
    private CustomerAccessSyncService accessSync;

    @Autowired
    private MemberService members;

    @Test
    @DisplayName("不存在的客户邮箱不能登录")
    void customerLoginRejectsUnknownEmail() {
        assertThatThrownBy(() -> accounts.customerLogin(data.customer().merchantId(), "missing-" + data.customerEmail(), PrdTestFixture.CUSTOMER_PASSWORD))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("UNAUTHORIZED");
    }

    @Test
    @DisplayName("客户密码错误不能登录")
    void customerLoginRejectsWrongPassword() {
        assertThatThrownBy(() -> accounts.customerLogin(data.customer().merchantId(), data.customerEmail(), "WrongPassword123!"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("UNAUTHORIZED");
    }

    @Test
    @DisplayName("客户登录响应不公开其他等级的运费配置")
    void customerLoginDoesNotExposeMerchantShippingFees() {
        Map<String, Object> response = accounts.customerLogin(
                data.customer().merchantId(), data.customerEmail(), PrdTestFixture.CUSTOMER_PASSWORD);

        Map<?, ?> merchantIdentity = (Map<?, ?>) response.get("merchant");
        assertThat(merchantIdentity.keySet().stream().map(String::valueOf).toList()).doesNotContain(
                "shippingFee", "shippingFees",
                "shipping_fee_v1", "shipping_fee_v2", "shipping_fee_v3",
                "shipping_fee_v4", "shipping_fee_v5", "shipping_fee_v6");
    }

    @Test
    @DisplayName("买家访问计数按日累加并更新最近访问时间")
    void customerAccessSyncAccumulatesDailyCountAndUpdatesLastLogin() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Instant firstAccess = Instant.now().minusSeconds(60);

        accessSync.sync(today, firstAccess, Map.of(data.customerId(), 2L));
        accessSync.sync(today, firstAccess.plusSeconds(30), Map.of(data.customerId(), 3L));

        Map<String, Object> customer = customers.get(seller(), data.customerId());
        assertThat(customer).containsEntry("requestCount", 5L);
        assertThat((Instant) customer.get("lastLogin"))
                .isAfterOrEqualTo(firstAccess)
                .satisfies(value -> assertThat(value.atZone(ZoneOffset.UTC).toLocalDate()).isEqualTo(today));
    }

    @Test
    @DisplayName("客户登录记录最近使用的 IP，后续登录覆盖旧值")
    void customerLoginRecordsLatestClientIp() {
        accounts.customerLogin(data.customer().merchantId(), data.customerEmail(),
                PrdTestFixture.CUSTOMER_PASSWORD, "203.0.113.25");
        assertThat(customers.get(seller(), data.customerId()))
                .containsEntry("lastVisitIp", "203.0.113.25");

        accounts.customerLogin(data.customer().merchantId(), data.customerEmail(),
                PrdTestFixture.CUSTOMER_PASSWORD, "2001:db8::25");
        assertThat(customers.get(seller(), data.customerId()))
                .containsEntry("lastVisitIp", "2001:db8::25");
    }

    @Test
    @DisplayName("延迟同步的旧访问 IP 不覆盖更新的登录记录")
    void customerAccessSyncKeepsNewerVisitIp() {
        LocalDate day = LocalDate.of(2026, 12, 10);
        Instant loginAt = Instant.parse("2026-12-10T10:30:00Z");
        jdbc.update("UPDATE `user` SET last_login_at=?,last_visit_ip=? WHERE id=?",
                Timestamp.from(loginAt), "198.51.100.30", data.customerId());

        accessSync.sync(day, loginAt, Map.of(data.customerId(), 1L),
                Map.of(data.customerId(), new CustomerRepository.Visit(
                        "203.0.113.90", loginAt.minusSeconds(120))));
        assertThat(customers.get(seller(), data.customerId()))
                .containsEntry("lastVisitIp", "198.51.100.30");

        accessSync.sync(day, loginAt, Map.of(data.customerId(), 1L),
                Map.of(data.customerId(), new CustomerRepository.Visit(
                        "203.0.113.91", loginAt.plusSeconds(20))));
        assertThat(customers.get(seller(), data.customerId()))
                .containsEntry("lastVisitIp", "203.0.113.91");
    }

    @Test
    @DisplayName("客户列表按注册时间和最近访问排序，未访问客户始终排在最后")
    void customerListSortsByRegistrationAndLastVisit() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        Instant referrerCreated = Instant.parse("2026-01-01T00:00:00Z");
        Instant customerCreated = Instant.parse("2026-02-01T00:00:00Z");
        Instant thirdCreated = Instant.parse("2026-03-01T00:00:00Z");
        Instant referrerVisited = Instant.parse("2026-03-01T12:00:00Z");
        Instant customerVisited = Instant.parse("2026-04-01T12:00:00Z");
        jdbc.update("UPDATE `user` SET name=?,created_at=?,last_login_at=? WHERE id=?",
                "Sort " + token + " Referrer", Timestamp.from(referrerCreated), Timestamp.from(referrerVisited), data.referrerId());
        jdbc.update("UPDATE `user` SET name=?,created_at=?,last_login_at=? WHERE id=?",
                "Sort " + token + " Customer", Timestamp.from(customerCreated), Timestamp.from(customerVisited), data.customerId());
        String thirdEmail = "sort-" + token.toLowerCase(Locale.ROOT) + "@test.local";
        jdbc.update("INSERT INTO `user`(merchant_id,email,name,password_hash,code,customer_type,price_tier,active,auth_version,created_at,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,?,?,?,?,'regular','V1',1,0,?,?,?)",
                data.customer().merchantId(), thirdEmail, "Sort " + token + " Never", "test-hash", token,
                Timestamp.from(thirdCreated), data.sellerId(), data.sellerId());
        long thirdId = jdbc.queryForObject("SELECT id FROM `user` WHERE merchant_id=? AND email=?",
                Long.class, data.customer().merchantId(), thirdEmail);

        assertThat(customers.page(seller(), token, 1, null, false, "createdAt", "asc").items())
                .extracting(item -> ((Number) item.get("id")).longValue())
                .containsExactly(data.referrerId(), data.customerId(), thirdId);
        assertThat(customers.page(seller(), token, 1, null, false, "lastLogin", "asc").items())
                .extracting(item -> ((Number) item.get("id")).longValue())
                .containsExactly(data.referrerId(), data.customerId(), thirdId);
        assertThat(customers.page(seller(), token, 1, null, false, "lastLogin", "desc").items())
                .extracting(item -> ((Number) item.get("id")).longValue())
                .containsExactly(data.customerId(), data.referrerId(), thirdId);
    }

    @Test
    @DisplayName("客户列表返回抵扣金余额和最近访问 IP，并支持按抵扣金余额排序")
    void customerListShowsCreditBalanceAndLastVisitIp() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        jdbc.update("UPDATE `user` SET name=?,last_visit_ip=? WHERE id=?",
                "Credit " + token + " Referrer", "203.0.113.11", data.referrerId());
        jdbc.update("UPDATE `user` SET name=?,last_visit_ip=? WHERE id=?",
                "Credit " + token + " Customer", "2001:db8::12", data.customerId());
        String thirdEmail = "credit-" + token.toLowerCase(Locale.ROOT) + "@test.local";
        jdbc.update("INSERT INTO `user`(merchant_id,email,name,password_hash,code,customer_type,price_tier,active,auth_version,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,?,?,?,?,'regular','V1',1,0,?,?)",
                data.customer().merchantId(), thirdEmail, "Credit " + token + " Third",
                "test-hash", "B" + token.substring(0, 7), data.sellerId(), data.sellerId());
        long thirdId = jdbc.queryForObject("SELECT id FROM `user` WHERE merchant_id=? AND email=?",
                Long.class, data.customer().merchantId(), thirdEmail);
        String balanceSql = "INSERT INTO customer_credit_account(merchant_id,customer_id,available_balance,"
                + "frozen_balance,blocked_from_rewards) VALUES(?,?,?,0,0) "
                + "ON DUPLICATE KEY UPDATE available_balance=VALUES(available_balance),"
                + "frozen_balance=0,blocked_from_rewards=0";
        jdbc.update(balanceSql, data.customer().merchantId(), data.referrerId(), new BigDecimal("5.00"));
        jdbc.update(balanceSql, data.customer().merchantId(), data.customerId(), new BigDecimal("25.00"));
        jdbc.update(balanceSql, data.customer().merchantId(), thirdId, new BigDecimal("10.00"));

        var descending = customers.page(seller(), token, 1, null, false, "creditBalance", "desc");
        assertThat(descending.items())
                .extracting(item -> ((Number) item.get("id")).longValue())
                .containsExactly(data.customerId(), thirdId, data.referrerId());
        assertThat(descending.items().get(0))
                .containsEntry("creditBalance", new BigDecimal("25.00"))
                .containsEntry("lastVisitIp", "2001:db8::12");

        assertThat(customers.page(seller(), token, 1, null, false, "creditBalance", "asc").items())
                .extracting(item -> ((Number) item.get("id")).longValue())
                .containsExactly(data.referrerId(), thirdId, data.customerId());
    }

    @Test
    @DisplayName("卖家可批量软删除当前商户客户且列表不再显示")
    void sellerCanBatchSoftDeleteCustomers() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        jdbc.update("UPDATE `user` SET name=? WHERE id=?", "Delete " + token + " Customer", data.customerId());
        jdbc.update("UPDATE `user` SET name=? WHERE id=?", "Delete " + token + " Referrer", data.referrerId());

        customers.delete(seller(), List.of(data.customerId(), data.referrerId()));

        assertThat(customers.page(seller(), token, 1, null, false, "createdAt", "desc").items()).isEmpty();
        for (long id : List.of(data.customerId(), data.referrerId())) {
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT deleted,active,auth_version,updated_by_type FROM `user` WHERE id=?", id);
            assertThat(((Number) row.get("deleted")).longValue()).isEqualTo(id);
            assertThat(row).containsEntry("active", false).containsEntry("updated_by_type", "seller");
            assertThat(((Number) row.get("auth_version")).longValue()).isGreaterThan(0);
        }
        assertThatThrownBy(() -> accounts.customerLogin(data.customer().merchantId(), data.customerEmail(),
                PrdTestFixture.CUSTOMER_PASSWORD))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("UNAUTHORIZED");
    }

    @Test
    @DisplayName("批量删除客户拒绝空 ID、跨商户 ID 和缺少客户菜单的成员")
    void customerBatchDeleteEnforcesValidationAndMerchantScope() {
        assertThatThrownBy(() -> customers.delete(seller(), List.of()))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_CUSTOMER_IDS");
        assertThatThrownBy(() -> customers.delete(seller(), List.of(0L)))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_CUSTOMER_IDS");

        Principal restricted = PrdTestFixture.seedRestrictedSeller(jdbc, data.sellerId());
        assertThatThrownBy(() -> customers.delete(restricted, List.of(data.customerId())))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("FORBIDDEN");
        assertThat(jdbc.queryForObject("SELECT deleted FROM `user` WHERE id=?", Long.class, data.customerId()))
                .isZero();

        var other = PrdTestFixture.seed(jdbc, PrdTestFixture.merchant(jdbc,
                "D" + UUID.randomUUID().toString().replace("-", "").substring(0, 20)));
        assertThatThrownBy(() -> customers.delete(seller(), List.of(data.customerId(), other.customerId())))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("NOT_FOUND");
        assertThat(jdbc.queryForObject("SELECT deleted FROM `user` WHERE id=?", Long.class, data.customerId()))
                .isZero();
    }

    @Test
    @DisplayName("客户列表拒绝未支持的排序字段")
    void customerListRejectsUnknownSortField() {
        assertThatThrownBy(() -> customers.page(seller(), null, 1, null, false, "email", "asc"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_CUSTOMER_SORT");
    }

    @Test
    @DisplayName("客户身份响应不公开各等级运费配置")
    void customerMeDoesNotExposeMerchantShippingFees() {
        Map<?, ?> merchantIdentity = (Map<?, ?>) accounts.me(customer()).get("merchant");

        assertThat(merchantIdentity.keySet().stream().map(String::valueOf).toList()).doesNotContain(
                "shippingFee", "shippingFees",
                "shipping_fee_v1", "shipping_fee_v2", "shipping_fee_v3",
                "shipping_fee_v4", "shipping_fee_v5", "shipping_fee_v6");
    }

    @Test
    @DisplayName("已停用客户不能登录，已有身份也立即失效")
    void disabledCustomerCannotLoginOrUseExistingPrincipal() {
        jdbc.update("UPDATE `user` SET active=0,auth_version=auth_version+1 WHERE id=?", data.customerId());

        assertThatThrownBy(() -> accounts.customerLogin(data.customer().merchantId(), data.customerEmail(), PrdTestFixture.CUSTOMER_PASSWORD))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("UNAUTHORIZED");
        assertThatThrownBy(() -> accounts.assertValid(customer()))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("UNAUTHORIZED");
    }

    @Test
    @DisplayName("客户资料修改只更新姓名且不返回客户内部分类")
    void profileUpdateOnlyChangesName() {
        Map<String, Object> updated = accounts.updateCustomerProfile(customer(), "  Renamed Customer  ");

        assertThat(updated)
                .containsEntry("name", "Renamed Customer")
                .containsEntry("email", data.customerEmail())
                .doesNotContainKeys("priceTier", "customerType");
        assertThat(jdbc.queryForObject("SELECT email FROM `user` WHERE id=?", String.class, data.customerId()))
                .isEqualTo(data.customerEmail());
        assertThat(jdbc.queryForObject("SELECT price_tier FROM `user` WHERE id=?", String.class, data.customerId()))
                .isEqualTo("V1");
    }

    @Test
    @DisplayName("客户修改密码后旧密码失效，新密码可以登录")
    void passwordChangeInvalidatesOldPassword() {
        accounts.changeCustomerPassword(customer(), PrdTestFixture.CUSTOMER_PASSWORD, "NewCustomerPass123!", "NewCustomerPass123!");

        assertThatThrownBy(() -> accounts.customerLogin(data.customer().merchantId(), data.customerEmail(), PrdTestFixture.CUSTOMER_PASSWORD))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("UNAUTHORIZED");
        assertThat(accounts.customerLogin(data.customer().merchantId(), data.customerEmail(), "NewCustomerPass123!")).containsKeys("accessToken", "customer");
    }

    @Test
    @DisplayName("地址可以新增、切换默认地址，删除默认地址后自动回退")
    void addressDefaultAndDeleteLifecycle() {
        long secondId = ((Number) addresses.create(customer(), new AddressService.AddressRequest(
                "Second", "2 Test Street", null, "Shanghai", "Shanghai", "200001", "13900000000", false)).get("id")).longValue();

        addresses.makeDefault(customer(), secondId);
        assertThat(addresses.list(customer()))
                .anySatisfy(address -> assertThat(address).containsEntry("id", secondId).containsEntry("isDefault", true));

        addresses.remove(customer(), secondId);
        assertThat(addresses.list(customer()))
                .singleElement()
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("id", data.addressId())
                .containsEntry("isDefault", true);
    }

    @Test
    @DisplayName("客户不能修改其他客户的地址")
    void addressOwnershipIsEnforced() {
        jdbc.update("INSERT INTO customer_address(customer_id,recipient_name,street,city,region,postal_code,phone,is_default,created_by_user_id,updated_by_user_id) "
                        + "VALUES(?,?,?,?,?,?,?,0,?,?)",
                data.referrerId(), "Other", "Other Street", "Shanghai", "Shanghai", "200002", "13700000000", data.referrerId(), data.referrerId());
        long otherAddress = jdbc.queryForObject("SELECT id FROM customer_address WHERE customer_id=? AND street=?", Long.class, data.referrerId(), "Other Street");

        assertThatThrownBy(() -> addresses.update(customer(), otherAddress, new AddressService.AddressRequest(
                "Hijack", "Hijacked", null, "Shanghai", "Shanghai", "200003", "13600000000", false)))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("创建客户生成三位邀请码并保存推荐人与佣金比例快照")
    void customerCreationStoresReferralConfiguration() {
        String email = "created-" + data.customerEmail();
        Map<String, Object> result = customers.create(seller(), new CustomerService.CustomerRequest(
                email, "Created Customer", "CreatedPass123!", "CreatedPass123!", "regular", "V2",
                data.referrerId(), new BigDecimal("0")));
        long id = ((Number) result.get("id")).longValue();

        Map<String, Object> row = customers.get(seller(), id);
        assertThat(row)
                .containsEntry("email", email)
                .containsEntry("referrerId", data.referrerId())
                .containsEntry("priceTier", "V2")
                .containsEntry("commissionRate", new BigDecimal("0.00"));
        assertThat((String) row.get("userCode")).matches("[0-9A-Z]{3}");
    }

    @Test
    @DisplayName("卖家编辑客户时填写的新密码会生效并使旧密码失效")
    void customerEditResetsPassword() {
        String replacement = "SellerResetPass123!";
        customers.update(seller(), data.customerId(), new CustomerService.CustomerRequest(
                data.customerEmail(), "Test Customer", replacement, replacement, "regular", "V1",
                data.referrerId(), new BigDecimal("5.00")));

        assertThatThrownBy(() -> accounts.customerLogin(data.customer().merchantId(), data.customerEmail(), PrdTestFixture.CUSTOMER_PASSWORD))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("UNAUTHORIZED");
        assertThat(accounts.customerLogin(data.customer().merchantId(), data.customerEmail(), replacement))
                .containsKeys("accessToken", "customer")
                .doesNotContainKey("password");
    }

    @Test
    @DisplayName("卖家可以修改客户推荐码并统一保存为大写")
    void sellerCanChangeCustomerCode() {
        customers.update(seller(), data.customerId(), new CustomerService.CustomerRequest(
                data.customerEmail(), "Test Customer", null, null, "regular", "V1",
                data.referrerId(), new BigDecimal("5"), "a1b"));

        assertThat(customers.get(seller(), data.customerId())).containsEntry("userCode", "A1B");
        assertThat(jdbc.queryForObject("SELECT code FROM `user` WHERE id=?", String.class, data.customerId()))
                .isEqualTo("A1B");
    }

    @Test
    @DisplayName("编辑客户未提交推荐码时保持原推荐码")
    void customerEditWithoutUserCodeKeepsExistingCode() {
        String originalCode = jdbc.queryForObject("SELECT code FROM `user` WHERE id=?", String.class, data.customerId());

        customers.update(seller(), data.customerId(), new CustomerService.CustomerRequest(
                data.customerEmail(), "Test Customer", null, null, "regular", "V1",
                data.referrerId(), new BigDecimal("5")));

        assertThat(jdbc.queryForObject("SELECT code FROM `user` WHERE id=?", String.class, data.customerId()))
                .isEqualTo(originalCode);
    }

    @Test
    @DisplayName("客户推荐码少于三位时拒绝修改")
    void customerCodeRequiresAtLeastThreeCharacters() {
        assertThatThrownBy(() -> customers.update(seller(), data.customerId(), new CustomerService.CustomerRequest(
                data.customerEmail(), "Test Customer", null, null, "regular", "V1",
                data.referrerId(), new BigDecimal("5"), "AB")))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_CUSTOMER_CODE");
    }

    @Test
    @DisplayName("客户推荐码重复时拒绝修改并保留原码")
    void customerCodeMustBeGloballyUnique() {
        String referrerCode = jdbc.queryForObject("SELECT code FROM `user` WHERE id=?", String.class, data.referrerId());
        String originalCode = jdbc.queryForObject("SELECT code FROM `user` WHERE id=?", String.class, data.customerId());

        assertThatThrownBy(() -> customers.update(seller(), data.customerId(), new CustomerService.CustomerRequest(
                data.customerEmail(), "Test Customer", null, null, "regular", "V1",
                data.referrerId(), new BigDecimal("5"), referrerCode)))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("CUSTOMER_CODE_EXISTS");
        assertThat(jdbc.queryForObject("SELECT code FROM `user` WHERE id=?", String.class, data.customerId()))
                .isEqualTo(originalCode);
    }

    @Test
    @DisplayName("卖家编辑客户时两次密码不一致会拒绝并保持旧密码")
    void customerEditRejectsMismatchedPasswordConfirmation() {
        assertThatThrownBy(() -> customers.update(seller(), data.customerId(), new CustomerService.CustomerRequest(
                data.customerEmail(), "Test Customer", "SellerResetPass123!", "MismatchPass123!", "regular", "V1",
                data.referrerId(), new BigDecimal("5"))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PASSWORD_CONFIRMATION_MISMATCH");

        assertThat(accounts.customerLogin(data.customer().merchantId(), data.customerEmail(), PrdTestFixture.CUSTOMER_PASSWORD))
                .containsKeys("accessToken", "customer");
    }

    @Test
    @DisplayName("后台客户可以打开其订单和直接推荐客户明细")
    void adminCustomerNestedDetailsRespectCustomerBoundary() {
        long id = orderId(createOrder("customer-nested-detail-1", 1));

        assertThat(orders.adminCustomerOrders(seller(), data.customerId(), null, null, null, null, null, 1).items())
                .anySatisfy(order -> assertThat(order).containsEntry("id", id).containsEntry("orderNo", order.get("orderNo")));
        assertThat(orders.adminCustomerOrderDetail(seller(), data.customerId(), id))
                .containsEntry("id", id)
                .containsKey("items");
        assertThat(customers.adminReferrals(seller(), data.referrerId(), 1).items())
                .anySatisfy(customer -> assertThat(customer).containsEntry("id", data.customerId()).containsEntry("referrerId", data.referrerId()));
    }

    @Test
    @DisplayName("推荐比例超过 100% 被拒绝")
    void customerCreationRejectsInvalidCommissionRate() {
        assertThatThrownBy(() -> customers.create(seller(), new CustomerService.CustomerRequest(
                "bad-rate-" + data.customerEmail(), "Bad Rate", "BadPass123!!", "BadPass123!!", "regular", "V1",
                data.referrerId(), new BigDecimal("100.01"))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_COMMISSION_RATE");
    }

    @Test
    @DisplayName("客户等级 V5 和 V6 可以保存")
    void customerSupportsTierFiveAndSix() {
        for (String tier : List.of("V5", "V6")) {
            String email = tier.toLowerCase() + "-" + data.customerEmail();
            customers.create(seller(), new CustomerService.CustomerRequest(
                    email, "Tier " + tier, "TierCustomer123!", "TierCustomer123!", "regular", tier,
                    data.referrerId(), new BigDecimal("5")));
            assertThat(jdbc.queryForObject("SELECT price_tier FROM `user` WHERE email=?", String.class, email))
                    .isEqualTo(tier);
        }
    }

    @Test
    @DisplayName("最后一个拥有成员管理权限的商家不能被停用")
    void lastMemberManagerCannotBeDisabled() {
        // The shared test database may contain an application administrator.
        // Restrict this transaction to the fixture member so the invariant is
        // tested independently of pre-existing rows.
        jdbc.update("UPDATE seller SET active=0 WHERE 1=1 AND id<>?", data.sellerId());
        // Exercise the last-manager rule independently of the protected platform-created account marker.
        jdbc.update("UPDATE seller SET merchant_admin=0 WHERE id=?", data.sellerId());
        assertThatThrownBy(() -> members.status(seller(), data.sellerId(), false))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("LAST_MEMBER_MANAGER");
    }

    @Test
    @DisplayName("成员权限列表不允许重复")
    void memberPermissionValidationRejectsDuplicates() {
        assertThatThrownBy(() -> members.create(seller(), new MemberService.MemberRequest(
                "duplicate-" + data.sellerAccount(), "Duplicate", "MemberPass123!", "MemberPass123!", List.of("orders", "orders"))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_MEMBER");
    }

    @Test
    @DisplayName("成员不能授予不存在的菜单权限")
    void memberPermissionValidationRejectsUnknownCodes() {
        assertThatThrownBy(() -> members.create(seller(), new MemberService.MemberRequest(
                "unknown-" + data.sellerAccount(), "Unknown", "MemberPass123!", "MemberPass123!", List.of("not-a-menu"))))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("FORBIDDEN");
    }
}
