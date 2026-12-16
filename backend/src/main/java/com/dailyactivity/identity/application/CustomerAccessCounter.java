package com.dailyactivity.identity.application;

import com.dailyactivity.identity.domain.port.CustomerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/**
 * Keeps only the current hour's buyer request counts in memory and flushes
 * completed hours after the next hour starts. Memory is therefore bounded by
 * the number of active buyers in one hour, not by total requests or daily users.
 */
@Component
public class CustomerAccessCounter {
    private static final Logger log = LoggerFactory.getLogger(CustomerAccessCounter.class);
    private static final long HOUR_MILLIS = 3_600_000L;
    private static final int MAX_PENDING_WINDOWS = 48;

    private final CustomerAccessSyncService syncService;
    private final Clock clock;
    private final Object rotationLock = new Object();
    private final ConcurrentLinkedQueue<Window> completedWindows = new ConcurrentLinkedQueue<>();
    private final AtomicInteger pendingWindowCount = new AtomicInteger();

    private volatile long activeHour;
    private volatile ConcurrentHashMap<Long, Access> activeAccesses = new ConcurrentHashMap<>();

    @Autowired
    public CustomerAccessCounter(CustomerAccessSyncService syncService) {
        this(syncService, Clock.systemUTC());
    }

    CustomerAccessCounter(CustomerAccessSyncService syncService, Clock clock) {
        this.syncService = syncService;
        this.clock = clock;
        this.activeHour = currentHour();
    }

    public void record(long customerId, String clientIp) {
        if (customerId < 1) return;
        long hour = currentHour();
        if (hour != activeHour) rotate(hour);
        Access access = activeAccesses.computeIfAbsent(customerId, ignored -> new Access());
        access.count.increment();
        if (clientIp != null && !clientIp.isBlank()) access.recordVisit(
                new CustomerRepository.Visit(clientIp.trim(), clock.instant()));
    }

    @Scheduled(cron = "0 5 * * * *", zone = "UTC")
    public void flushCompletedWindows() {
        rotate(currentHour());
        Window window;
        while ((window = completedWindows.poll()) != null) {
            pendingWindowCount.decrementAndGet();
            try {
                syncService.sync(window.date(), window.startedAt(), window.snapshotCounts(), window.snapshotVisits());
            } catch (RuntimeException exception) {
                enqueue(window);
                log.error("Failed to sync buyer access counts for {}", window.startedAt(), exception);
                return;
            }
        }
    }

    private void rotate(long hour) {
        synchronized (rotationLock) {
            if (hour == activeHour) return;
            ConcurrentHashMap<Long, Access> accesses = activeAccesses;
            if (!accesses.isEmpty()) enqueue(new Window(activeHour, accesses));
            activeHour = hour;
            activeAccesses = new ConcurrentHashMap<>();
        }
    }

    private void enqueue(Window window) {
        if (pendingWindowCount.get() >= MAX_PENDING_WINDOWS) {
            log.error("Dropping buyer access window {} because {} windows are already pending", window.startedAt(), MAX_PENDING_WINDOWS);
            return;
        }
        completedWindows.offer(window);
        pendingWindowCount.incrementAndGet();
    }

    private long currentHour() {
        return Math.floorDiv(clock.millis(), HOUR_MILLIS);
    }

    private record Window(long hour, ConcurrentHashMap<Long, Access> accesses) {
        Instant startedAt() {
            return Instant.ofEpochMilli(hour * HOUR_MILLIS);
        }

        LocalDate date() {
            return startedAt().atZone(ZoneOffset.UTC).toLocalDate();
        }

        Map<Long, Long> snapshotCounts() {
            Map<Long, Long> result = new LinkedHashMap<>();
            accesses.forEach((customerId, access) -> {
                long value = access.count.sum();
                if (value > 0) result.put(customerId, value);
            });
            return result;
        }

        Map<Long, CustomerRepository.Visit> snapshotVisits() {
            Map<Long, CustomerRepository.Visit> result = new LinkedHashMap<>();
            accesses.forEach((customerId, access) -> {
                CustomerRepository.Visit visit = access.latestVisit();
                if (access.count.sum() > 0 && visit != null) result.put(customerId, visit);
            });
            return result;
        }
    }

    private static final class Access {
        private final LongAdder count = new LongAdder();
        private CustomerRepository.Visit latestVisit;

        private synchronized void recordVisit(CustomerRepository.Visit visit) {
            if (latestVisit == null || !visit.visitedAt().isBefore(latestVisit.visitedAt())) {
                latestVisit = visit;
            }
        }

        private synchronized CustomerRepository.Visit latestVisit() {
            return latestVisit;
        }
    }
}
