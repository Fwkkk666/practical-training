package edu.neu.portfolio.orders;

import java.util.List;

public record SuitabilityCheck(
        String productId,
        int version,
        String productCode,
        String productName,
        String customerRiskLevel,
        String productRiskLevel,
        boolean otcEnabled,
        boolean riskProfileValid,
        boolean riskMatched,
        boolean termMatched,
        boolean typesMatched,
        List<String> differences,
        List<String> blockingReasons,
        List<ConfirmationDocument> requiredConfirmations,
        boolean eligible,
        String suitabilityResult) {
}
