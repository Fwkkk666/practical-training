package edu.neu.portfolio.product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
public class ProductCatalog {
    record Fund(String code, String name, String category) {}

    record FundWeight(String code, BigDecimal weight) {}

    record Strategy(String code, String name, String riskLevel,
                    String featureCode, List<FundWeight> weights) {}

    public enum InvestmentHorizon { SHORT, MEDIUM, LONG }

    public record Feature(String code, String name, InvestmentHorizon investmentHorizon,
                          boolean dualRecordingRequired, boolean caRequired) {}

    record ImportSource(String type, String code, String name,
                        String strategyCode, List<FundWeight> weights) {}

    record Snapshot(String cashWeight, List<ProductDtos.FundWeight> funds) {}

    static final List<Fund> FUNDS = List.of(
            new Fund("010201", "远山宽基指数", "权益类"),
            new Fund("010202", "星河红利指数", "权益类"),
            new Fund("010203", "澄海利率债指数", "债券类"),
            new Fund("010204", "云帆短债", "债券类"),
            new Fund("010205", "朝露货币", "货币类"));

    // Training templates. Suitability requirements are independent of risk scores and individual fund lockups.
    static final List<Feature> FEATURES = List.of(
            new Feature("STABLE", "稳健配置模板", InvestmentHorizon.SHORT, false, false),
            new Feature("BALANCED", "均衡配置模板", InvestmentHorizon.MEDIUM, false, true),
            new Feature("AGGRESSIVE", "进取配置模板", InvestmentHorizon.LONG, true, true));

    static final List<Strategy> STRATEGIES = List.of(
            new Strategy("BALANCED", "远山均衡策略", "R3", "BALANCED", weights(25, 15, 30, 15, 10)),
            new Strategy("INCOME", "清泉短债策略", "R2", "STABLE", weights(0, 0, 50, 20, 25)),
            new Strategy("DIVIDEND", "长风红利策略", "R3", "BALANCED", weights(10, 35, 25, 15, 10)),
            new Strategy("YUNFAN", "云帆权益策略", "R5", "AGGRESSIVE", weights(60, 30, 0, 0, 5)));

    static final List<ImportSource> IMPORT_SOURCES = List.of(
            new ImportSource("STRATEGY", "BALANCED", "远山均衡策略", "BALANCED",
                    weights(25, 15, 30, 15, 10)),
            new ImportSource("STRATEGY", "INCOME", "清泉短债策略", "INCOME",
                    weights(0, 0, 50, 20, 25)),
            new ImportSource("STRATEGY", "DIVIDEND", "长风红利策略", "DIVIDEND",
                    weights(10, 35, 25, 15, 10)),
            new ImportSource("STRATEGY", "YUNFAN", "云帆权益策略", "YUNFAN",
                    weights(60, 30, 0, 0, 5)),
            new ImportSource("FOF", "FOF_DIVIDEND", "长风红利FOF", "DIVIDEND",
                    weights(10, 35, 25, 15, 10)),
            new ImportSource("FOF", "FOF_GROWTH", "云帆权益FOF", "YUNFAN",
                    weights(60, 30, 0, 0, 5)));

    private final Map<String, Fund> funds = index(FUNDS, Fund::code);
    private final Map<String, Feature> features = index(FEATURES, Feature::code);
    private final Map<String, Strategy> strategies = index(STRATEGIES, Strategy::code);
    private final Map<String, ImportSource> sources = new LinkedHashMap<>();

    ProductCatalog() {
        for (var source : IMPORT_SOURCES) {
            var key = source.type() + ":" + source.code();
            if (sources.put(key, source) != null) throw new IllegalStateException("Duplicate import source " + key);
        }
        verifySamples();
    }

    static List<FundWeight> weights(int... values) {
        if (values.length != FUNDS.size()) throw new IllegalArgumentException("Fund weight count mismatch");
        var result = new ArrayList<FundWeight>(values.length);
        for (int index = 0; index < values.length; index++) {
            result.add(new FundWeight(FUNDS.get(index).code(),
                    BigDecimal.valueOf(values[index]).setScale(2)));
        }
        return List.copyOf(result);
    }

    private static <T> Map<String, T> index(List<T> values, Function<T, String> key) {
        var result = new LinkedHashMap<String, T>();
        for (var value : values) {
            if (result.put(key.apply(value), value) != null) {
                throw new IllegalStateException("Duplicate sample code " + key.apply(value));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private void verifySamples() {
        for (var fund : FUNDS) {
            if (fund.name().isBlank() || fund.category().isBlank()) {
                throw new IllegalStateException("Incomplete fund sample " + fund.code());
            }
        }
        for (var feature : FEATURES) {
            if (feature.name().isBlank() || feature.investmentHorizon() == null) {
                throw new IllegalStateException("Incomplete feature sample " + feature.code());
            }
        }
        for (var strategy : STRATEGIES) {
            if (!ProductRules.RISK_LEVELS.contains(strategy.riskLevel())) {
                throw new IllegalStateException("Invalid strategy risk level " + strategy.code());
            }
            if (!features.containsKey(strategy.featureCode())) {
                throw new IllegalStateException("Unknown strategy feature " + strategy.code());
            }
            verifyName(strategy.name(), strategy.code());
            verifyWeights(strategy.weights());
        }
        for (var source : IMPORT_SOURCES) {
            if (!List.of("STRATEGY", "FOF").contains(source.type())) {
                throw new IllegalStateException("Unknown import source type " + source.type());
            }
            if (!strategies.containsKey(source.strategyCode())) {
                throw new IllegalStateException("Unknown source strategy " + source.code());
            }
            verifyName(source.name(), source.code());
            verifyWeights(source.weights());
        }
    }

    private static void verifyName(String name, String code) {
        try {
            ProductRules.normalizeName(name);
        } catch (RuntimeException rejected) {
            throw new IllegalStateException("Invalid sample product name for " + code, rejected);
        }
    }

    private void verifyWeights(List<FundWeight> values) {
        var seen = new HashSet<String>();
        var total = BigDecimal.ZERO;
        var positive = 0;
        for (var item : values) {
            if (!funds.containsKey(item.code())) throw new IllegalStateException("Unknown fund " + item.code());
            if (!seen.add(item.code())) throw new IllegalStateException("Duplicate fund " + item.code());
            if (item.weight() == null || item.weight().signum() < 0 || item.weight().scale() > 2
                    || item.weight().compareTo(ProductRules.HUNDRED) > 0) {
                throw new IllegalStateException("Invalid weight for " + item.code());
            }
            total = total.add(item.weight());
            if (item.weight().signum() > 0) positive++;
        }
        if (positive == 0) throw new IllegalStateException("Sample holds no funds");
        if (total.compareTo(ProductRules.HUNDRED) > 0) throw new IllegalStateException("Sample weights exceed 100%");
    }

    ProductDtos.Catalog options() {
        var fundOptions = FUNDS.stream()
                .map(fund -> new ProductDtos.FundOption(fund.code(), fund.name(), fund.category()))
                .toList();
        var strategyOptions = STRATEGIES.stream()
                .map(strategy -> new ProductDtos.StrategyOption(strategy.code(), strategy.name(),
                        strategy.riskLevel(), strategy.featureCode(), featureName(strategy.featureCode())))
                .toList();
        var featureOptions = FEATURES.stream()
                .map(feature -> new ProductDtos.FeatureOption(feature.code(), feature.name(),
                        feature.investmentHorizon(), feature.dualRecordingRequired(), feature.caRequired()))
                .toList();
        var importOptions = IMPORT_SOURCES.stream().map(source -> {
            var strategy = strategies.get(source.strategyCode());
            var snapshot = snapshot(source);
            return new ProductDtos.ImportOption(source.type(), source.code(), source.name(),
                    strategy.riskLevel(), strategy.code(), strategy.name(),
                    strategy.featureCode(), featureName(strategy.featureCode()),
                    snapshot.cashWeight(), snapshot.funds());
        }).toList();
        return new ProductDtos.Catalog(fundOptions, strategyOptions, featureOptions, importOptions);
    }

    Optional<Strategy> strategy(String code) {
        return Optional.ofNullable(strategies.get(code));
    }

    public Optional<Feature> feature(String code) {
        return Optional.ofNullable(features.get(code));
    }

    Optional<ImportSource> source(String type, String code) {
        return Optional.ofNullable(sources.get(type + ":" + code));
    }

    public String strategyName(String code) {
        return Optional.ofNullable(strategies.get(code)).map(Strategy::name).orElse(code);
    }

    public String featureName(String code) {
        return Optional.ofNullable(features.get(code)).map(Feature::name).orElse(code);
    }

    String riskLevel(ImportSource source) {
        return strategies.get(source.strategyCode()).riskLevel();
    }

    Snapshot snapshot(ImportSource source) {
        return snapshot(source.weights());
    }

    private Snapshot snapshot(List<FundWeight> values) {
        var total = BigDecimal.ZERO;
        var rows = new ArrayList<ProductDtos.FundWeight>();
        for (var item : values) {
            total = total.add(item.weight());
            if (item.weight().signum() == 0) continue;
            var fund = funds.get(item.code());
            rows.add(new ProductDtos.FundWeight(fund.code(), fund.name(), fund.category(),
                    ProductRules.formatWeight(item.weight())));
        }
        return new Snapshot(ProductRules.formatWeight(ProductRules.cashWeight(total)), List.copyOf(rows));
    }
}
