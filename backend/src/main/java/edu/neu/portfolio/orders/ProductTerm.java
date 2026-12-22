package edu.neu.portfolio.orders;

enum ProductTerm {
    SHORT(1, "短期"),
    MEDIUM(2, "中期"),
    LONG(3, "长期");

    private final int rank;
    private final String label;

    ProductTerm(int rank, String label) {
        this.rank = rank;
        this.label = label;
    }

    int rank() {
        return rank;
    }

    String label() {
        return label;
    }
}
