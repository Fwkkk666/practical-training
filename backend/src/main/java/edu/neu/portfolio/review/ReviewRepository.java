package edu.neu.portfolio.review;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.neu.portfolio.identity.CurrentUser;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

import static edu.neu.portfolio.identity.Permissions.*;
import static edu.neu.portfolio.review.ReviewDtos.*;

@Repository
class ReviewRepository {
    record Product(String id, String owner, String code, String name, String risk, String strategy,
                   String feature, String status, int version) {}

    record Application(int version, String initialBy, boolean passedInitial, Snapshot snapshot) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    ReviewRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    Product product(String id, boolean lock) {
        return jdbc.query("""
                SELECT id, owner_id, code, name, risk_level, strategy_code, feature_code, status, version
                  FROM portfolio_product WHERE id = ?
                """ + (lock ? " FOR UPDATE" : ""), (rs, i) -> new Product(rs.getString("id"),
                rs.getString("owner_id"), rs.getString("code"), rs.getString("name"), rs.getString("risk_level"),
                rs.getString("strategy_code"), rs.getString("feature_code"), rs.getString("status"), rs.getInt("version")), id)
                .stream().findFirst().orElseThrow(ReviewRepository::notFound);
    }

    Application latest(String id) {
        return jdbc.query("""
                SELECT submitted_version, initial_by, initial_decision, snapshot FROM review_round
                 WHERE product_id = ? ORDER BY submitted_version DESC LIMIT 1
                """, (rs, i) -> new Application(rs.getInt(1), rs.getString(2),
                "APPROVE".equals(rs.getString(3)), snapshot(rs.getString(4))), id)
                .stream().findFirst().orElseThrow(ReviewRepository::notFound);
    }

    void advance(Product current, String next) {
        requireOne(jdbc.update("""
                UPDATE portfolio_product SET status = ?, version = version + 1, updated_at = UTC_TIMESTAMP(6)
                 WHERE id = ? AND owner_id = ? AND status = ? AND version = ?
                """, next, current.id(), current.owner(), current.status(), current.version()));
    }

    void submit(Product product, Snapshot snapshot) {
        try {
            jdbc.update("""
                    INSERT INTO review_round (product_id, submitted_version, snapshot, submitted_by, submitted_at)
                    VALUES (?, ?, ?, ?, UTC_TIMESTAMP(6))
                    """, product.id(), product.version(), json.writeValueAsString(snapshot), product.owner());
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Cannot save review snapshot", error);
        }
    }

    void initial(String id, int submittedVersion, String reviewer, Decision decision, String reason) {
        requireOne(jdbc.update("""
                UPDATE review_round
                   SET initial_by = ?, initial_at = UTC_TIMESTAMP(6), initial_decision = ?, initial_reason = ?
                 WHERE product_id = ? AND submitted_version = ? AND initial_by IS NULL AND submitted_by <> ?
                """, reviewer, decision.name(), reason, id, submittedVersion, reviewer));
    }

    void finish(String id, int submittedVersion, String reviewer, Decision decision, String reason, String risk) {
        requireOne(jdbc.update("""
                UPDATE review_round
                   SET final_by = ?, final_at = UTC_TIMESTAMP(6), final_decision = ?, final_reason = ?, final_risk = ?
                 WHERE product_id = ? AND submitted_version = ? AND initial_decision = 'APPROVE'
                   AND final_by IS NULL AND submitted_by <> ? AND initial_by <> ?
                """, reviewer, decision.name(), reason, risk, id, submittedVersion, reviewer, reviewer));
    }

    List<QueueItem> queue(CurrentUser user) {
        boolean ops = user.hasPermission(REVIEW_INITIAL);
        boolean committee = user.hasPermission(REVIEW_FINAL);
        return jdbc.query("""
                SELECT p.id, p.code, p.status, p.version, r.submitted_version, r.submitted_at,
                       r.snapshot->>'$.name' AS name, r.snapshot->>'$.riskLevel' AS risk, u.display_name,
                       ((? AND p.status = 'PENDING_INITIAL')
                         OR (? AND p.status = 'PENDING_FINAL' AND r.initial_by <> ?)) AS pending
                  FROM portfolio_product p
                  JOIN review_round r ON r.product_id = p.id
                  JOIN app_user u ON u.id = r.submitted_by
                 WHERE p.owner_id <> ? AND p.status <> 'DRAFT'
                   AND (? OR (? AND r.initial_decision = 'APPROVE' AND r.initial_by <> ?))
                   AND r.submitted_version = (SELECT MAX(x.submitted_version) FROM review_round x WHERE x.product_id = p.id)
                 ORDER BY pending DESC, p.updated_at DESC, p.code
                """, (rs, i) -> new QueueItem(rs.getString("id"), rs.getString("code"), rs.getString("name"),
                rs.getString("risk"), rs.getString("status"), rs.getInt("version"), rs.getInt("submitted_version"),
                rs.getString("display_name"), rs.getTimestamp("submitted_at").toInstant(), rs.getBoolean("pending")),
                ops, committee, user.id(), user.id(), ops, committee, user.id());
    }

    Detail detail(Product product) {
        var rounds = jdbc.query("""
                SELECT r.*, u.display_name AS submitter, i.display_name AS initial_name, f.display_name AS final_name
                  FROM review_round r JOIN app_user u ON u.id = r.submitted_by
                  LEFT JOIN app_user i ON i.id = r.initial_by
                  LEFT JOIN app_user f ON f.id = r.final_by
                 WHERE r.product_id = ? ORDER BY r.submitted_version
                """, (rs, i) -> new Round(rs.getInt("submitted_version"), rs.getString("submitter"),
                rs.getTimestamp("submitted_at").toInstant(), snapshot(rs.getString("snapshot")),
                review(rs, "initial", null), review(rs, "final", rs.getString("final_risk"))), product.id());
        Listing listing = null;
        List<Event> events = List.of();
        if (!rounds.isEmpty() && ("LISTED".equals(product.status()) || "DELISTED".equals(product.status()))) {
            listing = listing(product.id());
            events = jdbc.query("""
                    SELECT e.version, e.occurred_at, COALESCE(u.display_name, '系统') AS actor, e.result, e.reason
                      FROM review_listing_event e LEFT JOIN app_user u ON u.id = e.actor_id
                     WHERE e.product_id = ? ORDER BY e.id
                    """, (rs, i) -> new Event(rs.getInt(1), rs.getTimestamp(2).toInstant(), rs.getString(3),
                    rs.getString(4), rs.getString(5)), product.id());
        }
        return new Detail(product.id(), product.version(), product.status(), rounds, listing, events);
    }

    Listing listing(String id) {
        return jdbc.query("""
                SELECT version, listed_at, synced_version, published_at, stopped_at FROM review_listing WHERE product_id = ?
                """, (rs, i) -> new Listing(rs.getInt("version"), rs.getTimestamp("listed_at").toInstant(),
                rs.getObject("synced_version", Integer.class), instant(rs, "published_at"), instant(rs, "stopped_at")), id)
                .stream().findFirst().orElseThrow(ReviewRepository::notFound);
    }

    Snapshot snapshot(String value) {
        try {
            return json.readValue(value, Snapshot.class);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Cannot read review snapshot", error);
        }
    }

    private static Review review(ResultSet rs, String stage, String risk) throws SQLException {
        var decision = rs.getString(stage + "_decision");
        if (decision == null) return null;
        return new Review(rs.getString(stage + "_name"), instant(rs, stage + "_at"),
                Decision.valueOf(decision), rs.getString(stage + "_reason"), risk);
    }

    private static Instant instant(ResultSet rs, String field) throws SQLException {
        var value = rs.getTimestamp(field);
        return value == null ? null : value.toInstant();
    }

    static void requireOne(int count) {
        if (count != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
