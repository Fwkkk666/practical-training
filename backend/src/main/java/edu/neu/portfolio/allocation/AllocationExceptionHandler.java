package edu.neu.portfolio.allocation;

import edu.neu.portfolio.http.ApiReply;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class AllocationExceptionHandler {
    @ExceptionHandler(AllocationException.class)
    ResponseEntity<ApiReply<AllocationDtos.Validation>> handle(AllocationException error, HttpServletRequest request) {
        return ResponseEntity.status(error.status).body(new ApiReply<>(error.code, error.getMessage(),
                error.validation, ApiReply.ok(request, null).requestId()));
    }
}
