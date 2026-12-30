package edu.neu.portfolio.review;

import java.math.BigDecimal;
import java.time.ZoneOffset;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** When #5 is installed, keep its read model in the same transaction as the listing. */
@Component
@ConditionalOnClass(name = "edu.neu.portfolio.market.MarketService")
class MarketListingProjection {
    private final JdbcTemplate jdbc;

    MarketListingProjection(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener
    void publish(ListingService.Published event) {
        var product = event.product();
        var terms = product.terms();
        var date = product.listedAt().atZone(ZoneOffset.UTC).toLocalDate();
        jdbc.update("""
                INSERT INTO market_product
                  (id, code, name, product_type, risk, version, synced_version, status, materials_ready, sale_open,
                   listed_at, effective_at, cash, minimum, daily_limit, strategy, feature, manager, hours, fee,
                   warning, source_label, benchmark_name)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'LISTED', TRUE, TRUE, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, product.productId(), product.code(), product.name(), product.strategyName(), product.riskLevel(),
                product.version(), product.version(), date, date, new BigDecimal(product.cashWeight()),
                new BigDecimal(terms.minimum()), new BigDecimal(terms.dailyLimit()), product.strategy(), product.feature(),
                product.manager(), terms.hours(), terms.fee(), disclosures(product), "实训模拟产品 · 获批目标配置", terms.benchmark());
        for (var fund : product.funds()) {
            jdbc.update("""
                    INSERT INTO market_target (product_id, version, code, name, category, weight)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, product.productId(), product.version(), fund.code(), fund.name(), fund.category(),
                    new BigDecimal(fund.weight()));
        }
    }

    // #5's target rows only include code, name, category and weight. Preserve fund-specific disclosures too.
    private String disclosures(PublishedProducts.Product product) {
        var text = new StringBuilder(product.warning());
        for (var fund : product.funds()) {
            if (fund.lockDays() == 0 && fund.openingArrangement().isBlank() && fund.riskNotice().isBlank()) continue;
            text.append("\n").append(fund.code()).append(" ").append(fund.name());
            if (fund.lockDays() > 0) text.append("，锁定期 ").append(fund.lockDays()).append(" 天");
            if (!fund.openingArrangement().isBlank()) text.append("，").append(fund.openingArrangement());
            if (!fund.riskNotice().isBlank()) text.append("，").append(fund.riskNotice());
        }
        return text.toString();
    }

    @EventListener
    void close(ListingService.Closed event) {
        jdbc.update("""
                UPDATE market_product SET sale_open = FALSE, status = ?
                 WHERE id = ? AND version = ?
                """, event.delisted() ? "DELISTED" : "LISTED", event.productId(), event.version());
    }
}
