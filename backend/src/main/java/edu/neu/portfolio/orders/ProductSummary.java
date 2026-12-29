package edu.neu.portfolio.orders;

public record ProductSummary(
        String productId,
        String productCode,
        int version,
        String name,
        String riskLevel) {
}
