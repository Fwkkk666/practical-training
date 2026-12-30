package edu.neu.portfolio.product;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class ProductCatalogTest {
    private final ProductCatalog catalog = new ProductCatalog();

    private ProductDtos.Catalog options() {
        return catalog.options(List.of(
                new ProductDtos.FundOption("010201", "测试一", "权益类"),
                new ProductDtos.FundOption("010202", "测试二", "权益类"),
                new ProductDtos.FundOption("010203", "测试三", "债券类"),
                new ProductDtos.FundOption("010204", "测试四", "债券类"),
                new ProductDtos.FundOption("010205", "测试五", "货币类")));
    }

    @Test
    void exposesConfirmedLocalSamples() {
        var options = options();
        assertEquals(List.of("010201", "010202", "010203", "010204", "010205"),
                options.funds().stream().map(ProductDtos.FundOption::code).toList());
        assertEquals(List.of("BALANCED", "INCOME", "DIVIDEND", "YUNFAN"),
                options.strategies().stream().map(ProductDtos.StrategyOption::code).toList());
        assertEquals(List.of("STABLE", "BALANCED", "AGGRESSIVE"),
                options.features().stream().map(ProductDtos.FeatureOption::code).toList());
        assertEquals(6, options.importSources().size());
        var fof = options.importSources().stream()
                .filter(item -> item.type().equals("FOF")).toList();
        assertEquals(List.of("长风红利FOF", "云帆权益FOF"),
                fof.stream().map(ProductDtos.ImportOption::name).toList());
        assertEquals(List.of("R3", "R5"),
                fof.stream().map(ProductDtos.ImportOption::riskLevel).toList());
    }

    @Test
    void exposesSeparateHorizonRecordingAndCertificateRequirements() {
        assertEquals(List.of(
                new ProductDtos.FeatureOption("STABLE", "稳健配置模板", ProductCatalog.InvestmentHorizon.SHORT, false, false),
                new ProductDtos.FeatureOption("BALANCED", "均衡配置模板", ProductCatalog.InvestmentHorizon.MEDIUM, false, true),
                new ProductDtos.FeatureOption("AGGRESSIVE", "进取配置模板", ProductCatalog.InvestmentHorizon.LONG, true, true)
        ), options().features());
    }

    @Test
    void computesExactCashAndOmitsZeroWeightFunds() {
        var options = options();
        for (var source : options.importSources()) {
            var sum = source.funds().stream().map(fund -> new BigDecimal(fund.weight()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertEquals(new BigDecimal("95.00"), sum, source.name());
            assertEquals("5.00", source.cashWeight(), source.name());
            assertTrue(source.funds().stream().allMatch(fund -> new BigDecimal(fund.weight()).signum() > 0));
            assertTrue(source.funds().size() <= 5);
        }
        var income = source(options, "STRATEGY", "INCOME");
        assertEquals(List.of("010203", "010204", "010205"),
                income.funds().stream().map(ProductDtos.FundWeight::code).toList());
        var growth = source(options, "FOF", "FOF_GROWTH");
        assertEquals(List.of("010201", "010202", "010205"),
                growth.funds().stream().map(ProductDtos.FundWeight::code).toList());
    }

    @Test
    void normalizesNamesAndEnforcesCharacterCount() {
        assertEquals("远山均衡", ProductRules.normalizeName("  远山均衡  "));
        var twenty = "一二三四五六七八九十一二三四五六七八九十";
        assertEquals(20, twenty.codePointCount(0, twenty.length()));
        assertEquals(twenty, ProductRules.normalizeName(twenty));
        var tooShort = assertThrows(ResponseStatusException.class,
                () -> ProductRules.normalizeName("一二三"));
        assertEquals(HttpStatus.BAD_REQUEST, tooShort.getStatusCode());
        var tooLong = assertThrows(ResponseStatusException.class,
                () -> ProductRules.normalizeName(twenty + "多"));
        assertEquals(HttpStatus.BAD_REQUEST, tooLong.getStatusCode());
    }

    @Test
    void onlyDraftAndRejectedAreEditable() {
        assertTrue(ProductRules.isEditable("DRAFT"));
        assertTrue(ProductRules.isEditable("REJECTED"));
        assertFalse(ProductRules.isEditable("PENDING_INITIAL"));
        assertFalse(ProductRules.isEditable("PENDING_FINAL"));
        assertFalse(ProductRules.isEditable("LISTED"));
        assertFalse(ProductRules.isEditable("DELISTED"));
    }

    private static ProductDtos.ImportOption source(ProductDtos.Catalog options, String type, String code) {
        return options.importSources().stream()
                .filter(item -> item.type().equals(type) && item.code().equals(code))
                .findFirst().orElseThrow();
    }
}
