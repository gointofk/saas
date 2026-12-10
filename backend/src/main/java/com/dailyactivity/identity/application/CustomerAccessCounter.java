package com.dailyactivity.identity.application;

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
    private volatile ConcurrentHashMap<Long, LongAdder> activeCounts = new ConcurrentHashMap<>();

    @Autowired
    public CustomerAccessCounter(CustomerAccessSyncService syncService) {
        this(syncService, Clock.systemUTC());
    }

    CustomerAccessCounter(CustomerAccessSyncService syncService, Clock clock) {
        this.syncService = syncService;
        this.clock = clock;
        this.activeHour = currentHour();
    }

    public void record(long customerId) {
        if (customerId < 1) return;
        long hour = currentHour();
        if (hour != activeHour) rotate(hour);
        activeCounts.computeIfAbsent(customerId, ignored -> new LongAdder()).increment();
    }

    @Scheduled(cron = "0 5 * * * *", zone = "UTC")
    public void flushCompletedWindows() {
        rotate(currentHour());
        Window window;
        while ((window = completedWindows.poll()) != null) {
            pendingWindowCount.decrementAndGet();
            try {
                syncService.sync(window.date(), window.startedAt(), window.snapshot());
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
            ConcurrentHashMap<Long, LongAdder> counts = activeCounts;
            if (!counts.isEmpty()) enqueue(new Window(activeHour, counts));
            activeHour = hour;
            activeCounts = new ConcurrentHashMap<>();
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

    private record Window(long hour, ConcurrentHashMap<Long, LongAdder> counts) {
        Instant startedAt() {
            return Instant.ofEpochMilli(hour * HOUR_MILLIS);
        }

        LocalDate date() {
            return startedAt().atZone(ZoneOffset.UTC).toLocalDate();
        }

        Map<Long, Long> snapshot() {
            Map<Long, Long> result = new LinkedHashMap<>();
            counts.forEach((customerId, count) -> {
                long value = count.sum();
                if (value > 0) result.put(customerId, value);
            });
            return result;
        }
    }
}
