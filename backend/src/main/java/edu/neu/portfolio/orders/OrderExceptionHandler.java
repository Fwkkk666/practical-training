package edu.neu.portfolio.orders;

import edu.neu.portfolio.http.ApiReply;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class OrderExceptionHandler {

    @ExceptionHandler(OrderRuleException.class)
    ResponseEntity<ApiReply<Void>> handle(OrderRuleException exception, HttpServletResponse response) {
        var requestId = response.getHeader("X-Request-Id");
        if (requestId == null) {
            requestId = UUID.randomUUID().toString();
        }
        return ResponseEntity.status(exception.status())
                .body(new ApiReply<Void>(exception.code(), exception.getMessage(), null, requestId));
    }
}
