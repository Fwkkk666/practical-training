package edu.neu.portfolio.market;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

import static edu.neu.portfolio.market.Performance.*;
import static org.junit.jupiter.api.Assertions.*;

class PerformanceTest {
    private Valuation row(String date, String nav) {
        return new Valuation(LocalDate.parse(date), nav == null ? null : new BigDecimal(nav), BigDecimal.ONE);
    }

    private void equal(String expected, String actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(new BigDecimal(actual)));
    }

    @Test
    void fivePercentAndMatchingBaseline() {
        var points = List.of(row("2026-01-02", "1.00"),
                new Valuation(LocalDate.parse("2026-02-02"), new BigDecimal("1.05"), new BigDecimal("1.02")));
        var result = interval(points, "1m");
        equal("0.05", result.gain());
        equal("0", result.points().getFirst().product());
        equal("0", result.points().getFirst().benchmark());
        equal("0.02", result.points().getLast().benchmark());
        equal("0.05", summary(points).daily());
    }

    @Test
    void declineFromPeakAndNegativeTotal() {
        var rows = List.of(row("2026-01-01", "1"), row("2026-01-02", "1.1"), row("2026-01-03", "0.99"));
        equal("0.10", interval(rows, "all").drawdown());
        equal("-0.01", interval(rows, "all").gain());
    }

    @Test
    void calendarMonthUsesLeapDayAndFallsBackOnWeekends() {
        var rows = List.of(row("2023-12-29", "1"), row("2024-02-29", "1.02"),
                row("2024-03-01", "1.04"), row("2024-03-31", "1.08"));
        assertEquals(rows.get(1).date(), interval(rows, "1m").points().getFirst().date());
        assertEquals(rows.getFirst().date(), interval(rows, "3m").points().getFirst().date());
        assertNull(interval(rows, "1y").gain());
    }

    @Test
    void emptyShortOrIncompleteHistoryIsNeverBackfilled() {
        assertNull(summary(List.of()).nav());
        assertNull(summary(List.of(row("2026-01-01", "1"))).daily());
        for (String missing : new String[]{null, "0"}) {
            var rows = List.of(row("2026-01-01", "1"), row("2026-01-02", missing), row("2026-01-03", "1.1"));
            assertNull(interval(rows, "all").gain());
            assertNull(summary(rows).daily());
            assertTrue(interval(rows, "all").points().isEmpty());
        }
    }

    @Test
    void absentBenchmarkDoesNotInterruptProduct() {
        var rows = List.of(row("2025-01-01", "1"),
                new Valuation(LocalDate.parse("2025-01-02"), BigDecimal.ONE, null),
                row("2026-01-01", "1.2"));
        equal("0.2", summary(rows).year());
        assertNull(interval(rows, "1y").points().get(1).benchmark());
        equal("0.2", interval(rows, "1y").gain());
    }
}
