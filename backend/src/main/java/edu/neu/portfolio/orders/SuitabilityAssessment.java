package edu.neu.portfolio.orders;

import java.util.List;

record SuitabilityAssessment(
        boolean otcEnabled,
        boolean riskProfileValid,
        boolean riskMatched,
        boolean termMatched,
        boolean typesMatched,
        List<String> differences,
        List<String> blockingReasons,
        List<RestrictedFund> unconsentedRestrictedFunds,
        boolean requiresSpecialFundConsent,
        String suitabilityResult) {

    SuitabilityAssessment {
        differences = List.copyOf(differences);
        blockingReasons = List.copyOf(blockingReasons);
        unconsentedRestrictedFunds = List.copyOf(unconsentedRestrictedFunds);
    }

    boolean eligible() {
        return blockingReasons.isEmpty();
    }
}
