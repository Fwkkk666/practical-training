package edu.neu.portfolio.product;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

final class ProductDtos {
    private ProductDtos() {}

    record FundOption(String code, String name, String category) {}

    record FundWeight(String code, String name, String category, String weight) {}

    record StrategyOption(String code, String name, String riskLevel,
                          String featureCode, String featureName) {}

    record FeatureOption(String code, String name, ProductCatalog.InvestmentHorizon investmentHorizon,
                         boolean dualRecordingRequired, boolean caRequired) {}

    record ImportOption(String type, String code, String name, String riskLevel,
                        String strategyCode, String strategyName,
                        String featureCode, String featureName,
                        String cashWeight, List<FundWeight> funds) {}

    record Catalog(List<FundOption> funds, List<StrategyOption> strategies,
                   List<FeatureOption> features, List<ImportOption> importSources) {}

    record ProductSummary(String id, String code, String name, String riskLevel,
                          String strategyCode, String strategyName,
                          String featureCode, String featureName,
                          String status, int version,
                          String importSourceType, String importSourceCode,
                          String createdAt, String updatedAt) {}

    record ProductDetail(String id, String code, String name, String riskLevel,
                         String strategyCode, String strategyName,
                         String featureCode, String featureName,
                         String status, int version,
                         String importSourceType, String importSourceCode,
                         String createdAt, String updatedAt,
                         String cashWeight, List<FundWeight> funds) {}

    record CreateRequest(@NotBlank @Size(max = 100) String name,
                         @NotBlank @Size(max = 8) String riskLevel,
                         @NotBlank @Size(max = 40) String strategyCode,
                         @NotBlank @Size(max = 40) String featureCode) {}

    record UpdateRequest(@NotBlank @Size(max = 100) String name,
                         @NotBlank @Size(max = 8) String riskLevel,
                         @NotBlank @Size(max = 40) String strategyCode,
                         @NotBlank @Size(max = 40) String featureCode,
                         @NotNull @Min(1) Integer version) {}

    record ImportRequest(@NotBlank @Size(max = 16) String sourceType,
                         @NotBlank @Size(max = 40) String sourceCode) {}
}
