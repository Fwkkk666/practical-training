package edu.neu.portfolio.market;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import static edu.neu.portfolio.market.MarketService.*;

@Component
class MarketCatalog {
    record Published(Product product, Terms terms, Allocation target) {}
    private final NamedParameterJdbcTemplate jdbc;
    private final boolean demo;
    private final ReviewPublications review;
    private final boolean views;

    MarketCatalog(NamedParameterJdbcTemplate jdbc, Environment environment,
                  Optional<ReviewPublications> publications) {
        this.jdbc = jdbc;
        demo = environment.acceptsProfiles(Profiles.of(MarketDemo.PROFILE));
        review = publications.orElse(null);
        views = !demo && review == null;
    }

    String products() {
        return views ? "portfolio_public_product" : "market_product";
    }

    // 只读发布投影。联调时由发布方按批准版本和基金代码关联快照，不从当前权重推导批准权重。
    List<Published> visible(String id, String q, String risk) {
        Map<String, ReviewPublications.Approval> approvals = review == null ? Map.of() : review.current();
        String targets = views ? "portfolio_public_target" : "market_target";
        String snapshot = views ? ", p.approved_fund_count, t.approved_code, t.approved_weight" : "";
        String gate = views ? "AND p.version=p.approved_version AND p.cash=p.approved_cash"
                : demo ? "" : "AND p.source_label<>:source";
        String sql = """
                SELECT p.id,p.code,p.name,p.product_type,p.risk,p.version,p.minimum,p.listed_at,p.source_label,
                       p.strategy,p.feature,p.manager,p.hours,p.fee,p.daily_limit,p.warning,p.benchmark_name,
                       p.effective_at,p.cash,t.code AS fund_code,t.name AS fund_name,t.category,t.weight %s
                FROM %s p JOIN %s t ON t.product_id=p.id AND t.version=p.version
                WHERE p.status='LISTED' AND p.version=p.synced_version AND p.version>0
                  AND p.materials_ready AND p.sale_open AND p.listed_at<=CURRENT_DATE
                  AND p.effective_at<=CURRENT_DATE AND p.cash>=0 AND p.cash<100 %s
                  AND (:id='' OR p.id=:id) AND (:risk='' OR p.risk=:risk)
                  AND (LOCATE(:q,p.name)>0 OR LOCATE(:q,p.code)>0)
                """.formatted(snapshot, products(), targets, gate);
        var candidates = new HashMap<String, Candidate>();
        try {
            jdbc.query(sql, Map.of("id", id, "q", q, "risk", risk, "source", MarketDemo.SOURCE),
                    (RowCallbackHandler) rs -> {
                        String key = rs.getString("id");
                        var approval = approvals.get(key);
                        boolean sample = demo && MarketDemo.SOURCE.equals(rs.getString("source_label"));
                        if (!views && !sample && approval == null) return;
                        var candidate = candidates.get(key);
                        if (candidate == null) {
                            candidate = new Candidate(rs, sample, sample ? null : approval);
                            candidates.put(key, candidate);
                        }
                        candidate.add(rs);
                    });
        } catch (BadSqlGrammarException ex) {
            if (!views) throw ex;
            throw new MissingProjection(ex);
        }
        return candidates.values().stream().filter(Candidate::complete).map(Candidate::publish)
                .sorted(Comparator.comparing(p -> p.product().code())).toList();
    }

    static final class MissingProjection extends RuntimeException {
        MissingProjection(Throwable cause) {
            super("请检查客户发布视图 portfolio_public_product、portfolio_public_target 及快照列", cause);
        }
    }

    private static final class Candidate {
        final Product product;
        final Terms terms;
        final LocalDate effective;
        final BigDecimal cash;
        final Map<String, BigDecimal> sample;
        final ReviewPublications.Approval approval;
        final int count;
        final List<Fund> funds = new ArrayList<>();
        final HashSet<String> codes = new HashSet<>();
        BigDecimal total;
        boolean valid = true;

        Candidate(ResultSet rs, boolean demo, ReviewPublications.Approval approval) throws SQLException {
            this.approval = approval;
            product = new Product(rs.getString("id"), rs.getString("code"), rs.getString("name"),
                    rs.getString("product_type"), rs.getString("risk"), rs.getInt("version"),
                    rs.getBigDecimal("minimum").toPlainString(), rs.getObject("listed_at", LocalDate.class),
                    rs.getString("source_label"));
            terms = new Terms(rs.getString("strategy"), rs.getString("feature"), rs.getString("manager"),
                    rs.getString("hours"), rs.getString("fee"), rs.getBigDecimal("daily_limit").toPlainString(),
                    rs.getString("warning"), rs.getString("benchmark_name"));
            effective = rs.getObject("effective_at", LocalDate.class);
            total = cash = rs.getBigDecimal("cash");
            sample = demo ? MarketDemo.snapshot(product.id(), product.version()) : null;
            count = approval != null ? approval.funds().size()
                    : demo ? sample.size() : rs.getInt("approved_fund_count");
        }

        void add(ResultSet rs) throws SQLException {
            String code = rs.getString("fund_code");
            var weight = rs.getBigDecimal("weight");
            if (code == null || code.isBlank() || !codes.add(code) || product.version() != rs.getInt("version")
                    || weight == null || weight.signum() <= 0) {
                valid = false;
                return;
            }
            if (approval == null) {
                var expected = sample == null ? rs.getBigDecimal("approved_weight") : sample.get(code);
                if (expected == null || weight.compareTo(expected) != 0
                        || (sample == null && !code.equals(rs.getString("approved_code")))) {
                    valid = false;
                    return;
                }
            }
            total = total.add(weight);
            funds.add(new Fund(code, rs.getString("fund_name"), rs.getString("category"), weight.toPlainString()));
        }

        boolean complete() {
            return valid && count > 0 && funds.size() == count && total.compareTo(BigDecimal.valueOf(100)) == 0
                    && (approval == null || approval.matches(product, cash, funds));
        }

        Published publish() {
            funds.sort(Comparator.comparing(Fund::code));
            return new Published(product, terms, new Allocation(effective, cash.toPlainString(), funds));
        }
    }
}
