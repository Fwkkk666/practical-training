package edu.neu.portfolio.allocation;

final class AllocationException extends RuntimeException {
    final int status;
    final String code;
    final AllocationDtos.Validation validation;

    AllocationException(int status, String code, String message) {
        this(status, code, message, null);
    }

    AllocationException(int status, String code, String message, AllocationDtos.Validation validation) {
        super(message);
        this.status = status;
        this.code = code;
        this.validation = validation;
    }
}
