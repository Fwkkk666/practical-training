package edu.neu.portfolio.orders;

import java.time.Instant;

record StoredOrder(
        String id,
        String customerId,
        String productId,
        String productVersion,
        String productName,
        String customerRiskLevel,
        String productRiskLevel,
        boolean termMatched,
        boolean typesMatched,
        String suitabilityResult,
        String idempotencyKey,
        String receiptCode,
        String receiptMessage,
        String status,
        Instant createdAt) {
}
