package edu.neu.portfolio.orders;

final class OrderRuleException extends RuntimeException {
    private final int status;
    private final String code;

    OrderRuleException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    int status() {
        return status;
    }

    String code() {
        return code;
    }

    static OrderRuleException conflict(String code, String message) {
        return new OrderRuleException(409, code, message);
    }

    static OrderRuleException notFound(String message) {
        return new OrderRuleException(404, "NOT_FOUND", message);
    }

    static OrderRuleException badRequest(String message) {
        return new OrderRuleException(400, "BAD_REQUEST", message);
    }
}
