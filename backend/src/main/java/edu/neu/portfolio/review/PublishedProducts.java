package edu.neu.portfolio.review;

import edu.neu.portfolio.allocation.AllocationDtos.Holding;
import edu.neu.portfolio.product.ProductCatalog.InvestmentHorizon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static edu.neu.portfolio.review.ReviewDtos.Snapshot;

/** Public fields only. Never return the review snapshot, application notes or reviewer identities. */
@Service
@Transactional(readOnly = true)
public class PublishedProducts {
    public record Terms(String minimum, String dailyLimit, String hours, String fee, String benchmark) {}

    /** Legacy snapshots may lack suitability fields. Null means unknown, never an exemption. */
    public record Product(String productId, String code, String name, String riskLevel, int version,
                          Instant listedAt, String strategyCode, String strategyName, String featureCode,
                          String featureName, InvestmentHorizon investmentHorizon, Boolean dualRecordingRequired,
                          Boolean caRequired, String strategy, String feature, String manager, String warning,
                          Terms terms, List<Holding> funds, String cashWeight) {}

    private static final String VISIBLE = """
            SELECT p.id, l.version, l.listed_at, r.snapshot
              FROM portfolio_product p
              JOIN review_listing l ON l.product_id = p.id AND l.version = p.version
              JOIN review_round r ON r.product_id = p.id AND r.submitted_version = l.submitted_version
             WHERE p.status = 'LISTED' AND r.final_decision = 'APPROVE'
               AND l.synced_version = l.version AND l.published_at IS NOT NULL AND l.stopped_at IS NULL
               AND NOT EXISTS (
                   SELECT 1 FROM portfolio_product_config_fund c LEFT JOIN fund_pool f ON f.code = c.fund_code
                    WHERE c.product_id = p.id AND (f.code IS NULL OR NOT f.enabled OR NOT f.authorized
                        OR NOT f.admission_ready OR f.risk_level NOT BETWEEN 1 AND 5)
               )
            """;
    private final JdbcTemplate jdbc;
    private final ReviewRepository reviews;

    PublishedProducts(JdbcTemplate jdbc, ReviewRepository reviews) {
        this.jdbc = jdbc;
        this.reviews = reviews;
    }

    public List<Product> list() {
        return jdbc.query(VISIBLE + " ORDER BY l.listed_at DESC, p.code", this::map);
    }

    public Product get(String id, Integer version) {
        return jdbc.query(VISIBLE + " AND p.id = ? AND (? IS NULL OR l.version = ?)", this::map, id, version, version)
                .stream().findFirst().orElseThrow(ReviewRepository::notFound);
    }

    /** #6 calls this inside its order transaction so stop/delist cannot race the order write. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Product requireCurrent(String id, int version) {
        return jdbc.query(VISIBLE + " AND p.id = ? AND l.version = ? FOR SHARE", this::map, id, version)
                .stream().findFirst().orElseThrow(ReviewRepository::notFound);
    }

    private Product map(ResultSet rs, int index) throws SQLException {
        return product(rs.getString("id"), rs.getInt("version"), rs.getTimestamp("listed_at").toInstant(),
                reviews.snapshot(rs.getString("snapshot")));
    }

    static Product product(String id, int version, Instant listedAt, Snapshot value) {
        var materials = value.materials();
        return new Product(id, value.code(), value.name(), value.riskLevel(), version, listedAt, value.strategyCode(),
                value.strategyName(), value.featureCode(), value.featureName(), value.investmentHorizon(),
                value.dualRecordingRequired(), value.caRequired(), materials.strategy(), materials.feature(),
                materials.manager(), materials.warning(), value.terms(), value.funds(), value.cashWeight());
    }
}
