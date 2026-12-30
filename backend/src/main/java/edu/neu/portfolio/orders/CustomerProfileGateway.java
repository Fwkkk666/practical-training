package edu.neu.portfolio.orders;

import java.util.Optional;

/**
 * 客户 OTC 权限与适当性资料。当前使用本地模拟数据，后续可替换为账户系统数据。
 */
interface CustomerProfileGateway {
    Optional<CustomerProfile> findByUsername(String username);
}
