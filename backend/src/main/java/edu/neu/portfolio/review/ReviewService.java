package edu.neu.portfolio.review;

import edu.neu.portfolio.allocation.AllocationDtos.Problem;
import edu.neu.portfolio.allocation.PortfolioService;
import edu.neu.portfolio.identity.CurrentUser;
import edu.neu.portfolio.product.ProductCatalog;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static edu.neu.portfolio.allocation.AllocationRules.normalizeText;
import static edu.neu.portfolio.identity.Permissions.*;
import static edu.neu.portfolio.review.ReviewDtos.*;
import static edu.neu.portfolio.review.ReviewRepository.*;

@Service
@Transactional(readOnly = true)
class ReviewService {
    private final ReviewRepository reviews;
    private final ProductCatalog catalog;
    private final PortfolioService portfolios;
    private final ListingService listings;

    ReviewService(ReviewRepository reviews, ProductCatalog catalog, PortfolioService portfolios, ListingService listings) {
        this.reviews = reviews;
        this.catalog = catalog;
        this.portfolios = portfolios;
        this.listings = listings;
    }

    Detail history(String id, CurrentUser user) {
        return reviews.detail(owned(id, user, false));
    }

    List<QueueItem> queue(CurrentUser user) {
        return reviews.queue(user);
    }

    Detail detail(String id, CurrentUser user) {
        var product = reviews.product(id, false);
        if (product.owner().equals(user.id()) || "DRAFT".equals(product.status())) throw notFound();
        var round = reviews.latest(id);
        if (!user.hasPermission(REVIEW_INITIAL)
                && !(user.hasPermission(REVIEW_FINAL) && round.passedInitial() && !user.id().equals(round.initialBy()))) {
            throw notFound();
        }
        return reviews.detail(product);
    }

    // Keep the rule and fund metadata read by #3 stable until the snapshot is committed.
    @Transactional(isolation = Isolation.SERIALIZABLE)
    Detail submit(String id, Submission request, CurrentUser user) {
        var product = owned(id, user, true);
        if (product.version() != request.version()
                || !("DRAFT".equals(product.status()) || "REJECTED".equals(product.status()))) throw conflict();
        var config = portfolios.configurationForSubmission(id, request.version());
        var feature = catalog.feature(product.feature()).orElseThrow(ReviewService::badRequest);
        var snapshot = new Snapshot(product.code(), product.name(), product.risk(), product.strategy(),
                catalog.strategyName(product.strategy()), feature.code(), feature.name(),
                feature.investmentHorizon(), feature.dualRecordingRequired(), feature.caRequired(),
                request.materials(), ListingService.TRAINING_TERMS, config.funds(), config.cashWeight(), config.concentrationNote());
        reviews.advance(product, "PENDING_INITIAL");
        reviews.submit(product, snapshot);
        return current(id);
    }

    @Transactional
    Detail initial(String id, DecisionRequest request, CurrentUser user) {
        var product = locked(id, request.version(), "PENDING_INITIAL", user);
        var round = reviews.latest(id);
        if (round.version() + 1 != product.version()) throw conflict();
        if (request.riskLevel() != null) throw badRequest();
        var reason = reason(request.reason(), request.decision() == Decision.REJECT);
        reviews.advance(product, request.decision() == Decision.APPROVE ? "PENDING_FINAL" : "REJECTED");
        reviews.initial(id, round.version(), user.id(), request.decision(), reason);
        return current(id);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    Detail finish(String id, DecisionRequest request, CurrentUser user) {
        var product = locked(id, request.version(), "PENDING_FINAL", user);
        var round = reviews.latest(id);
        if (user.id().equals(round.initialBy())) throw forbidden();
        if (!round.passedInitial() || round.version() + 2 != product.version()) throw conflict();

        var decision = request.decision();
        var reason = reason(request.reason(), decision == Decision.REJECT);
        if (decision == Decision.APPROVE) {
            if (request.riskLevel() == null) throw badRequest();
            String failure = recheck(product, round, request.riskLevel());
            if (failure != null) {
                decision = Decision.REJECT;
                reason = reason.isEmpty() ? failure : failure + "。" + reason;
            }
        }
        reviews.advance(product, decision == Decision.APPROVE ? "LISTED" : "REJECTED");
        reviews.finish(id, round.version(), user.id(), decision, reason, request.riskLevel());
        if (decision == Decision.APPROVE) listings.list(id, product.version() + 1, round);
        return current(id);
    }

    private String recheck(Product product, Application round, String assessed) {
        var proposed = round.snapshot().riskLevel();
        if (!assessed.equals(proposed)) return "会签等级 " + assessed + " 与申报等级 " + proposed + " 不一致";
        var validation = portfolios.recheckForApproval(product.id(), product.version(), round.snapshot().funds());
        if (validation.valid()) return null;
        return "终审复检未通过：" + validation.errors().stream().map(Problem::message).collect(Collectors.joining("；"));
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    Detail retry(String id, ListingRequest request, CurrentUser user) {
        var product = locked(id, request.version(), "LISTED", user);
        var listing = reviews.listing(id);
        if (listing.version() != product.version() || listing.publishedAt() != null || listing.stoppedAt() != null) {
            throw conflict();
        }
        var snapshot = reviews.latest(id).snapshot();
        if (!portfolios.recheckForApproval(id, product.version(), snapshot.funds()).valid()) throw conflict();
        listings.sync(id, listing, snapshot, user.id());
        return current(id);
    }

    @Transactional
    Detail stop(String id, ListingRequest request, CurrentUser user, boolean delist) {
        var product = locked(id, request.version(), "LISTED", user);
        if (delist && user.id().equals(reviews.latest(id).initialBy())) throw forbidden();
        var reason = reason(request.reason(), true);
        var listing = reviews.listing(id);
        if (!delist && listing.stoppedAt() != null) throw conflict();
        reviews.advance(product, delist ? "DELISTED" : "LISTED");
        listings.close(id, listing.version(), user.id(), reason, delist);
        return current(id);
    }

    private Product owned(String id, CurrentUser user, boolean lock) {
        var product = reviews.product(id, lock);
        if (!product.owner().equals(user.id())) throw notFound();
        return product;
    }

    private Product locked(String id, int version, String expectedStatus, CurrentUser user) {
        var product = reviews.product(id, true);
        if (product.owner().equals(user.id())) throw forbidden();
        if (version != product.version() || !expectedStatus.equals(product.status())) throw conflict();
        return product;
    }

    private Detail current(String id) {
        return reviews.detail(reviews.product(id, false));
    }

    private static String reason(String value, boolean required) {
        String result = normalizeText(value);
        if (required && result.isEmpty()) throw badRequest();
        return result;
    }

    private static AccessDeniedException forbidden() {
        return new AccessDeniedException("创建人、初审人和终审人必须为不同人员");
    }

    private static ResponseStatusException badRequest() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
