package edu.neu.portfolio.orders;

import java.util.List;
import java.util.Optional;

/**
 * 当前可签约版本的产品来源。联调 #4 时用其“已上架版本查询”替换本地模拟实现。
 */
interface PublishedProductGateway {
    List<PublishedProduct> listCurrent();

    Optional<PublishedProduct> findCurrent(String productId);
}
