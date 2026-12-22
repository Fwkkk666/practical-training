package edu.neu.portfolio.orders;

import java.util.List;

record PublishedProduct(
        String productId,
        String versionId,
        String name,
        int riskLevel,
        ProductTerm term,
        List<ProductType> types,
        List<RestrictedFund> restrictedFunds,
        boolean requiresRecording,
        boolean requiresCa) {

    PublishedProduct {
        types = List.copyOf(types);
        restrictedFunds = List.copyOf(restrictedFunds);
    }

    String riskLabel() {
        return "R" + riskLevel;
    }
}
