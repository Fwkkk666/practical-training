package edu.neu.portfolio.product;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class ProductRules {
    static final List<String> RISK_LEVELS = List.of("R1", "R2", "R3", "R4", "R5");
    static final Set<String> EDITABLE_STATUSES = Set.of("DRAFT", "REJECTED");
    static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private ProductRules() {}

    static String normalizeName(String raw) {
        if (raw == null) throw badRequest("产品名称不能为空");
        var trimmed = raw.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length < 4 || length > 20) throw badRequest("产品名称需为 4 到 20 个字符");
        return trimmed;
    }

    static String normalizeRiskLevel(String raw) {
        var value = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (!RISK_LEVELS.contains(value)) throw badRequest("风险等级无效");
        return value;
    }

    static boolean isEditable(String status) {
        return EDITABLE_STATUSES.contains(status);
    }

    static BigDecimal cashWeight(BigDecimal fundWeightTotal) {
        return HUNDRED.subtract(fundWeightTotal).setScale(2, RoundingMode.UNNECESSARY);
    }

    static String formatWeight(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "产品不存在");
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
