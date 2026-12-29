package edu.neu.portfolio.orders;

import edu.neu.portfolio.http.ApiError;
import edu.neu.portfolio.http.ApiReply;
import edu.neu.portfolio.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/orders")
@PreAuthorize("hasAuthority('order:self')")
class OrderController {
    private final OrderService orders;

    OrderController(OrderService orders) {
        this.orders = orders;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiReply<Void>> invalidParameter(HttpServletRequest request) {
        return ApiError.BAD_REQUEST.response(request);
    }

    @GetMapping
    ApiReply<List<SignOrderView>> records(@AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, orders.records(user));
    }

    @GetMapping("/products")
    ApiReply<List<ProductSummary>> products(HttpServletRequest request) {
        return ApiReply.ok(request, orders.availableProducts());
    }

    @GetMapping("/suitability-checks")
    ApiReply<SuitabilityCheck> check(@RequestParam String productId, @RequestParam int version,
                                     @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, orders.check(user, productId, version));
    }

    @PostMapping
    ApiReply<SignOrderView> submit(@Valid @RequestBody SubmitOrderRequest body,
                                   @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, orders.submit(user, body));
    }

    @GetMapping("/{id}")
    ApiReply<SignOrderView> record(@PathVariable String id, @AuthenticationPrincipal CurrentUser user,
                                   HttpServletRequest request) {
        return ApiReply.ok(request, orders.record(user, id));
    }
}
