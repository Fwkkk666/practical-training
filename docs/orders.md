# #6 客户适当性检查与模拟签约

本模块当前实现在 `frontend/src/features/orders` 与 `backend/src/main/java/edu/neu/portfolio/orders`。
页面入口为 `/orders`，API 前缀为 `/api/orders`，权限为 `CUSTOMER` 的 `order:self`，与
[模块联调约定](integration.md) 保持一致。登录、会话、CSRF 和统一响应沿用 #1。

## 当前范围

已实现：

- 本地模拟的 OTC 权限、客户风险等级和产品当前版本目录。
- 组合整体适当性检查：风险等级为强项；投资期限、投资品种为弱项。
- 风险资料失效、OTC 未开通、风险等级不匹配时阻断。
- 风险匹配但期限/品种存在差异时，要求签署《不适当警示及投资确认书》。
- 全部匹配时，要求确认《适当性匹配意见及投资者确认书》。
- 含封闭/定开基金时校验期限相容，并要求针对相关标的的特别确认；模板要求双录/CA 时未完成则阻断。
- 提交时服务端重新检查当前版本、客户资格和确认书，不信任前端检查结果。
- 幂等提交：同一客户使用同一 `idempotencyKey` 重试返回同一条记录；同一产品当前版本只接受一条有效签约记录。
- 查询当前登录客户自己的记录，按客户 ID 过滤。
- 提交成功后生成模拟后台回执，不接真实开户、电子签名、资金或交易。

暂未实现（等待任务边界或 #4/#5 联调确认）：

- 真实金额、首次起购额和每日累计转入额校验。
- 持有期持续适当性检查。
- 追加转入、调仓等已签约后的业务流程。
- 双录/CA 的模拟完成入口；当前只需在本地模拟客户资料中标记完成状态。
- 真实产品数据；当前使用本地模拟产品目录作为过渡。

## 本地模拟数据

演示客户（口令与 #1 一致，均为 `PortfolioDemo26!`）：

| 账号 | OTC 权限 | 风险等级 | 可接受最长期限 | 认可的品种 | 双录/CA |
| --- | --- | --- | --- | --- | --- |
| `customer1` | 已开通 | C3 | 中期 | 货币市场、固定收益、权益 | 未完成/未完成 |
| `customer2` | 未开通 | C5 | 长期 | 全部 | 已完成/已完成 |

模拟产品（均只有一个当前版本 `v1`）：

| 产品 ID | 名称 | 风险 | 期限 | 品种 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `P1001` | 稳健债券组合 | R2 | 中期 | 固定收益 | customer1 全部匹配 |
| `P1002` | 均衡成长组合 | R3 | 长期 | 权益、固定收益 | customer1 风险匹配、期限弱项差异 |
| `P1003` | 进取权益组合 | R4 | 长期 | 权益 | customer1 风险等级强不匹配 |
| `P1004` | 现金管理组合 | R1 | 短期 | 货币市场 | customer1 全部匹配 |
| `P1005` | 封闭增强组合 | R2 | 中期 | 固定收益、权益 | 含定开基金 `F90001`，需特别确认 |
| `P1006` | 量化对冲组合 | R2 | 中期 | 衍生品、权益 | customer1 品种弱项差异 |

这些数据由 `MockPublishedProductGateway`、`MockCustomerProfileGateway` 提供，不写入业务表。

## API

所有响应沿用 #1 的统一格式：

```json
{"code":"OK","message":"成功","data":{},"requestId":"..."}
```

写请求需要携带 `GET /api/auth/csrf` 返回的请求头和令牌；前端统一使用 `writeApi`。

### `GET /api/orders/products`

返回本地模拟的当前可签约产品目录。联调 #4/#5 后，正式产品目录来自产品专区，本接口仅作过渡。

### `GET /api/orders/suitability-checks?productId=P1001&versionId=v1`

返回适当性预检结果，不写记录。产品不存在、当前版本不一致时返回 `409 PRODUCT_VERSION_INVALID`。

```json
{
  "productId": "P1001",
  "versionId": "v1",
  "productName": "稳健债券组合",
  "customerRiskLevel": "C3",
  "productRiskLevel": "R2",
  "otcEnabled": true,
  "riskProfileValid": true,
  "riskMatched": true,
  "termMatched": true,
  "typesMatched": true,
  "differences": [],
  "blockingReasons": [],
  "requiredConfirmations": [
    {"code": "MATCH_CONFIRMATION", "title": "适当性匹配意见及投资者确认书", "content": "..."}
  ],
  "eligible": true,
  "suitabilityResult": "MATCH"
}
```

`eligible=false` 表示被 OTC、风险等级、双录/CA 等强条件阻断；`WARNING` 表示风险匹配但期限/品种有差异。
前端展示 `differences`、`blockingReasons` 和必读确认书。

### `POST /api/orders`

```json
{
  "productId": "P1001",
  "versionId": "v1",
  "idempotencyKey": "客户端每次新申请生成的 UUID",
  "confirmedCodes": ["MATCH_CONFIRMATION"]
}
```

成功时返回模拟签约记录：

```json
{
  "id": "...",
  "productId": "P1001",
  "versionId": "v1",
  "productName": "稳健债券组合",
  "status": "ACCEPTED",
  "suitabilityResult": "MATCH",
  "receiptCode": "SIM-XXXXXXXXXXXX",
  "receiptMessage": "模拟后台已受理本次签约订购申请",
  "createdAt": "2026-12-22T12:00:00Z",
  "confirmations": [
    {"code": "MATCH_CONFIRMATION", "title": "适当性匹配意见及投资者确认书", "agreedAt": "..."}
  ]
}
```

### `GET /api/orders`

返回当前登录客户的签约记录，按时间倒序。不会返回其他客户记录。

### `GET /api/orders/{id}`

返回当前登录客户自己的记录；不存在或属于其他客户均返回 `404 NOT_FOUND`。

### 业务错误码

| HTTP | code | 说明 |
| --- | --- | --- |
| 409 | `PRODUCT_VERSION_INVALID` | 产品已下架或传入版本不是当前版本 |
| 409 | `SUITABILITY_BLOCKED` | OTC、风险等级、双录/CA、封闭基金期限等强条件不满足 |
| 409 | `CONFIRMATION_REQUIRED` | 未确认全部必读确认书 |
| 409 | `DUPLICATE_SIGN_ORDER` | 同一客户对同一产品当前版本已有签约记录 |
| 409 | `IDEMPOTENCY_KEY_REUSED` | 幂等键被用于其他产品或版本 |
| 409 | `CUSTOMER_PROFILE_UNAVAILABLE` | 当前账号缺少本地模拟的适当性资料 |
| 404 | `NOT_FOUND` | 本人记录不存在（也包括他人的记录） |

未登录、无 `order:self` 权限、CSRF 失效分别沿用 #1 的 401/403 错误格式。

## 与 #4/#5 的接入点

- #5 产品详情页的签约入口请传入 `/orders?productId=<id>&versionId=<version>`；页面会调用
  `GET /api/orders/suitability-checks` 并显示结果。
- #4 提供“已上架版本查询”后，替换 `MockPublishedProductGateway`，使 `findCurrent(productId)` 只返回
  当前已上架且可签约的版本。提交时仍会重新调用该网关，不能只依赖页面传入的版本。
- 替换产品目录后，`GET /api/orders/products` 可下线或改为由 #5 产品列表提供。
- 若 #4 的产品信息包含风险等级、期限、品种、封闭基金、双录/CA 要求，可直接映射到
  `PublishedProduct`；字段语义见本文件。

## 测试

- 规则单元测试：`backend/src/test/java/edu/neu/portfolio/orders/SuitabilityEvaluatorTest.java`
- MySQL 集成测试：`backend/src/test/java/edu/neu/portfolio/orders/MySqlOrdersTest.java`，与 #1 的数据库
  测试一样受 `TEST_MYSQL_URL` 控制；覆盖匹配成功、强不匹配、OTC 未开通、未确认协议、版本失效、
  重复点击（幂等/重复记录）以及跨客户记录隔离。
- 前端模型单元测试：`frontend/src/features/orders/model.test.ts`。

后端集成测试需要独立的 `*_test` MySQL 库，配置方法见仓库根目录 `README.md`。
