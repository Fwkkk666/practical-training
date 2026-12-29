package edu.neu.portfolio.orders;

import java.util.List;

public record SignOrderView(
        String id,
        String productId,
        int version,
        String productName,
        String status,
        String suitabilityResult,
        String receiptCode,
        String receiptMessage,
        String createdAt,
        List<ConfirmationAcknowledgement> confirmations) {
}
