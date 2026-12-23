package edu.neu.portfolio.market;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
class MarketService {
    record Product(String id, String code, String name, String type, String risk, int version,
                   String minimum, LocalDate listedAt, String source) {}
    record Card(Product product, Performance.Summary summary) {}
    record Page(int page, int size, long total, List<Card> items) {}
    record Fund(String code, String name, String category, String weight) {}
    record Allocation(LocalDate date, String cash, List<Fund> funds) {}
    record Terms(String strategy, String feature, String manager, String hours, String fee,
                 String dailyLimit, String warning, String benchmark) {}
    record Detail(Product product, Terms terms, Performance.Summary summary, String period,
                  Performance.Interval performance, Allocation target, Allocation report) {}

    private static final String PUBLISHED = """
            FROM market_product
            WHERE status = 'LISTED' AND version = synced_version AND materials_ready AND sale_open
              AND listed_at <= CURRENT_DATE AND effective_at <= CURRENT_DATE
            """;
    private final NamedParameterJdbcTemplate jdbc;

    MarketService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Product product(ResultSet rs, int index) throws SQLException {
        return new Product(rs.getString("id"), rs.getString("code"), rs.getString("name"),
                rs.getString("product_type"), rs.getString("risk"), rs.getInt("version"),
                rs.getBigDecimal("minimum").toPlainString(), rs.getObject("listed_at", LocalDate.class),
                rs.getString("source_label"));
    }

    Page list(String q, String risk, int page, int size) {
        var filter = PUBLISHED + """
                AND (:risk = '' OR risk = :risk)
                AND (LOCATE(:q, name) > 0 OR LOCATE(:q, code) > 0)
                """;
        var params = Map.of("risk", risk, "q", q, "size", size, "offset", (page - 1) * size);
        long total = jdbc.queryForObject("SELECT COUNT(*) " + filter, params, Long.class);
        var products = jdbc.query("SELECT * " + filter + " ORDER BY code LIMIT :size OFFSET :offset",
                params, MarketService::product);
        if (products.isEmpty()) return new Page(page, size, total, List.of());
        var rows = history(products.stream().map(Product::id).toList());
        var cards = products.stream().map(p ->
                new Card(p, Performance.summary(rows.getOrDefault(p.id(), List.of())))).toList();
        return new Page(page, size, total, cards);
    }

    private Map<String, List<Performance.Valuation>> history(List<String> ids) {
        Map<String, List<Performance.Valuation>> result = new HashMap<>();
        jdbc.query("""
                SELECT v.product_id, v.valued_at, v.nav, v.benchmark
                FROM market_valuation v JOIN market_product p ON p.id = v.product_id
                WHERE v.product_id IN (:ids) AND v.segment = p.current_segment
                  AND v.valued_at BETWEEN p.listed_at AND CURRENT_DATE
                ORDER BY v.product_id, v.valued_at
                """, Map.of("ids", ids), (RowCallbackHandler) rs ->
                result.computeIfAbsent(rs.getString("product_id"), k -> new ArrayList<>()).add(
                        new Performance.Valuation(rs.getObject("valued_at", LocalDate.class),
                                rs.getBigDecimal("nav"), rs.getBigDecimal("benchmark"))));
        return result;
    }

    Detail detail(String id, String period, String customerId) {
        record Published(Product product, Terms terms, LocalDate date, String cash) {}
        var row = jdbc.query("SELECT * " + PUBLISHED + " AND id = :id", Map.of("id", id),
                (rs, i) -> new Published(product(rs, i), new Terms(rs.getString("strategy"),
                        rs.getString("feature"), rs.getString("manager"), rs.getString("hours"),
                        rs.getString("fee"), rs.getBigDecimal("daily_limit").toPlainString(),
                        rs.getString("warning"), rs.getString("benchmark_name")),
                        rs.getObject("effective_at", LocalDate.class), rs.getString("cash")))
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var funds = jdbc.query("""
                SELECT code, name, category, weight FROM market_target
                WHERE product_id = :id AND version = :version ORDER BY code
                """, Map.of("id", id, "version", row.product().version()), MarketService::fund);
        var rows = history(List.of(id)).getOrDefault(id, List.of());
        return new Detail(row.product(), row.terms(), Performance.summary(rows), period,
                Performance.interval(rows, period), new Allocation(row.date(), row.cash(), funds),
                report(id, customerId));
    }

    private static Fund fund(ResultSet rs, int index) throws SQLException {
        return new Fund(rs.getString("code"), rs.getString("name"),
                rs.getString("category"), rs.getString("weight"));
    }

    private Allocation report(String productId, String customerId) {
        record Snapshot(String id, LocalDate date, String cash) {}
        var reports = jdbc.query("""
                SELECT id, valued_at, cash FROM market_report
                WHERE customer_id = :customer AND product_id = :product
                  AND agreement_active AND disclosure_allowed AND valued_at <= CURRENT_DATE
                  AND released_at <= CURRENT_TIMESTAMP
                  AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)
                ORDER BY valued_at DESC LIMIT 1
                """, Map.of("product", productId, "customer", customerId),
                (rs, i) -> new Snapshot(rs.getString("id"), rs.getObject("valued_at", LocalDate.class),
                        rs.getString("cash")));
        if (reports.isEmpty()) return null;
        var report = reports.getFirst();
        var funds = jdbc.query("""
                SELECT code, name, NULL AS category, weight FROM market_position
                WHERE report_id = :id ORDER BY code
                """, Map.of("id", report.id()), MarketService::fund);
        return new Allocation(report.date(), report.cash(), funds);
    }
}
