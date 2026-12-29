package edu.neu.portfolio.orders;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuitabilityEvaluatorTest {
    private final SuitabilityEvaluator evaluator = new SuitabilityEvaluator();

    @Test
    void matchesWhenOtcAndRiskAlign() {
        var assessment = evaluator.assess(product(3), customer(true, 3, true));

        assertTrue(assessment.eligible());
        assertEquals("MATCH", assessment.suitabilityResult());
        assertTrue(assessment.otcEnabled());
        assertTrue(assessment.riskProfileValid());
        assertTrue(assessment.riskMatched());
        assertTrue(assessment.blockingReasons().isEmpty());
    }

    @Test
    void allowsProductRiskBelowCustomerRisk() {
        var assessment = evaluator.assess(product(2), customer(true, 4, true));

        assertTrue(assessment.eligible());
        assertTrue(assessment.riskMatched());
    }

    @Test
    void blocksStrongRiskMismatch() {
        var assessment = evaluator.assess(product(3), customer(true, 2, true));

        assertFalse(assessment.eligible());
        assertEquals("BLOCKED", assessment.suitabilityResult());
        assertFalse(assessment.riskMatched());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("风险等级不匹配")));
    }

    @Test
    void blocksWhenOtcPermissionIsClosed() {
        var assessment = evaluator.assess(product(2), customer(false, 3, true));

        assertFalse(assessment.eligible());
        assertEquals("BLOCKED", assessment.suitabilityResult());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("OTC 权限未开通")));
    }

    @Test
    void blocksWhenRiskAssessmentIsInvalid() {
        var assessment = evaluator.assess(product(2), customer(true, 3, false));

        assertFalse(assessment.eligible());
        assertFalse(assessment.riskMatched());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("风险测评")));
    }

    private static PublishedProduct product(int risk) {
        return new PublishedProduct("product-1", "P0001", "测试产品", 2, risk);
    }

    private static CustomerProfile customer(boolean otc, int risk, boolean valid) {
        return new CustomerProfile("test", otc, risk, valid);
    }
}
