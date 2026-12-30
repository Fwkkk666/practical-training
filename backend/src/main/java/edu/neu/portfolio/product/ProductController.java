package edu.neu.portfolio.product;

import edu.neu.portfolio.http.ApiReply;
import edu.neu.portfolio.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
@PreAuthorize("hasAuthority('product:edit')")
class ProductController {
    private final ProductService products;

    ProductController(ProductService products) {
        this.products = products;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ApiReply<Void>> rejected(ResponseStatusException error, HttpServletRequest request) {
        var status = HttpStatus.valueOf(error.getStatusCode().value());
        return ResponseEntity.status(status).body(new ApiReply<>(status.name(), error.getReason(), null,
                ApiReply.ok(request, null).requestId()));
    }

    @GetMapping
    ApiReply<List<ProductDtos.ProductSummary>> list(@AuthenticationPrincipal CurrentUser user,
                                                    HttpServletRequest request) {
        return ApiReply.ok(request, products.list(user));
    }

    @GetMapping("/catalog")
    ApiReply<ProductDtos.Catalog> catalog(HttpServletRequest request) {
        return ApiReply.ok(request, products.options());
    }

    @GetMapping("/{id}")
    ApiReply<ProductDtos.ProductDetail> get(@PathVariable String id,
                                            @AuthenticationPrincipal CurrentUser user,
                                            HttpServletRequest request) {
        return ApiReply.ok(request, products.get(id, user));
    }

    @PostMapping
    ApiReply<ProductDtos.ProductDetail> create(@Valid @RequestBody ProductDtos.CreateRequest body,
                                               @AuthenticationPrincipal CurrentUser user,
                                               HttpServletRequest request) {
        return ApiReply.ok(request, products.create(body, user));
    }

    @PutMapping("/{id}")
    ApiReply<ProductDtos.ProductDetail> update(@PathVariable String id,
                                               @Valid @RequestBody ProductDtos.UpdateRequest body,
                                               @AuthenticationPrincipal CurrentUser user,
                                               HttpServletRequest request) {
        return ApiReply.ok(request, products.update(id, body, user));
    }

    @PostMapping("/import")
    ApiReply<ProductDtos.ProductDetail> importSource(@Valid @RequestBody ProductDtos.ImportRequest body,
                                                     @AuthenticationPrincipal CurrentUser user,
                                                     HttpServletRequest request) {
        return ApiReply.ok(request, products.importSource(body, user));
    }
}
