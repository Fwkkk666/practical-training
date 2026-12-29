package edu.neu.portfolio.review;

import edu.neu.portfolio.http.ApiReply;
import edu.neu.portfolio.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static edu.neu.portfolio.review.ReviewDtos.*;

@RestController
class ReviewController {
    private final ReviewService reviews;

    ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/api/products/{id}/reviews")
    @PreAuthorize("hasAuthority('product:edit')")
    ApiReply<Detail> history(@PathVariable String id, @AuthenticationPrincipal CurrentUser user,
                             HttpServletRequest request) {
        return ApiReply.ok(request, reviews.history(id, user));
    }

    @PostMapping("/api/products/{id}/reviews")
    @PreAuthorize("hasAuthority('product:edit')")
    ApiReply<Detail> submit(@PathVariable String id, @Valid @RequestBody Submission body,
                            @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, reviews.submit(id, body, user));
    }

    @GetMapping("/api/reviews")
    @PreAuthorize("hasAnyAuthority('review:initial', 'review:final')")
    ApiReply<List<QueueItem>> queue(@AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, reviews.queue(user));
    }

    @GetMapping("/api/reviews/{id}")
    @PreAuthorize("hasAnyAuthority('review:initial', 'review:final')")
    ApiReply<Detail> detail(@PathVariable String id, @AuthenticationPrincipal CurrentUser user,
                            HttpServletRequest request) {
        return ApiReply.ok(request, reviews.detail(id, user));
    }

    @PostMapping("/api/reviews/{id}/initial")
    @PreAuthorize("hasAuthority('review:initial')")
    ApiReply<Detail> initial(@PathVariable String id, @Valid @RequestBody DecisionRequest body,
                             @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, reviews.initial(id, body, user));
    }

    @PostMapping("/api/reviews/{id}/final")
    @PreAuthorize("hasAuthority('review:final')")
    ApiReply<Detail> finish(@PathVariable String id, @Valid @RequestBody DecisionRequest body,
                            @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, reviews.finish(id, body, user));
    }

    @PostMapping("/api/reviews/{id}/retry")
    @PreAuthorize("hasAuthority('review:initial')")
    ApiReply<Detail> retry(@PathVariable String id, @Valid @RequestBody ListingRequest body,
                           @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, reviews.retry(id, body, user));
    }

    @PostMapping("/api/reviews/{id}/stop")
    @PreAuthorize("hasAuthority('review:initial')")
    ApiReply<Detail> stop(@PathVariable String id, @Valid @RequestBody ListingRequest body,
                          @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, reviews.stop(id, body, user, false));
    }

    @PostMapping("/api/reviews/{id}/delist")
    @PreAuthorize("hasAuthority('review:final')")
    ApiReply<Detail> delist(@PathVariable String id, @Valid @RequestBody ListingRequest body,
                            @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, reviews.stop(id, body, user, true));
    }
}
