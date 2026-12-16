package com.dailyactivity.identity.application;

import com.dailyactivity.identity.domain.port.CustomerRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerAccessCounterTest {
    @Test
    void flushesCompletedHourWithUtcDateAndAggregatedCounts() {
        RecordingSyncService sync = new RecordingSyncService();
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T10:15:00Z"));
        CustomerAccessCounter counter = new CustomerAccessCounter(sync, clock);

        counter.record(7, "203.0.113.7");
        clock.set(Instant.parse("2026-12-10T10:20:00Z"));
        counter.record(7, "203.0.113.8");
        clock.set(Instant.parse("2026-12-10T10:25:00Z"));
        counter.record(8, "2001:db8::8");
        clock.set(Instant.parse("2026-12-10T11:05:00Z"));
        counter.flushCompletedWindows();

        assertThat(sync.requestDate).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(sync.accessedAt).isEqualTo(Instant.parse("2026-12-10T10:00:00Z"));
        assertThat(sync.counts).containsExactlyInAnyOrderEntriesOf(Map.of(7L, 2L, 8L, 1L));
        assertThat(sync.latestVisits).containsExactlyInAnyOrderEntriesOf(Map.of(
                7L, new CustomerRepository.Visit("203.0.113.8", Instant.parse("2026-12-10T10:20:00Z")),
                8L, new CustomerRepository.Visit("2001:db8::8", Instant.parse("2026-12-10T10:25:00Z"))));
    }

    private static final class RecordingSyncService extends CustomerAccessSyncService {
        private LocalDate requestDate;
        private Instant accessedAt;
        private Map<Long, Long> counts;
        private Map<Long, CustomerRepository.Visit> latestVisits;

        private RecordingSyncService() {
            super(null);
        }

        @Override
        public void sync(LocalDate requestDate, Instant accessedAt, Map<Long, Long> counts,
                         Map<Long, CustomerRepository.Visit> latestVisits) {
            this.requestDate = requestDate;
            this.accessedAt = accessedAt;
            this.counts = counts;
            this.latestVisits = latestVisits;
        }
    }

    private static final class MutableClock extends Clock {
        private volatile Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void set(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
