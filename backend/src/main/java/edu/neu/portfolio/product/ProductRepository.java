package edu.neu.portfolio.product;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ProductRepository {
    record ProductRow(String id, String code, String ownerId, String name, String riskLevel,
                      String strategyCode, String featureCode, String status, int version,
                      String importSourceType, String importSourceCode,
                      Instant createdAt, Instant updatedAt) {}

    record StoredConfig(BigDecimal cashWeight, List<StoredFund> funds) {}

    record StoredFund(String code, String name, String category, BigDecimal weight) {}

    private final JdbcTemplate jdbc;

    ProductRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<ProductRow> findOwned(String ownerId) {
        return jdbc.query("""
                SELECT id, code, owner_id, name, risk_level, strategy_code, feature_code, status, version,
                       import_source_type, import_source_code, created_at, updated_at
                  FROM portfolio_product
                 WHERE owner_id = ?
                 ORDER BY updated_at DESC, code ASC
                """, (rs, row) -> map(rs), ownerId);
    }

    Optional<ProductRow> findOwned(String id, String ownerId) {
        return jdbc.query("""
                SELECT id, code, owner_id, name, risk_level, strategy_code, feature_code, status, version,
                       import_source_type, import_source_code, created_at, updated_at
                  FROM portfolio_product
                 WHERE id = ? AND owner_id = ?
                """, (rs, row) -> map(rs), id, ownerId).stream().findFirst();
    }

    void insert(ProductRow row) {
        jdbc.update("""
                INSERT INTO portfolio_product
                    (id, code, owner_id, name, risk_level, strategy_code, feature_code, status, version,
                     import_source_type, import_source_code, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, row.id(), row.code(), row.ownerId(), row.name(), row.riskLevel(),
                row.strategyCode(), row.featureCode(), row.status(), row.version(),
                row.importSourceType(), row.importSourceCode(),
                Timestamp.from(row.createdAt()), Timestamp.from(row.updatedAt()));
    }

    int updateDraft(String id, String ownerId, String name, String riskLevel,
                    String strategyCode, String featureCode, int expectedVersion, Instant now) {
        return jdbc.update("""
                UPDATE portfolio_product
                   SET name = ?, risk_level = ?, strategy_code = ?, feature_code = ?,
                       version = version + 1, updated_at = ?
                 WHERE id = ? AND owner_id = ? AND version = ?
                   AND status IN ('DRAFT', 'REJECTED')
                """, name, riskLevel, strategyCode, featureCode, Timestamp.from(now),
                id, ownerId, expectedVersion);
    }

    List<ProductDtos.FundOption> availableFunds(boolean lock) {
        return jdbc.query("""
                SELECT code, name, category FROM fund_pool
                 WHERE enabled = TRUE AND TRIM(name) <> '' AND TRIM(category) <> ''
                 ORDER BY code
                """ + (lock ? " FOR SHARE" : ""),
                (rs, row) -> new ProductDtos.FundOption(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    void insertConfig(String productId, BigDecimal cashWeight,
                      List<ProductDtos.FundWeight> funds, Instant now) {
        jdbc.update("""
                INSERT INTO portfolio_product_config (product_id, cash_weight, updated_at)
                VALUES (?, ?, ?)
                """, productId, cashWeight, Timestamp.from(now));
        for (var fund : funds) {
            jdbc.update("""
                    INSERT INTO portfolio_product_config_fund
                        (product_id, fund_code, fund_name, category, weight)
                    VALUES (?, ?, ?, ?, ?)
                    """, productId, fund.code(), fund.name(), fund.category(), new BigDecimal(fund.weight()));
        }
    }

    StoredConfig findConfig(String productId) {
        var cash = jdbc.query("SELECT cash_weight FROM portfolio_product_config WHERE product_id = ?",
                        (rs, row) -> rs.getBigDecimal(1), productId)
                .stream().findFirst().orElse(ProductRules.HUNDRED);
        var funds = jdbc.query("""
                SELECT fund_code, fund_name, category, weight
                  FROM portfolio_product_config_fund
                 WHERE product_id = ?
                 ORDER BY fund_code
                """, (rs, row) -> new StoredFund(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getBigDecimal(4)), productId);
        return new StoredConfig(cash, funds);
    }

    private static ProductRow map(ResultSet rs) throws SQLException {
        return new ProductRow(rs.getString("id"), rs.getString("code"), rs.getString("owner_id"),
                rs.getString("name"), rs.getString("risk_level"), rs.getString("strategy_code"),
                rs.getString("feature_code"), rs.getString("status"), rs.getInt("version"),
                rs.getString("import_source_type"), rs.getString("import_source_code"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    }
}
