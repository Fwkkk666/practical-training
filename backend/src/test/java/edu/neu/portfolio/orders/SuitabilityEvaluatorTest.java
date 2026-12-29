package edu.neu.portfolio.orders;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuitabilityEvaluatorTest {
    private final SuitabilityEvaluator evaluator = new SuitabilityEvaluator();

    @Test
    void matchesWhenRiskTermTypesAndTemplateRequirementsAlign() {
        var assessment = evaluator.assess(
                product(3, ProductTerm.MEDIUM, List.of(ProductType.EQUITY), List.of(), false, false),
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.EQUITY),
                        Set.of(), false, false));

        assertTrue(assessment.eligible());
        assertEquals("MATCH", assessment.suitabilityResult());
        assertTrue(assessment.riskMatched());
        assertTrue(assessment.termMatched());
        assertTrue(assessment.typesMatched());
        assertTrue(assessment.differences().isEmpty());
    }

    @Test
    void allowsProductRiskBelowCustomerRisk() {
        var assessment = evaluator.assess(
                product(2, ProductTerm.MEDIUM, List.of(ProductType.EQUITY), List.of(), false, false),
                customer(true, 4, true, ProductTerm.LONG, Set.of(ProductType.EQUITY),
                        Set.of(), false, false));

        assertTrue(assessment.eligible());
        assertTrue(assessment.riskMatched());
    }

    @Test
    void blocksStrongRiskMismatch() {
        var assessment = evaluator.assess(
                product(3, ProductTerm.MEDIUM, List.of(ProductType.EQUITY), List.of(), false, false),
                customer(true, 2, true, ProductTerm.MEDIUM, Set.of(ProductType.EQUITY),
                        Set.of(), false, false));

        assertFalse(assessment.eligible());
        assertEquals("BLOCKED", assessment.suitabilityResult());
        assertFalse(assessment.riskMatched());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("风险等级不匹配")));
    }

    @Test
    void blocksWhenOtcPermissionIsClosed() {
        var assessment = evaluator.assess(
                product(2, ProductTerm.MEDIUM, List.of(ProductType.FIXED_INCOME), List.of(), false, false),
                customer(false, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.FIXED_INCOME),
                        Set.of(), false, false));

        assertFalse(assessment.eligible());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("OTC 权限未开通")));
    }

    @Test
    void blocksWhenRiskAssessmentIsInvalid() {
        var assessment = evaluator.assess(
                product(2, ProductTerm.MEDIUM, List.of(ProductType.FIXED_INCOME), List.of(), false, false),
                customer(true, 3, false, ProductTerm.MEDIUM, Set.of(ProductType.FIXED_INCOME),
                        Set.of(), false, false));

        assertFalse(assessment.eligible());
        assertFalse(assessment.riskMatched());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("风险测评")));
    }

    @Test
    void requiresWarningOnlyForTermDifference() {
        var assessment = evaluator.assess(
                product(3, ProductTerm.LONG, List.of(ProductType.EQUITY), List.of(), false, false),
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.EQUITY),
                        Set.of(), false, false));

        assertTrue(assessment.eligible());
        assertEquals("WARNING", assessment.suitabilityResult());
        assertFalse(assessment.termMatched());
        assertTrue(assessment.typesMatched());
        assertTrue(assessment.differences().stream()
                .anyMatch(reason -> reason.contains("投资期限不匹配")));
    }

    @Test
    void requiresWarningOnlyForTypeDifference() {
        var assessment = evaluator.assess(
                product(2, ProductTerm.MEDIUM,
                        List.of(ProductType.EQUITY, ProductType.DERIVATIVE), List.of(), false, false),
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.EQUITY),
                        Set.of(), false, false));

        assertTrue(assessment.eligible());
        assertEquals("WARNING", assessment.suitabilityResult());
        assertTrue(assessment.termMatched());
        assertFalse(assessment.typesMatched());
        assertTrue(assessment.differences().stream()
                .anyMatch(reason -> reason.contains("衍生品")));
    }

    @Test
    void blocksUnknownRequirementsInsteadOfTreatingThemAsExemptions() {
        var assessment = evaluator.assess(
                product(3, null, List.of(ProductType.EQUITY), List.of(), null, null),
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.EQUITY),
                        Set.of(), false, false));

        assertFalse(assessment.eligible());
        assertFalse(assessment.termMatched());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("投资期限")));
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("双录或 CA")));
    }

    @Test
    void blocksClosedFundProductWithIncompatibleTerm() {
        var assessment = evaluator.assess(
                product(2, ProductTerm.LONG, List.of(ProductType.FIXED_INCOME),
                        List.of(new RestrictedFund("F90001", "安享定开债券基金")), false, false),
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.FIXED_INCOME),
                        Set.of(), false, false));

        assertFalse(assessment.eligible());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("封闭/定开基金")));
    }

    @Test
    void requiresSpecialConsentForUnconsentedClosedFunds() {
        var product = product(2, ProductTerm.MEDIUM, List.of(ProductType.FIXED_INCOME),
                List.of(new RestrictedFund("F90001", "安享定开债券基金")), false, false);
        var original = evaluator.assess(product,
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.FIXED_INCOME),
                        Set.of(), false, false));

        assertTrue(original.eligible());
        assertEquals("MATCH", original.suitabilityResult());
        assertTrue(original.requiresSpecialFundConsent());
        assertEquals(1, original.unconsentedRestrictedFunds().size());

        var consented = evaluator.assess(product,
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.FIXED_INCOME),
                        Set.of("F90001"), false, false));
        assertTrue(consented.eligible());
        assertFalse(consented.requiresSpecialFundConsent());
        assertTrue(consented.unconsentedRestrictedFunds().isEmpty());
    }

    @Test
    void blocksWhenRequiredRecordingOrCaIsIncomplete() {
        var assessment = evaluator.assess(
                product(2, ProductTerm.MEDIUM, List.of(ProductType.FIXED_INCOME),
                        List.of(), true, true),
                customer(true, 3, true, ProductTerm.MEDIUM, Set.of(ProductType.FIXED_INCOME),
                        Set.of(), false, false));

        assertFalse(assessment.eligible());
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("双录")));
        assertTrue(assessment.blockingReasons().stream()
                .anyMatch(reason -> reason.contains("CA 认证")));
    }

    private static PublishedProduct product(int risk, ProductTerm term, List<ProductType> types,
                                            List<RestrictedFund> restrictedFunds,
                                            Boolean requiresRecording, Boolean requiresCa) {
        return new PublishedProduct("product-1", "P0001", "测试产品", 2, risk, term, types,
                restrictedFunds, requiresRecording, requiresCa);
    }

    private static CustomerProfile customer(boolean otcEnabled, int riskLevel, boolean valid,
                                            ProductTerm term, Set<ProductType> types,
                                            Set<String> consents, boolean recording, boolean ca) {
        return new CustomerProfile("test", otcEnabled, riskLevel, valid, term, types, consents, recording, ca);
    }
}
