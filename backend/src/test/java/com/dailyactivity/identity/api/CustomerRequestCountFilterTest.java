package com.dailyactivity.identity.api;

import com.dailyactivity.auth.api.AuthFilter;
import com.dailyactivity.auth.api.TrustedClientIpResolver;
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
    private final CustomerRequestCountFilter filter = new CustomerRequestCountFilter(counter, new TrustedClientIpResolver());

    @Test
    void countsAuthenticatedCustomerRequests() throws Exception {
        MockHttpServletRequest request = request(new Principal(42, "customer", 0, 7));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(counter.customerIds).containsExactly(42L);
        assertThat(counter.clientIps).containsExactly("127.0.0.1");
    }

    @Test
    void recordsTheForwardedClientAddressFromTheTrustedProxy() throws Exception {
        MockHttpServletRequest request = request(new Principal(42, "customer", 0, 7));
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "203.0.113.9, 10.0.0.1");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(counter.clientIps).containsExactly("203.0.113.9");
    }

    @Test
    void ignoresSellerAndUnauthenticatedRequests() throws Exception {
        filter.doFilter(request(new Principal(42, "seller", 0, 7)), new MockHttpServletResponse(), new MockFilterChain());
        filter.doFilter(request(null), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(counter.customerIds).isEmpty();
        assertThat(counter.clientIps).isEmpty();
    }

    private MockHttpServletRequest request(Principal principal) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customer/orders");
        if (principal != null) request.setAttribute(AuthFilter.PRINCIPAL_ATTRIBUTE, principal);
        return request;
    }

    private static final class RecordingCounter extends CustomerAccessCounter {
        private final List<Long> customerIds = new ArrayList<>();
        private final List<String> clientIps = new ArrayList<>();

        private RecordingCounter() {
            super(null);
        }

        @Override
        public void record(long customerId, String clientIp) {
            customerIds.add(customerId);
            clientIps.add(clientIp);
        }
    }
}
