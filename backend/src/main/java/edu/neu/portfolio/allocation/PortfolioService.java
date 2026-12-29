package edu.neu.portfolio.allocation;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static edu.neu.portfolio.allocation.AllocationDtos.*;

@Service
public class PortfolioService {
    private record Product(String id, String ownerId, String strategy, String feature,
                           int risk, String status, int version) {}
    private static final Set<String> EDITABLE = Set.of("DRAFT", "REJECTED");
    private final JdbcTemplate jdbc;

    public PortfolioService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public Configuration get(String productId, String ownerId) {
        return configuration(owned(productId, ownerId));
    }

    @Transactional(readOnly = true)
    public List<Fund> search(String productId, String ownerId, String query) {
        var rules = rules(owned(productId, ownerId));
        String search = AllocationRules.normalizeText(query).toLowerCase(Locale.ROOT);
        return pool().stream().filter(fund -> AllocationRules.eligible(fund, rules))
                .filter(fund -> fund.code().contains(search) || fund.name().toLowerCase(Locale.ROOT).contains(search))
                .toList();
    }

    @Transactional
    public Configuration save(String productId, String ownerId, Request request) {
        var product = owned(productId, ownerId);
        checkVersion(product, request.version());
        if (!EDITABLE.contains(product.status())) throw conflict("当前产品状态不可编辑");
        var rules = rules(product);
        var pool = pool();
        var validation = AllocationRules.validate(request.funds(), request.concentrationNote(), rules, pool, false);
        requireValid(validation);
        var now = Timestamp.from(Instant.now());
        // Claim the product version before replacing any rows. Concurrent #2/#3/#4 edits
        // must use this same version and conditional update, so a stale save never deletes data.
        int changed = jdbc.update("""
                UPDATE portfolio_product SET version = version + 1, updated_at = ?
                 WHERE id = ? AND owner_id = ? AND version = ? AND status IN ('DRAFT', 'REJECTED')
                """, now, product.id(), ownerId, request.version());
        if (changed != 1) throw conflict("产品已变更，请重新加载后再保存");
        replace(product.id(), request.funds(), request.concentrationNote(), validation.cashWeight(), pool, now);
        return configuration(owned(productId, ownerId));
    }

    @Transactional(readOnly = true)
    public Validation validate(String productId, String ownerId, Request request) {
        var product = owned(productId, ownerId);
        checkVersion(product, request.version());
        return AllocationRules.validate(request.funds(), request.concentrationNote(), rules(product), pool(), true);
    }

    /** #2 calls this inside product creation/import's transaction; sample source objects stay untouched. */
    @Transactional
    public void initializeConfiguration(String productId, List<Allocation> funds) {
        var product = find(productId);
        var pool = pool();
        var validation = AllocationRules.validate(funds, "", rules(product), pool, false);
        requireValid(validation);
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO portfolio_product_config (product_id, cash_weight, updated_at, concentration_note)
                VALUES (?, ?, ?, '')
                """, productId, new BigDecimal(validation.cashWeight()), now);
        insertFunds(productId, funds, pool);
    }

    /** Trusted in-process #4/#5 entry point. Callers enforce their own identity/disclosure checks.
     * #4 must call in its submission/final-review transaction before conditional state change.
     * #5 must only expose a published version, and must not expose concentrationNote.
     */
    @Transactional(readOnly = true)
    public Configuration readConfiguration(String productId, int expectedVersion) {
        var product = find(productId);
        checkVersion(product, expectedVersion);
        return configuration(product);
    }

    @Transactional(readOnly = true)
    public Validation validateForSubmission(String productId, int expectedVersion) {
        return configurationForSubmission(productId, expectedVersion).validation();
    }

    /** Return exactly the configuration that passed the submission checks. */
    @Transactional(readOnly = true)
    public Configuration configurationForSubmission(String productId, int expectedVersion) {
        var config = readConfiguration(productId, expectedVersion);
        requireValid(config.validation());
        return config;
    }

    /** Business failures at final review must be recorded, not mark the caller's transaction rollback-only. */
    @Transactional(readOnly = true)
    public Validation recheckForApproval(String productId, int expectedVersion, List<Holding> submittedFunds) {
        try {
            var current = configurationForSubmission(productId, expectedVersion);
            if (!current.funds().equals(submittedFunds)) {
                var change = new Problem("HOLDINGS_CHANGED", "funds", "基金成分、锁定期、开放安排或风险提示已变更，请核对后重提");
                return new Validation(false, null, null, List.of(change), List.of());
            }
            return current.validation();
        } catch (AllocationException error) {
            if (error.validation != null) return error.validation;
            if (!"RULES_UNAVAILABLE".equals(error.code)) throw error;
            return new Validation(false, null, null,
                    List.of(new Problem(error.code, "rules", error.getMessage())), List.of());
        }
    }

    private Configuration configuration(Product product) {
        var rules = rules(product);
        var rows = jdbc.query("""
                SELECT c.fund_code, c.fund_name, c.category, c.weight,
                       COALESCE(f.lock_days, 0), COALESCE(f.opening_arrangement, ''), COALESCE(f.risk_notice, '')
                  FROM portfolio_product_config_fund c LEFT JOIN fund_pool f ON f.code = c.fund_code
                 WHERE c.product_id = ? ORDER BY c.fund_code
                """, (rs, row) -> new Holding(rs.getString(1), rs.getString(2), rs.getString(3),
                        AllocationRules.format(rs.getBigDecimal(4)), rs.getInt(5), rs.getString(6), rs.getString(7)), product.id());
        var note = jdbc.query("SELECT concentration_note FROM portfolio_product_config WHERE product_id = ?",
                (rs, row) -> rs.getString(1), product.id()).stream().findFirst().orElse("");
        var allocations = rows.stream().map(row -> new Allocation(row.code(), row.weight())).toList();
        var validation = AllocationRules.validate(allocations, note, rules, pool(), true);
        return new Configuration(product.id(), product.version(), product.status(), EDITABLE.contains(product.status()),
                rules, validation.cashWeight(), rows, note, validation);
    }

    private Product owned(String id, String ownerId) {
        // Do not disclose another advisor's product, including its status or constraints.
        var rows = jdbc.query("""
                SELECT id, owner_id, strategy_code, feature_code, risk_level, status, version
                  FROM portfolio_product WHERE id = ? AND owner_id = ?
                """, (rs, row) -> new Product(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        Integer.parseInt(rs.getString(5).substring(1)), rs.getString(6), rs.getInt(7)), id, ownerId);
        return rows.stream().findFirst().orElseThrow(PortfolioService::notFound);
    }

    private Product find(String id) {
        return jdbc.query("""
                SELECT id, owner_id, strategy_code, feature_code, risk_level, status, version
                  FROM portfolio_product WHERE id = ?
                """, (rs, row) -> new Product(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        Integer.parseInt(rs.getString(5).substring(1)), rs.getString(6), rs.getInt(7)), id)
                .stream().findFirst().orElseThrow(PortfolioService::notFound);
    }

    private Rules rules(Product product) {
        return AllocationRules.intersect(rule("STRATEGY", product.strategy()), rule("FEATURE", product.feature()), product.risk());
    }

    private Rules rule(String scope, String code) {
        var categories = jdbc.query("SELECT category FROM portfolio_rule_category WHERE scope = ? AND code = ? ORDER BY category",
                (rs, row) -> rs.getString(1), scope, code);
        return jdbc.query("""
                SELECT min_count, max_count, min_weight, max_weight, min_cash, max_cash, max_risk, max_lock_days
                  FROM portfolio_allocation_rule WHERE scope = ? AND code = ?
                """, (rs, row) -> new Rules(rs.getInt(1), rs.getInt(2), AllocationRules.format(rs.getBigDecimal(3)),
                        AllocationRules.format(rs.getBigDecimal(4)), AllocationRules.format(rs.getBigDecimal(5)),
                        AllocationRules.format(rs.getBigDecimal(6)), rs.getInt(7), rs.getInt(8), categories), scope, code)
                .stream().findFirst().orElseThrow(() -> new AllocationException(409, "RULES_UNAVAILABLE", "当前策略或产品模板缺少配置规则"));
    }

    private List<Fund> pool() {
        return jdbc.query("""
                SELECT code, name, category, risk_level, index_fund, enabled, authorized, admission_ready, lock_days,
                       opening_arrangement, risk_notice
                  FROM fund_pool ORDER BY code
                """, (rs, row) -> new Fund(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                        rs.getBoolean(5), rs.getBoolean(6), rs.getBoolean(7), rs.getBoolean(8), rs.getInt(9),
                        rs.getString(10), rs.getString(11)));
    }

    private void replace(String id, List<Allocation> funds, String note, String cash, List<Fund> pool, Timestamp now) {
        jdbc.update("DELETE FROM portfolio_product_config_fund WHERE product_id = ?", id);
        jdbc.update("UPDATE portfolio_product_config SET cash_weight = ?, concentration_note = ?, updated_at = ? WHERE product_id = ?",
                new BigDecimal(cash), AllocationRules.normalizeText(note), now, id);
        insertFunds(id, funds, pool);
    }

    private void insertFunds(String id, List<Allocation> allocations, List<Fund> pool) {
        for (var allocation : allocations) {
            var code = AllocationRules.normalizeText(allocation.code());
            var weight = AllocationRules.normalizeText(allocation.weight());
            if (code.isEmpty() && weight.isEmpty()) continue;
            var fund = pool.stream().filter(item -> item.code().equals(code)).findFirst().orElseThrow();
            jdbc.update("""
                    INSERT INTO portfolio_product_config_fund (product_id, fund_code, fund_name, category, weight)
                    VALUES (?, ?, ?, ?, ?)
                    """, id, fund.code(), fund.name(), fund.category(), new BigDecimal(weight));
        }
    }

    private static void requireValid(Validation validation) {
        if (!validation.valid()) throw new AllocationException(400, "INVALID_ALLOCATION", "基金配置未通过校验", validation);
    }
    private static void checkVersion(Product product, int expected) {
        if (product.version() != expected) throw conflict("产品版本已变更，请重新加载后再操作");
    }
    private static AllocationException notFound() { return new AllocationException(404, "NOT_FOUND", "产品不存在"); }
    private static AllocationException conflict(String message) { return new AllocationException(409, "CONFLICT", message); }
}
