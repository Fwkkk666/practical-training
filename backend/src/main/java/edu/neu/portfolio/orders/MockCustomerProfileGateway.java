package edu.neu.portfolio.orders;

import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 两个演示客户的本地模拟适当性资料。
 *
 * <p>customer1：OTC 已开通、C3，用于展示风险匹配与强不匹配。</p>
 * <p>customer2：OTC 未开通、C5，用于展示 OTC 权限阻断和跨客户记录隔离。</p>
 */
@Component
class MockCustomerProfileGateway implements CustomerProfileGateway {
    private static final Map<String, CustomerProfile> PROFILES = Map.of(
            "customer1", new CustomerProfile("customer1", true, 3, true),
            "customer2", new CustomerProfile("customer2", false, 5, true));

    @Override
    public Optional<CustomerProfile> findByUsername(String username) {
        return Optional.ofNullable(PROFILES.get(username));
    }
}
