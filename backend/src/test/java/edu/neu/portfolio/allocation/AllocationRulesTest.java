package edu.neu.portfolio.allocation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import static edu.neu.portfolio.allocation.AllocationDtos.*;
import static org.junit.jupiter.api.Assertions.*;

class AllocationRulesTest {
    private final ObjectMapper json = new ObjectMapper();

    @TestFactory
    Stream<DynamicTest> sharedAcceptanceCases() throws Exception {
        var fixture = json.readTree(getClass().getResourceAsStream("/allocation-cases.json"));
        List<Fund> pool = json.convertValue(fixture.path("pool"), new TypeReference<>() {});
        return Stream.of(json.treeToValue(fixture.path("cases"), com.fasterxml.jackson.databind.JsonNode[].class))
                .map(example -> DynamicTest.dynamicTest(example.path("name").asText(), () -> {
                    ObjectNode merged = fixture.path("rules").deepCopy();
                    if (example.has("rules")) merged.setAll((ObjectNode) example.path("rules"));
                    Rules rules = json.treeToValue(merged, Rules.class);
                    List<Allocation> rows = json.convertValue(example.path("funds"), new TypeReference<>() {});
                    var result = AllocationRules.validate(rows, example.path("note").asText(""), rules, pool,
                            example.path("submission").asBoolean(true));
                    List<String> errors = json.convertValue(example.path("errors"), new TypeReference<>() {});
                    List<String> warnings = example.has("warnings")
                            ? json.convertValue(example.path("warnings"), new TypeReference<>() {}) : List.of();
                    assertEquals(errors, result.errors().stream().map(Problem::code).toList());
                    assertEquals(warnings, result.warnings().stream().map(Problem::code).toList());
                    assertEquals(errors.isEmpty(), result.valid());
                    assertEquals(example.path("cash").isNull() ? null : example.path("cash").asText(), result.cashWeight());
                    assertEquals(example.path("total").isNull() ? null : example.path("total").asText(), result.totalWeight());
                }));
    }

    @Test
    void blocksEachUnavailableFundAttribute() {
        var rules = new Rules(1, 5, "0.01", "100.00", "0.00", "100.00", 3, 0, List.of("债券类"));
        for (var fund : List.of(
                new Fund("1", "停用", "债券类", 2, false, false, true, true, 0, "", ""),
                new Fund("1", "未授权", "债券类", 2, false, true, false, true, 0, "", ""),
                new Fund("1", "资料缺失", "债券类", 2, false, true, true, false, 0, "", ""),
                new Fund("1", "锁定期冲突", "债券类", 2, false, true, true, true, 1, "", ""),
                new Fund("1", "风险标识缺失", "债券类", 0, false, true, true, true, 0, "", ""))) {
            assertFalse(AllocationRules.eligible(fund, rules));
        }
    }

    @Test
    void intersectionTakesStricterBoundsAndCategories() {
        var strategy = new Rules(2, 5, "1.00", "60.00", "5.00", "70.00", 4, 10, List.of("权益类", "债券类"));
        var feature = new Rules(1, 4, "2.00", "50.00", "0.00", "30.00", 3, 0, List.of("债券类", "货币类"));
        assertEquals(new Rules(2, 4, "2.00", "50.00", "5.00", "30.00", 2, 0, List.of("债券类")),
                AllocationRules.intersect(strategy, feature, 2));
    }
}
