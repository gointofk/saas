package com.dailyactivity.identity.api;

import com.dailyactivity.auth.api.AuthFilter;
import com.dailyactivity.auth.domain.Principal;
import com.dailyactivity.identity.application.CustomerAccessCounter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerRequestCountFilterTest {
    private final RecordingCounter counter = new RecordingCounter();
    private final CustomerRequestCountFilter filter = new CustomerRequestCountFilter(counter);

    @Test
    void countsAuthenticatedCustomerRequests() throws Exception {
        MockHttpServletRequest request = request(new Principal(42, "customer", 0, 7));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(counter.customerIds).containsExactly(42L);
    }

    @Test
    void ignoresSellerAndUnauthenticatedRequests() throws Exception {
        filter.doFilter(request(new Principal(42, "seller", 0, 7)), new MockHttpServletResponse(), new MockFilterChain());
        filter.doFilter(request(null), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(counter.customerIds).isEmpty();
    }

    private MockHttpServletRequest request(Principal principal) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customer/orders");
        if (principal != null) request.setAttribute(AuthFilter.PRINCIPAL_ATTRIBUTE, principal);
        return request;
    }

    private static final class RecordingCounter extends CustomerAccessCounter {
        private final List<Long> customerIds = new ArrayList<>();

        private RecordingCounter() {
            super(null);
        }

        @Override
        public void record(long customerId) {
            customerIds.add(customerId);
        }
    }
}
