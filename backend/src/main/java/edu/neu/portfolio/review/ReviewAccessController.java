package edu.neu.portfolio.review;

import edu.neu.portfolio.http.ApiReply;
import edu.neu.portfolio.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static edu.neu.portfolio.identity.Permissions.REVIEW_FINAL;
import static edu.neu.portfolio.identity.Permissions.REVIEW_INITIAL;

@RestController
class ReviewAccessController {
    record ReviewAccess(List<String> stages) {}

    @GetMapping("/api/reviews/access")
    ApiReply<ReviewAccess> access(@AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        var stages = Stream.of(REVIEW_INITIAL, REVIEW_FINAL)
                .filter(user::hasPermission)
                .map(permission -> permission.equals(REVIEW_INITIAL) ? "initial" : "final")
                .toList();
        return ApiReply.ok(request, new ReviewAccess(stages));
    }
}
