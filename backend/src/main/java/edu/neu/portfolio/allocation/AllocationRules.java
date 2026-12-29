package edu.neu.portfolio.allocation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static edu.neu.portfolio.allocation.AllocationDtos.*;

public final class AllocationRules {
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    private static final BigDecimal TWENTY = new BigDecimal("20.00");

    private AllocationRules() {}

    public static Rules intersect(Rules strategy, Rules feature, int productRisk) {
        var categories = new HashSet<>(strategy.categories());
        categories.retainAll(feature.categories());
        return new Rules(Math.max(strategy.minCount(), feature.minCount()),
                Math.min(strategy.maxCount(), feature.maxCount()),
                max(strategy.minWeight(), feature.minWeight()), min(strategy.maxWeight(), feature.maxWeight()),
                max(strategy.minCash(), feature.minCash()), min(strategy.maxCash(), feature.maxCash()),
                Math.min(productRisk, Math.min(strategy.maxRisk(), feature.maxRisk())),
                Math.min(strategy.maxLockDays(), feature.maxLockDays()), categories.stream().sorted().toList());
    }

    public static boolean eligible(Fund fund, Rules rules) {
        return fund.enabled() && fund.authorized() && fund.admissionReady()
                && fund.riskLevel() >= 1 && fund.riskLevel() <= rules.maxRisk()
                && fund.lockDays() >= 0 && fund.lockDays() <= rules.maxLockDays()
                && rules.categories().contains(fund.category());
    }

    public static Validation validate(List<Allocation> allocations, String note, Rules rules,
                                      List<Fund> pool, boolean submission) {
        var errors = new ArrayList<Problem>();
        var warnings = new ArrayList<Problem>();
        var minWeight = new BigDecimal(rules.minWeight());
        var maxWeight = new BigDecimal(rules.maxWeight());
        var minCash = new BigDecimal(rules.minCash());
        var maxCash = new BigDecimal(rules.maxCash());
        if (rules.minCount() > rules.maxCount() || minWeight.compareTo(maxWeight) > 0
                || minCash.compareTo(maxCash) > 0 || rules.categories().isEmpty()
                || rules.minCount() < 1 || rules.maxCount() < 1 || rules.maxRisk() < 1
                || minWeight.signum() <= 0 || maxWeight.compareTo(HUNDRED) > 0
                || minCash.signum() < 0 || maxCash.compareTo(HUNDRED) > 0
                || !hasFeasibleCount(rules, minWeight, maxWeight, minCash, maxCash)) {
            errors.add(new Problem("RULE_CONFLICT", "rules", "策略与产品模板的配置范围冲突：基金数量 "
                    + rules.minCount() + "–" + rules.maxCount() + " 只、单只比例 "
                    + rules.minWeight() + "%–" + rules.maxWeight() + "%、现金 "
                    + rules.minCash() + "%–" + rules.maxCash() + "% 无法同时满足"));
        }
        Map<String, Fund> funds = pool.stream().collect(Collectors.toMap(Fund::code, Function.identity()));
        Set<String> seen = new HashSet<>();
        var total = BigDecimal.ZERO;
        boolean numeric = true;
        int count = 0;
        for (int i = 0; i < allocations.size(); i++) {
            var row = allocations.get(i);
            String field = "funds[" + i + "]";
            if (row == null) {
                errors.add(new Problem("INVALID_ROW", field, "基金配置行不能为空"));
                numeric = false;
                continue;
            }
            String code = normalizeText(row.code());
            String weight = normalizeText(row.weight());
            if (code.isEmpty() && weight.isEmpty()) continue;
            count++;
            if (code.isEmpty()) errors.add(new Problem("FUND_REQUIRED", field, "请选择基金"));
            else if (!seen.add(code)) errors.add(new Problem("DUPLICATE_FUND", field, "基金 " + code + " 重复"));
            var fund = funds.get(code);
            if (!code.isEmpty() && (fund == null || !eligible(fund, rules))) {
                errors.add(new Problem("INELIGIBLE_FUND", field, "基金 " + code + " 不在当前产品可选范围内"));
            }
            if (!weight.matches("[0-9]{1,3}(\\.[0-9]{1,2})?")) {
                errors.add(new Problem("INVALID_WEIGHT", field, "目标比例须大于 0%、不超过 100%，最多两位小数"));
                numeric = false;
                continue;
            }
            var value = new BigDecimal(weight);
            total = total.add(value);
            if (value.signum() <= 0 || value.compareTo(HUNDRED) > 0) {
                errors.add(new Problem("INVALID_WEIGHT", field, "目标比例须大于 0%、不超过 100%"));
            } else if (value.compareTo(minWeight) < 0 || value.compareTo(maxWeight) > 0) {
                errors.add(new Problem("WEIGHT_RANGE", field,
                        "单只基金比例须在 " + rules.minWeight() + "% 至 " + rules.maxWeight() + "% 之间"));
            }
            if (fund != null && !fund.indexFund() && !fund.category().equals("货币类")
                    && value.compareTo(TWENTY) > 0) {
                warnings.add(new Problem("CONCENTRATION_WARNING", field, "基金 " + code + " 目标比例超过 20%，送审前需补充说明"));
            }
        }
        // A draft can be reset to empty. Submission must meet the full constraints.
        if (count > rules.maxCount() || (submission && count < rules.minCount())) {
            errors.add(new Problem("FUND_COUNT", "funds",
                    "基金数量须在 " + rules.minCount() + " 至 " + rules.maxCount() + " 只之间"));
        }
        var cash = HUNDRED.subtract(total);
        if (numeric) {
            if (total.compareTo(HUNDRED) > 0) errors.add(new Problem("OVER_ALLOCATED", "funds", "基金目标比例合计不得超过 100%"));
            if ((submission || count > 0) && (cash.compareTo(minCash) < 0 || cash.compareTo(maxCash) > 0)) {
                errors.add(new Problem("CASH_RANGE", "cashWeight", "现金比例 " + format(cash)
                        + "% 超出允许范围 " + rules.minCash() + "% 至 " + rules.maxCash() + "%"));
            }
        }
        if (note != null && note.length() > 1000) errors.add(new Problem("NOTE_TOO_LONG", "concentrationNote", "集中度说明不能超过 1000 字"));
        if (submission && !warnings.isEmpty() && normalizeText(note).isEmpty()) {
            errors.add(new Problem("CONCENTRATION_NOTE_REQUIRED", "concentrationNote", "请补充目标比例超过 20% 的集中度说明"));
        }
        return new Validation(errors.isEmpty(), numeric ? format(total) : null, numeric ? format(cash) : null,
                List.copyOf(errors), List.copyOf(warnings));
    }

    public static String format(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    // ECMAScript String.trim's exact whitespace set, including NBSP and BOM.
    // Character.isWhitespace/isBlank/strip alone have different Unicode semantics.
    public static String normalizeText(String value) {
        if (value == null) return "";
        int start = 0, end = value.length();
        while (start < end && whitespace(value.charAt(start))) start++;
        while (end > start && whitespace(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }

    private static boolean whitespace(char c) {
        return (c >= 0x0009 && c <= 0x000d) || c == 0x0020 || c == 0x00a0 || c == 0x1680
                || (c >= 0x2000 && c <= 0x200a) || c == 0x2028 || c == 0x2029
                || c == 0x202f || c == 0x205f || c == 0x3000 || c == 0xfeff;
    }

    private static boolean hasFeasibleCount(Rules rules, BigDecimal minWeight, BigDecimal maxWeight,
                                             BigDecimal minCash, BigDecimal maxCash) {
        // For an integer n, [n*minWeight,n*maxWeight] must overlap
        // [100-maxCash,100-minCash]. Rounded integer bounds cover every allowed n.
        if (minWeight.signum() <= 0 || maxWeight.signum() <= 0) return false;
        var first = HUNDRED.subtract(maxCash).divide(maxWeight, 0, RoundingMode.CEILING)
                .max(BigDecimal.valueOf(rules.minCount()));
        var last = HUNDRED.subtract(minCash).divide(minWeight, 0, RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(rules.maxCount()));
        return first.compareTo(last) <= 0;
    }

    private static String min(String a, String b) { return format(new BigDecimal(a).min(new BigDecimal(b))); }
    private static String max(String a, String b) { return format(new BigDecimal(a).max(new BigDecimal(b))); }
}
