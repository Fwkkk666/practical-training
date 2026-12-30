package edu.neu.portfolio.allocation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class AllocationDtos {
    private AllocationDtos() {}

    public record Allocation(String code, String weight) {}
    public record Request(@NotNull @Min(1) Integer version,
                          @NotNull @Size(max = 100) List<@NotNull @Valid Allocation> funds,
                          String concentrationNote) {}
    public record Fund(String code, String name, String category, int riskLevel,
                       boolean indexFund, boolean enabled, boolean authorized,
                       boolean admissionReady, int lockDays, String openingArrangement, String riskNotice) {}
    public record Holding(String code, String name, String category, String weight,
                          int lockDays, String openingArrangement, String riskNotice) {}
    public record Rules(int minCount, int maxCount, String minWeight, String maxWeight,
                        String minCash, String maxCash, int maxRisk, int maxLockDays,
                        List<String> categories) {}
    public record Problem(String code, String field, String message) {}
    public record Validation(boolean valid, String totalWeight, String cashWeight,
                             List<Problem> errors, List<Problem> warnings) {}
    public record Configuration(String productId, int version, String status, boolean editable,
                                Rules rules, String cashWeight, List<Holding> funds,
                                String concentrationNote, Validation validation) {}
}
