package edu.neu.portfolio.review;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import static edu.neu.portfolio.review.ReviewDtos.*;
import static edu.neu.portfolio.review.ReviewRepository.*;

@Service
class ListingService {
    // Local training defaults, frozen with the application rather than read from a mutable template after approval.
    static final PublishedProducts.Terms TRAINING_TERMS = new PublishedProducts.Terms(
            "1000.00", "100000.00", "交易日 15:00 前受理，截止后顺延至下一交易日。",
            "按资产净值收取投顾服务费，模拟年费率 0.30%。", "沪深 300");

    record Published(PublishedProducts.Product product) {}
    record Closed(String productId, int version, boolean delisted) {}

    private final JdbcTemplate jdbc;
    private final ReviewRepository reviews;
    private final Environment environment;
    private final ApplicationEventPublisher events;

    ListingService(JdbcTemplate jdbc, ReviewRepository reviews, Environment environment, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.reviews = reviews;
        this.environment = environment;
        this.events = events;
    }

    void list(String id, int version, Application round) {
        jdbc.update("""
                INSERT INTO review_listing (product_id, submitted_version, version, listed_at)
                VALUES (?, ?, ?, UTC_TIMESTAMP(6))
                """, id, round.version(), version);
        sync(id, reviews.listing(id), round.snapshot(), null);
    }

    void sync(String id, Listing listing, Snapshot snapshot, String actor) {
        // Only a simulated refusal is a business outcome. A failed DB write must roll back the approval.
        if (!environment.getProperty("review.sync-available", Boolean.class, true)) {
            log(id, listing.version(), actor, "SYNC_FAILED", "模拟后台未确认当前配置，暂未发布");
            return;
        }
        requireOne(jdbc.update("""
                UPDATE review_listing SET synced_version = version, published_at = UTC_TIMESTAMP(6)
                 WHERE product_id = ? AND version = ? AND published_at IS NULL AND stopped_at IS NULL
                """, id, listing.version()));
        events.publishEvent(new Published(PublishedProducts.product(id, listing.version(), listing.listedAt(), snapshot)));
        log(id, listing.version(), actor, "PUBLISHED", "模拟后台已确认当前配置，产品已发布");
    }

    void close(String id, int version, String actor, String reason, boolean delist) {
        jdbc.update("""
                UPDATE review_listing SET stopped_at = COALESCE(stopped_at, UTC_TIMESTAMP(6))
                 WHERE product_id = ? AND version = ?
                """, id, version);
        events.publishEvent(new Closed(id, version, delist));
        log(id, version, actor, delist ? "DELISTED" : "STOPPED", reason);
    }

    private void log(String id, int version, String actor, String result, String reason) {
        jdbc.update("""
                INSERT INTO review_listing_event (product_id, version, actor_id, occurred_at, result, reason)
                VALUES (?, ?, ?, UTC_TIMESTAMP(6), ?, ?)
                """, id, version, actor, result, reason);
    }
}
