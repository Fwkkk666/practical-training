package edu.neu.portfolio.orders;

import java.time.Instant;

record StoredOrder(
        String id,
        String customerId,
        String productId,
        int productVersion,
        String productName,
        String customerRiskLevel,
        String productRiskLevel,
        String suitabilityResult,
        String idempotencyKey,
        String receiptCode,
        String receiptMessage,
        String status,
        Instant createdAt) {
}
