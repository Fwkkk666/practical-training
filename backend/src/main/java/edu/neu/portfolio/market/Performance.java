package edu.neu.portfolio.market;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class Performance {
    static final Map<String, Integer> MONTHS = Map.of(
            "1m", 1, "3m", 3, "6m", 6, "1y", 12, "3y", 36, "all", 0);

    record Valuation(LocalDate date, BigDecimal nav, BigDecimal benchmark) {}
    record Point(LocalDate date, String product, String benchmark) {}
    record Summary(LocalDate asOf, String nav, String daily, String year) {}
    record Interval(String gain, String drawdown, List<Point> points) {}
    private static final Interval EMPTY = new Interval(null, null, List.of());

    private static boolean valid(BigDecimal value) {
        return value != null && value.signum() > 0;
    }

    private static BigDecimal change(BigDecimal end, BigDecimal start) {
        return end.subtract(start).divide(start, 16, RoundingMode.HALF_UP);
    }

    private static String rate(BigDecimal end, BigDecimal start) {
        return valid(end) && valid(start) ? change(end, start).toPlainString() : null;
    }

    // 输入仅含当前连续估值段，按估值日升序排列。
    private static List<Valuation> window(List<Valuation> rows, int months) {
        if (rows.size() < 2) return List.of();
        int start = 0;
        if (months > 0) {
            LocalDate target = rows.getLast().date().minusMonths(months);
            start = rows.size() - 1;
            while (start >= 0 && rows.get(start).date().isAfter(target)) start--;
            if (start < 0) return List.of();
        }
        var slice = rows.subList(start, rows.size());
        return slice.stream().allMatch(v -> valid(v.nav())) ? slice : List.of();
    }

    static Summary summary(List<Valuation> rows) {
        if (rows.isEmpty()) return new Summary(null, null, null, null);
        var last = rows.getLast();
        var year = window(rows, 12);
        return new Summary(last.date(), valid(last.nav()) ? last.nav().toPlainString() : null,
                rows.size() < 2 ? null : rate(last.nav(), rows.get(rows.size() - 2).nav()),
                year.isEmpty() ? null : rate(last.nav(), year.getFirst().nav()));
    }

    static Interval interval(List<Valuation> rows, String period) {
        var slice = window(rows, MONTHS.get(period));
        if (slice.isEmpty()) return EMPTY;
        var base = slice.getFirst();
        var points = new ArrayList<Point>(slice.size());
        BigDecimal peak = base.nav();
        BigDecimal drawdown = BigDecimal.ZERO;
        for (var row : slice) {
            peak = peak.max(row.nav());
            drawdown = drawdown.max(change(row.nav(), peak).negate());
            points.add(new Point(row.date(), rate(row.nav(), base.nav()), rate(row.benchmark(), base.benchmark())));
        }
        return new Interval(points.getLast().product(), drawdown.toPlainString(), points);
    }
}
