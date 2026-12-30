package edu.neu.portfolio.market;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

import static edu.neu.portfolio.market.ReviewPublications.*;
import static org.junit.jupiter.api.Assertions.*;

class ReviewPublicationsTest {
    @Test
    void sameTotalDoesNotAuthorizeAnotherSnapshot() {
        var cash = new BigDecimal("5.00");
        var product = new MarketService.Product("id", "CP1", "均衡", "组合", "R3", 5,
                "1000.00", LocalDate.of(2026, 12, 18), "实训");
        var first = new Holding("001", "甲", "权益", new BigDecimal("45.0"));
        var second = new Holding("002", "乙", "固收", new BigDecimal("50.00"));
        var approved = new Approval("id", "CP1", 5, cash, List.of(first, second));
        var rows = List.of(new MarketService.Fund("002", "乙", "固收", "50.00"),
                new MarketService.Fund("001", "甲", "权益", "45.00"));
        assertTrue(approved.matches(product, cash, rows));
        assertFalse(approved.matches(product, cash, List.of(
                new MarketService.Fund("001", "甲", "权益", "44.99"),
                new MarketService.Fund("002", "乙", "固收", "50.01"))));
        assertFalse(approved.matches(product, new BigDecimal("5.01"), rows));
        assertFalse(new Approval("id", "CP1", 2, cash, approved.funds()).matches(product, cash, rows));
        assertFalse(new Approval("id", "CP1", 5, cash, List.of(first, first)).matches(product, cash, rows));
    }
}
