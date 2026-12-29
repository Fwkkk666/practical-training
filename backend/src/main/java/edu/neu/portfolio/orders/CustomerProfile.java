package edu.neu.portfolio.orders;

record CustomerProfile(
        String username,
        boolean otcEnabled,
        int riskLevel,
        boolean riskProfileValid) {

    String riskLabel() {
        return "C" + riskLevel;
    }
}
