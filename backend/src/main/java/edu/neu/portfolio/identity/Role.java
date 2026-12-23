package edu.neu.portfolio.identity;

import java.util.List;

import static edu.neu.portfolio.identity.Permissions.*;

public enum Role {
    ADVISOR(PRODUCT_EDIT, PORTFOLIO_EDIT),
    OPS_REVIEWER(REVIEW_INITIAL),
    COMMITTEE_REVIEWER(REVIEW_FINAL),
    CUSTOMER(MARKET_READ, ORDER_SELF);

    private final List<String> permissions;

    Role(String... permissions) {
        this.permissions = List.of(permissions);
    }

    public List<String> permissions() {
        return permissions;
    }
}
