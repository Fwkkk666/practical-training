package edu.neu.portfolio.orders;

import java.util.Set;

record CustomerProfile(
        String username,
        boolean otcEnabled,
        int riskLevel,
        boolean riskProfileValid,
        ProductTerm acceptableTerm,
        Set<ProductType> acceptedTypes,
        Set<String> priorClosedFundConsents,
        boolean recordingCompleted,
        boolean caCompleted) {

    CustomerProfile {
        acceptedTypes = Set.copyOf(acceptedTypes);
        priorClosedFundConsents = Set.copyOf(priorClosedFundConsents);
    }

    String riskLabel() {
        return "C" + riskLevel;
    }
}
