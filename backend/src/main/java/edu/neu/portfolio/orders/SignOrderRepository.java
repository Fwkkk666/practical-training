package edu.neu.portfolio.orders;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class SignOrderRepository {
    private static final String SELECT_ORDER = """
            SELECT id, customer_id, product_id, product_version, product_name,
                   customer_risk_level, product_risk_level, term_matched, types_matched,
                   suitability_result, idempotency_key, receipt_code, receipt_message, status, created_at
            FROM sign_order
            """;

    private final JdbcTemplate jdbc;

    SignOrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<StoredOrder> findByIdempotencyKey(String customerId, String idempotencyKey) {
        return jdbc.query(SELECT_ORDER + " WHERE customer_id = ? AND idempotency_key = ?",
                this::mapOrder, customerId, idempotencyKey).stream().findFirst();
    }

    Optional<StoredOrder> findByIdAndCustomer(String id, String customerId) {
        return jdbc.query(SELECT_ORDER + " WHERE id = ? AND customer_id = ?",
                this::mapOrder, id, customerId).stream().findFirst();
    }

    List<StoredOrder> listByCustomer(String customerId) {
        return jdbc.query(SELECT_ORDER + " WHERE customer_id = ? ORDER BY created_at DESC, id DESC",
                this::mapOrder, customerId);
    }

    boolean existsByCustomerProductVersion(String customerId, String productId, String productVersion) {
        var count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sign_order
                WHERE customer_id = ? AND product_id = ? AND product_version = ?
                """, Integer.class, customerId, productId, productVersion);
        return count != null && count > 0;
    }

    List<ConfirmationAcknowledgement> findConfirmations(String orderId) {
        return jdbc.query("""
                SELECT confirmation_code, confirmation_title, agreed_at
                FROM sign_order_confirmation
                WHERE order_id = ?
                ORDER BY confirmation_code
                """, (rs, rowNum) -> new ConfirmationAcknowledgement(
                rs.getString("confirmation_code"),
                rs.getString("confirmation_title"),
                rs.getObject("agreed_at", LocalDateTime.class).toInstant(ZoneOffset.UTC).toString()),
                orderId);
    }

    void insert(StoredOrder order, List<ConfirmationDocument> confirmations) {
        var at = LocalDateTime.ofInstant(order.createdAt(), ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO sign_order (
                    id, customer_id, product_id, product_version, product_name,
                    customer_risk_level, product_risk_level, term_matched, types_matched,
                    suitability_result, idempotency_key, receipt_code, receipt_message, status, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                order.id(), order.customerId(), order.productId(), order.productVersion(), order.productName(),
                order.customerRiskLevel(), order.productRiskLevel(), order.termMatched(), order.typesMatched(),
                order.suitabilityResult(), order.idempotencyKey(), order.receiptCode(), order.receiptMessage(),
                order.status(), at);
        for (var document : confirmations) {
            jdbc.update("""
                    INSERT INTO sign_order_confirmation (
                        order_id, confirmation_code, confirmation_title, agreed_at
                    ) VALUES (?, ?, ?, ?)
                    """, order.id(), document.code(), document.title(), at);
        }
    }

    private StoredOrder mapOrder(ResultSet rs, int rowNum) throws SQLException {
        return new StoredOrder(
                rs.getString("id"),
                rs.getString("customer_id"),
                rs.getString("product_id"),
                rs.getString("product_version"),
                rs.getString("product_name"),
                rs.getString("customer_risk_level"),
                rs.getString("product_risk_level"),
                rs.getBoolean("term_matched"),
                rs.getBoolean("types_matched"),
                rs.getString("suitability_result"),
                rs.getString("idempotency_key"),
                rs.getString("receipt_code"),
                rs.getString("receipt_message"),
                rs.getString("status"),
                rs.getObject("created_at", LocalDateTime.class).toInstant(ZoneOffset.UTC));
    }
}
