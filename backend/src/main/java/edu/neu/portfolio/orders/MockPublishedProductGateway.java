package edu.neu.portfolio.orders;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 本地模拟的“当前已上架且可展示”产品目录。
 *
 * <p>联调 #4 后由已上架版本查询替代；联调 #5 后由产品详情传递 productId + versionId。</p>
 */
@Component
class MockPublishedProductGateway implements PublishedProductGateway {
    private static final List<PublishedProduct> PRODUCTS = List.of(
            new PublishedProduct("P1001", "v1", "稳健债券组合", 2, ProductTerm.MEDIUM,
                    List.of(ProductType.FIXED_INCOME), List.of(), false, false),
            new PublishedProduct("P1002", "v1", "均衡成长组合", 3, ProductTerm.LONG,
                    List.of(ProductType.EQUITY, ProductType.FIXED_INCOME), List.of(), false, false),
            new PublishedProduct("P1003", "v1", "进取权益组合", 4, ProductTerm.LONG,
                    List.of(ProductType.EQUITY), List.of(), false, false),
            new PublishedProduct("P1004", "v1", "现金管理组合", 1, ProductTerm.SHORT,
                    List.of(ProductType.MONEY_MARKET), List.of(), false, false),
            new PublishedProduct("P1005", "v1", "封闭增强组合", 2, ProductTerm.MEDIUM,
                    List.of(ProductType.FIXED_INCOME, ProductType.EQUITY),
                    List.of(new RestrictedFund("F90001", "安享定开债券基金")), false, false),
            new PublishedProduct("P1006", "v1", "量化对冲组合", 2, ProductTerm.MEDIUM,
                    List.of(ProductType.DERIVATIVE, ProductType.EQUITY), List.of(), false, false));

    private static final Map<String, PublishedProduct> BY_ID = PRODUCTS.stream()
            .collect(Collectors.toUnmodifiableMap(PublishedProduct::productId, product -> product));

    @Override
    public List<PublishedProduct> listCurrent() {
        return PRODUCTS;
    }

    @Override
    public Optional<PublishedProduct> findCurrent(String productId) {
        return Optional.ofNullable(BY_ID.get(productId));
    }
}
