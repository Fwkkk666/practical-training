package edu.neu.portfolio.product;

import edu.neu.portfolio.identity.CurrentUser;
import edu.neu.portfolio.allocation.PortfolioService;
import edu.neu.portfolio.allocation.AllocationDtos.Allocation;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ProductService {
    private final ProductRepository products;
    private final ProductCatalog catalog;
    private final PortfolioService portfolios;

    ProductService(ProductRepository products, ProductCatalog catalog, PortfolioService portfolios) {
        this.products = products;
        this.catalog = catalog;
        this.portfolios = portfolios;
    }

    @Transactional(readOnly = true)
    ProductDtos.Catalog options() {
        return catalog.options(products.availableFunds(false));
    }

    @Transactional(readOnly = true)
    List<ProductDtos.ProductSummary> list(CurrentUser user) {
        return products.findOwned(user.id()).stream().map(this::summary).toList();
    }

    @Transactional(readOnly = true)
    ProductDtos.ProductDetail get(String id, CurrentUser user) {
        var row = products.findOwned(id, user.id()).orElseThrow(ProductRules::notFound);
        return detail(row);
    }

    @Transactional
    ProductDtos.ProductDetail create(ProductDtos.CreateRequest request, CurrentUser user) {
        var name = ProductRules.normalizeName(request.name());
        var riskLevel = ProductRules.normalizeRiskLevel(request.riskLevel());
        var strategyCode = normalizeCode(request.strategyCode());
        var featureCode = normalizeCode(request.featureCode());
        catalog.strategy(strategyCode).orElseThrow(() -> ProductRules.badRequest("策略不存在"));
        catalog.feature(featureCode).orElseThrow(() -> ProductRules.badRequest("产品特征模板不存在"));
        var now = now();
        var row = new ProductRepository.ProductRow(UUID.randomUUID().toString(), newProductCode(),
                user.id(), name, riskLevel, strategyCode, featureCode, "DRAFT", 1,
                null, null, now, now);
        products.insert(row);
        portfolios.initializeConfiguration(row.id(), List.of());
        return detail(row);
    }

    @Transactional
    ProductDtos.ProductDetail update(String id, ProductDtos.UpdateRequest request, CurrentUser user) {
        var current = products.findOwned(id, user.id()).orElseThrow(ProductRules::notFound);
        if (!ProductRules.isEditable(current.status()) || current.version() != request.version()) {
            throw ProductRules.conflict("产品已变更或当前状态不可编辑，请重新加载最新版本");
        }
        var name = ProductRules.normalizeName(request.name());
        var riskLevel = ProductRules.normalizeRiskLevel(request.riskLevel());
        var strategyCode = normalizeCode(request.strategyCode());
        var featureCode = normalizeCode(request.featureCode());
        catalog.strategy(strategyCode).orElseThrow(() -> ProductRules.badRequest("策略不存在"));
        catalog.feature(featureCode).orElseThrow(() -> ProductRules.badRequest("产品特征模板不存在"));
        int changed = products.updateDraft(id, user.id(), name, riskLevel, strategyCode, featureCode,
                request.version(), now());
        if (changed != 1) throw ProductRules.conflict("产品已变更，请重新加载最新版本");
        return detail(products.findOwned(id, user.id()).orElseThrow(ProductRules::notFound));
    }

    @Transactional
    ProductDtos.ProductDetail importSource(ProductDtos.ImportRequest request, CurrentUser user) {
        var type = request.sourceType().strip().toUpperCase(Locale.ROOT);
        var code = request.sourceCode().strip().toUpperCase(Locale.ROOT);
        var source = catalog.source(type, code)
                .orElseThrow(() -> ProductRules.badRequest("导入样例不存在"));
        var strategy = catalog.strategy(source.strategyCode())
                .orElseThrow(() -> new IllegalStateException("Sample strategy is missing"));
        var name = ProductRules.normalizeName(source.name());
        var now = now();
        var row = new ProductRepository.ProductRow(UUID.randomUUID().toString(), newProductCode(),
                user.id(), name, strategy.riskLevel(), strategy.code(), strategy.featureCode(),
                "DRAFT", 1, source.type(), source.code(), now, now);
        products.insert(row);
        var snapshot = catalog.resolve(strategy, products.availableFunds(true));
        portfolios.initializeConfiguration(row.id(), snapshot.funds().stream()
                .map(fund -> new Allocation(fund.code(), fund.weight())).toList());
        return detail(row);
    }

    private ProductDtos.ProductSummary summary(ProductRepository.ProductRow row) {
        return new ProductDtos.ProductSummary(row.id(), row.code(), row.name(), row.riskLevel(),
                row.strategyCode(), catalog.strategyName(row.strategyCode()),
                row.featureCode(), catalog.featureName(row.featureCode()),
                row.status(), row.version(), row.importSourceType(), row.importSourceCode(),
                row.createdAt().toString(), row.updatedAt().toString());
    }

    private ProductDtos.ProductDetail detail(ProductRepository.ProductRow row) {
        var config = products.findConfig(row.id());
        var funds = config.funds().stream()
                .map(fund -> new ProductDtos.FundWeight(fund.code(), fund.name(), fund.category(),
                        ProductRules.formatWeight(fund.weight())))
                .toList();
        return new ProductDtos.ProductDetail(row.id(), row.code(), row.name(), row.riskLevel(),
                row.strategyCode(), catalog.strategyName(row.strategyCode()),
                row.featureCode(), catalog.featureName(row.featureCode()),
                row.status(), row.version(), row.importSourceType(), row.importSourceCode(),
                row.createdAt().toString(), row.updatedAt().toString(),
                ProductRules.formatWeight(config.cashWeight()), funds);
    }

    private static String normalizeCode(String raw) {
        var value = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) throw ProductRules.badRequest("编码不能为空");
        return value;
    }

    private static String newProductCode() {
        return "CP" + UUID.randomUUID().toString().replace("-", "").substring(0, 10)
                .toUpperCase(Locale.ROOT);
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
