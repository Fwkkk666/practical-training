package edu.neu.portfolio.orders;

import java.util.List;

record PublishedProduct(
        String productId,
        String productCode,
        String name,
        int version,
        int riskLevel,
        ProductTerm term,
        List<ProductType> types,
        List<RestrictedFund> restrictedFunds,
        Boolean dualRecordingRequired,
        Boolean caRequired) {

    PublishedProduct {
        types = List.copyOf(types);
        restrictedFunds = List.copyOf(restrictedFunds);
    }

    String riskLabel() {
        return "R" + riskLevel;
    }
}
