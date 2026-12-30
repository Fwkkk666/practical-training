package edu.neu.portfolio.review;

import edu.neu.portfolio.http.ApiReply;
import edu.neu.portfolio.review.PublishedProducts.Product;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/market/listings")
@PreAuthorize("hasAuthority('market:read')")
class PublishedProductController {
    private final PublishedProducts products;

    PublishedProductController(PublishedProducts products) {
        this.products = products;
    }

    @GetMapping
    ApiReply<List<Product>> list(HttpServletRequest request) {
        return ApiReply.ok(request, products.list());
    }

    @GetMapping("/{id}")
    ApiReply<Product> detail(@PathVariable String id, @RequestParam(required = false) Integer version,
                             HttpServletRequest request) {
        return ApiReply.ok(request, products.get(id, version));
    }
}
