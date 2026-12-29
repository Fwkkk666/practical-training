package edu.neu.portfolio.allocation;

import edu.neu.portfolio.http.ApiReply;
import edu.neu.portfolio.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static edu.neu.portfolio.allocation.AllocationDtos.*;

@RestController
@RequestMapping("/api/portfolio/products/{id}")
@PreAuthorize("hasAuthority('portfolio:edit')")
class PortfolioController {
    private final PortfolioService portfolios;
    PortfolioController(PortfolioService portfolios) { this.portfolios = portfolios; }

    @GetMapping
    ApiReply<Configuration> get(@PathVariable String id, @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, portfolios.get(id, user.id()));
    }

    @GetMapping("/funds")
    ApiReply<List<Fund>> funds(@PathVariable String id, @RequestParam(defaultValue = "") String q,
                             @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, portfolios.search(id, user.id(), q));
    }

    @PutMapping
    ApiReply<Configuration> save(@PathVariable String id, @Valid @RequestBody Request body,
                                @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, portfolios.save(id, user.id(), body));
    }

    @PostMapping("/validate")
    ApiReply<Validation> validate(@PathVariable String id, @Valid @RequestBody Request body,
                                @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, portfolios.validate(id, user.id(), body));
    }
}
