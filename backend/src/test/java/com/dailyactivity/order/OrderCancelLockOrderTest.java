package com.dailyactivity.order;

import com.dailyactivity.auth.application.AccountService;
import com.dailyactivity.auth.domain.Account;
import com.dailyactivity.auth.domain.Principal;
import com.dailyactivity.inventory.domain.port.InventoryRepository;
import com.dailyactivity.order.application.OrderParcelService;
import com.dailyactivity.order.application.OrderService;
import com.dailyactivity.order.domain.port.OrderRepository;
import com.dailyactivity.reward.application.ReferralRewardService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("取消订单锁顺序")
class OrderCancelLockOrderTest {
    private static final Principal CUSTOMER = new Principal(2, "customer", 0, 1L);
    private static final Instant VERSION = Instant.parse("2026-10-02T00:00:00Z");

    @Test
    @DisplayName("取消订单先释放奖励再回补库存，避免与下单形成锁顺序反转")
    void releasesRewardBeforeRestoringInventory() {
        var accounts = mock(AccountService.class);
        var account = new Account(2L, "customer", "customer@example.test", "customer@example.test", "Test customer",
                "hash", "TST", "regular", "V1", true, null, BigDecimal.ZERO, 0, null, 1L);
        when(accounts.customer(CUSTOMER)).thenReturn(account);
        var orders = mock(OrderRepository.class);
        var inventory = mock(InventoryRepository.class);
        var rewards = mock(ReferralRewardService.class);
        var service = new OrderService(accounts, null, null, null, orders, null, null, inventory,
                null, null, null, new ObjectMapper(), mock(OrderParcelService.class), null, rewards);
        var row = new OrderRepository.OrderRow(1, "TST-20261002-001", 2, "TST", "Test customer", "customer@example.test",
                "pending", "unpaid", "{}", "Recipient", "City", null, null,
                new BigDecimal("90.00"), new BigDecimal("20.00"), BigDecimal.ZERO, new BigDecimal("100.00"),
                null, null, null, VERSION, null, VERSION, null, "pending", null, null, null, null,
                BigDecimal.ZERO, false, new BigDecimal("10.00"));
        when(orders.findForUpdate(1L, 1, 2L)).thenReturn(Optional.of(row));
        when(orders.items(1)).thenReturn(List.of(new OrderRepository.ItemRow(11, 9, "SKU", "Product", "regular",
                2, new BigDecimal("45.00"), new BigDecimal("90.00"))));
        doThrow(new StopAfterRestore()).when(inventory)
                .restore(eq(1L), eq(9L), eq(2), eq("Customer cancelled order"), anyString(), eq(1L), eq(CUSTOMER.actor()));

        assertThatThrownBy(() -> service.cancel(CUSTOMER, 1, "Changed mind", VERSION))
                .isInstanceOf(StopAfterRestore.class);

        var ordered = inOrder(rewards, inventory);
        ordered.verify(rewards).releaseOrder(1L, 1L, CUSTOMER.actor(), "Customer cancelled order");
        ordered.verify(inventory).restore(eq(1L), eq(9L), eq(2), eq("Customer cancelled order"), anyString(), eq(1L), eq(CUSTOMER.actor()));
    }

    private static final class StopAfterRestore extends RuntimeException {
    }
}
