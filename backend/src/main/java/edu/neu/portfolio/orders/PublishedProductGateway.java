package edu.neu.portfolio.orders;

import java.util.List;
/**
 * 当前可签约版本的产品来源。
 *
 * <p>get 用于预检；requireCurrent 必须在订单写事务内调用，以复用 #4 对已上架版本的共享锁。</p>
 */
interface PublishedProductGateway {
    List<PublishedProduct> listCurrent();

    PublishedProduct get(String productId, int version);

    PublishedProduct requireCurrent(String productId, int version);
}
