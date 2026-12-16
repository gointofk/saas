package com.dailyactivity.identity.application;

import com.dailyactivity.identity.domain.port.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

@Service
public class CustomerAccessSyncService {
    private final CustomerRepository customers;

    public CustomerAccessSyncService(CustomerRepository customers) {
        this.customers = customers;
    }

    @Transactional
    public void sync(LocalDate requestDate, Instant accessedAt, Map<Long, Long> counts) {
        sync(requestDate, accessedAt, counts, Map.of());
    }

    @Transactional
    public void sync(LocalDate requestDate, Instant accessedAt, Map<Long, Long> counts,
                     Map<Long, CustomerRepository.Visit> latestVisits) {
        if (requestDate == null || accessedAt == null || counts == null || counts.isEmpty()) return;
        customers.addDailyRequestCounts(requestDate, accessedAt, counts, latestVisits);
    }
}
