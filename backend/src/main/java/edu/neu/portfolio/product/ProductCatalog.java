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
    record FundWeight(String code, BigDecimal weight) {}

    record Strategy(String code, String name, String riskLevel,
                    String featureCode, List<FundWeight> weights) {}

    public enum InvestmentHorizon { SHORT, MEDIUM, LONG }

    public record Feature(String code, String name, InvestmentHorizon investmentHorizon,
                          boolean dualRecordingRequired, boolean caRequired) {}

    record ImportSource(String type, String code, String name,
                        String strategyCode) {}

    record Snapshot(String cashWeight, List<ProductDtos.FundWeight> funds) {}

    static final List<Feature> FEATURES = List.of(
            new Feature("STABLE", "稳健配置模板", InvestmentHorizon.SHORT, false, false),
            new Feature("BALANCED", "均衡配置模板", InvestmentHorizon.MEDIUM, false, true),
            new Feature("AGGRESSIVE", "进取配置模板", InvestmentHorizon.LONG, true, true));

    static final List<Strategy> STRATEGIES = List.of(
            new Strategy("BALANCED", "远山均衡策略", "R3", "BALANCED", List.of(
                    weight("010201", 25), weight("010202", 15), weight("010203", 30),
                    weight("010204", 15), weight("010205", 10))),
            new Strategy("INCOME", "清泉短债策略", "R2", "STABLE", List.of(
                    weight("010203", 50), weight("010204", 20), weight("010205", 25))),
            new Strategy("DIVIDEND", "长风红利策略", "R3", "BALANCED", List.of(
                    weight("010201", 10), weight("010202", 35), weight("010203", 25),
                    weight("010204", 15), weight("010205", 10))),
            new Strategy("YUNFAN", "云帆权益策略", "R5", "AGGRESSIVE", List.of(
                    weight("010201", 60), weight("010202", 30), weight("010205", 5))));

    private static FundWeight weight(String code, int percent) {
        return new FundWeight(code, BigDecimal.valueOf(percent).setScale(2));
    }

    private final Map<String, Feature> features = index(FEATURES, Feature::code);
    private final Map<String, Strategy> strategies = index(STRATEGIES, Strategy::code);
    private final Map<String, ImportSource> sources = new LinkedHashMap<>();

    ProductCatalog() {
        for (var strategy : STRATEGIES) {
            add(new ImportSource("STRATEGY", strategy.code(), strategy.name(), strategy.code()));
        }
        add(new ImportSource("FOF", "FOF_DIVIDEND", "长风红利FOF", "DIVIDEND"));
        add(new ImportSource("FOF", "FOF_GROWTH", "云帆权益FOF", "YUNFAN"));
        verifySamples();
    }

    private void add(ImportSource source) {
        var key = source.type() + ":" + source.code();
        if (sources.put(key, source) != null) throw new IllegalStateException("Duplicate import source " + key);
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
        for (var source : sources.values()) {
            if (!List.of("STRATEGY", "FOF").contains(source.type())) {
                throw new IllegalStateException("Unknown import source type " + source.type());
            }
            if (!strategies.containsKey(source.strategyCode())) {
                throw new IllegalStateException("Unknown source strategy " + source.code());
            }
            verifyName(source.name(), source.code());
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
            if (item.code().isBlank()) throw new IllegalStateException("Unknown fund " + item.code());
            if (!seen.add(item.code())) throw new IllegalStateException("Duplicate fund " + item.code());
            if (item.weight() == null || item.weight().signum() <= 0 || item.weight().scale() > 2
                    || item.weight().compareTo(ProductRules.HUNDRED) > 0) {
                throw new IllegalStateException("Invalid weight for " + item.code());
            }
            total = total.add(item.weight());
            if (item.weight().signum() > 0) positive++;
        }
        if (positive == 0) throw new IllegalStateException("Sample holds no funds");
        if (total.compareTo(ProductRules.HUNDRED) > 0) throw new IllegalStateException("Sample weights exceed 100%");
    }

    ProductDtos.Catalog options(List<ProductDtos.FundOption> fundOptions) {
        var funds = index(fundOptions, ProductDtos.FundOption::code);
        var strategyOptions = STRATEGIES.stream()
                .map(strategy -> new ProductDtos.StrategyOption(strategy.code(), strategy.name(),
                        strategy.riskLevel(), strategy.featureCode(), featureName(strategy.featureCode())))
                .toList();
        var featureOptions = FEATURES.stream()
                .map(feature -> new ProductDtos.FeatureOption(feature.code(), feature.name(),
                        feature.investmentHorizon(), feature.dualRecordingRequired(), feature.caRequired()))
                .toList();
        var importOptions = new ArrayList<ProductDtos.ImportOption>();
        for (var source : sources.values()) {
            var strategy = strategies.get(source.strategyCode());
            if (strategy.weights().stream().anyMatch(item -> !funds.containsKey(item.code()))) continue;
            var snapshot = snapshot(strategy, funds);
            importOptions.add(new ProductDtos.ImportOption(source.type(), source.code(), source.name(),
                    strategy.riskLevel(), strategy.code(), strategy.name(),
                    strategy.featureCode(), featureName(strategy.featureCode()),
                    snapshot.cashWeight(), snapshot.funds()));
        }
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

    Snapshot resolve(Strategy strategy, List<ProductDtos.FundOption> pool) {
        return snapshot(strategy, index(pool, ProductDtos.FundOption::code));
    }

    private Snapshot snapshot(Strategy strategy, Map<String, ProductDtos.FundOption> funds) {
        var total = BigDecimal.ZERO;
        var rows = new ArrayList<ProductDtos.FundWeight>();
        for (var item : strategy.weights()) {
            total = total.add(item.weight());
            var fund = funds.get(item.code());
            if (fund == null) throw ProductRules.badRequest("基金 " + item.code() + " 已停用或资料不完整，请刷新样例");
            rows.add(new ProductDtos.FundWeight(fund.code(), fund.name(), fund.category(),
                    ProductRules.formatWeight(item.weight())));
        }
        return new Snapshot(ProductRules.formatWeight(ProductRules.cashWeight(total)), List.copyOf(rows));
    }
}
