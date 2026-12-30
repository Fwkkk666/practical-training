package edu.neu.portfolio.orders;

import edu.neu.portfolio.allocation.AllocationDtos.Holding;
import edu.neu.portfolio.product.ProductCatalog.InvestmentHorizon;
import edu.neu.portfolio.review.PublishedProducts;
import java.util.EnumSet;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * 将 #4 的已上架版本查询接入 #6。产品是否可售、版本是否仍有效由 #4 判断。
 */
@Component
class ReviewPublishedProductGateway implements PublishedProductGateway {
    private static final String INVALID_VERSION = "产品已下架或版本已失效，请返回产品详情重新进入";

    private final PublishedProducts published;

    ReviewPublishedProductGateway(PublishedProducts published) {
        this.published = published;
    }

    @Override
    public List<PublishedProduct> listCurrent() {
        return published.list().stream().map(this::map).toList();
    }

    @Override
    public PublishedProduct get(String productId, int version) {
        try {
            return map(published.get(productId, version));
        } catch (ResponseStatusException error) {
            if (error.getStatusCode().value() == 404) {
                throw OrderRuleException.conflict("PRODUCT_VERSION_INVALID", INVALID_VERSION);
            }
            throw error;
        }
    }

    @Override
    public PublishedProduct requireCurrent(String productId, int version) {
        try {
            return map(published.requireCurrent(productId, version));
        } catch (ResponseStatusException error) {
            if (error.getStatusCode().value() == 404) {
                throw OrderRuleException.conflict("PRODUCT_VERSION_INVALID", INVALID_VERSION);
            }
            throw error;
        }
    }

    private PublishedProduct map(PublishedProducts.Product product) {
        return new PublishedProduct(
                product.productId(), product.code(), product.name(), product.version(),
                risk(product.riskLevel()),
                term(product.investmentHorizon()),
                types(product.funds()),
                restrictedFunds(product.funds()),
                product.dualRecordingRequired(),
                product.caRequired());
    }

    private int risk(String value) {
        if (value != null && value.matches("R[1-5]")) {
            return value.charAt(1) - '0';
        }
        throw OrderRuleException.conflict("SUITABILITY_BLOCKED", "产品风险等级资料缺失或无效，暂不能签约");
    }

    private ProductTerm term(InvestmentHorizon horizon) {
        if (horizon == null) {
            return null;
        }
        return switch (horizon) {
            case SHORT -> ProductTerm.SHORT;
            case MEDIUM -> ProductTerm.MEDIUM;
            case LONG -> ProductTerm.LONG;
        };
    }

    private List<ProductType> types(List<Holding> funds) {
        var result = EnumSet.noneOf(ProductType.class);
        for (var fund : funds) {
            result.add(type(fund.category()));
        }
        return List.copyOf(result);
    }

    private ProductType type(String category) {
        if (category == null) {
            return ProductType.OTHER;
        }
        if (category.contains("货币")) {
            return ProductType.MONEY_MARKET;
        }
        if (category.contains("债券") || category.contains("固收")) {
            return ProductType.FIXED_INCOME;
        }
        if (category.contains("权益") || category.contains("股票")) {
            return ProductType.EQUITY;
        }
        if (category.contains("衍生") || category.contains("商品")) {
            return ProductType.DERIVATIVE;
        }
        return ProductType.OTHER;
    }

    private List<RestrictedFund> restrictedFunds(List<Holding> funds) {
        return funds.stream()
                .filter(fund -> fund.lockDays() > 0 || !fund.openingArrangement().isBlank())
                .map(fund -> new RestrictedFund(fund.code(), fund.name()))
                .toList();
    }
}
