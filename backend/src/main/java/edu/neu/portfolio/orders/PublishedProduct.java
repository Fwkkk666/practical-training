package edu.neu.portfolio.orders;

record PublishedProduct(String productId, String productCode, String name, int version, int riskLevel) {

    String riskLabel() {
        return "R" + riskLevel;
    }
}
