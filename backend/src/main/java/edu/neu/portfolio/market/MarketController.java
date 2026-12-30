package edu.neu.portfolio.market;

import edu.neu.portfolio.http.ApiError;
import edu.neu.portfolio.http.ApiReply;
import edu.neu.portfolio.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/market")
class MarketController {
    private final MarketService market;

    MarketController(MarketService market) {
        this.market = market;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiReply<Void>> invalidParameter(HttpServletRequest request) {
        return ApiError.BAD_REQUEST.response(request);
    }

    @ExceptionHandler(MarketCatalog.MissingProjection.class)
    ResponseEntity<ApiReply<Void>> unavailable(MarketCatalog.MissingProjection error, HttpServletRequest request) {
        org.slf4j.LoggerFactory.getLogger(MarketController.class).error(error.getMessage(), error);
        return ApiError.DATABASE_UNAVAILABLE.response(request);
    }

    @GetMapping
    ApiReply<MarketService.Page> list(@RequestParam(defaultValue = "") String q,
                                      @RequestParam(defaultValue = "") String risk,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "5") int size,
                                      HttpServletRequest request) {
        if (page < 1 || page > 100000 || size < 1 || size > 50 || q.length() > 80
                || !(risk.isEmpty() || risk.matches("R[1-5]"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ApiReply.ok(request, market.list(q.strip(), risk, page, size));
    }

    @GetMapping("/{id}")
    ApiReply<MarketService.Detail> detail(@PathVariable String id,
                                         @RequestParam(defaultValue = "3m") String period,
                                         @AuthenticationPrincipal CurrentUser user,
                                         HttpServletRequest request) {
        if (!Performance.MONTHS.containsKey(period)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return ApiReply.ok(request, market.detail(id, period, user.id()));
    }
}
