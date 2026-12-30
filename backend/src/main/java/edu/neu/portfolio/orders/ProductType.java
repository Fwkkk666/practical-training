package edu.neu.portfolio.orders;

enum ProductType {
    MONEY_MARKET("货币市场"),
    FIXED_INCOME("固定收益"),
    EQUITY("权益"),
    DERIVATIVE("衍生品"),
    OTHER("其他");

    private final String label;

    ProductType(String label) {
        this.label = label;
    }

    String label() {
        return label;
    }
}
