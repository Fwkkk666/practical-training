package edu.neu.portfolio.orders;

import java.util.List;

record SuitabilityAssessment(
        boolean otcEnabled,
        boolean riskProfileValid,
        boolean riskMatched,
        List<String> blockingReasons,
        String suitabilityResult) {

    SuitabilityAssessment {
        blockingReasons = List.copyOf(blockingReasons);
    }

    boolean eligible() {
        return blockingReasons.isEmpty();
    }
}
