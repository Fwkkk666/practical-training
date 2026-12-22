package edu.neu.portfolio.orders;

import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 两个演示客户的本地模拟适当性资料。
 *
 * <p>customer1：OTC 已开通、C3、可接受中期、认可货币/固收/权益，用于展示匹配、弱项确认与强不匹配。</p>
 * <p>customer2：OTC 未开通、C5，用于展示 OTC 权限阻断和跨客户记录隔离。</p>
 */
@Component
class MockCustomerProfileGateway implements CustomerProfileGateway {
    private static final Map<String, CustomerProfile> PROFILES = Map.of(
            "customer1", new CustomerProfile(
                    "customer1", true, 3, true, ProductTerm.MEDIUM,
                    Set.of(ProductType.MONEY_MARKET, ProductType.FIXED_INCOME, ProductType.EQUITY),
                    Set.of(), false, false),
            "customer2", new CustomerProfile(
                    "customer2", false, 5, true, ProductTerm.LONG,
                    Set.copyOf(EnumSet.allOf(ProductType.class)),
                    Set.of(), true, true));

    @Override
    public Optional<CustomerProfile> findByUsername(String username) {
        return Optional.ofNullable(PROFILES.get(username));
    }
}
