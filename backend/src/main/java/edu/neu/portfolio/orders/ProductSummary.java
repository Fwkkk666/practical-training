package edu.neu.portfolio.orders;

import java.util.List;

public record ProductSummary(
        String productId,
        String versionId,
        String name,
        String riskLevel,
        String term,
        List<String> types,
        boolean hasRestrictedFunds,
        boolean requiresRecording,
        boolean requiresCa) {
}
