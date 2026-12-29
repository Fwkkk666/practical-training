# #6 客户适当性检查与模拟签约

本模块实现在 `frontend/src/features/orders` 与 `backend/src/main/java/edu/neu/portfolio/orders`。
页面入口 `/orders`，API 前缀 `/api/orders`，权限为 `CUSTOMER` 的 `order:self`。
登录、会话、CSRF、统一响应沿用 #1；产品版本来自 #4 的已上架版本查询。

本分支基于 #4 的 `feature/4-review-listing`，因此本地已包含 #2、#3、#4 的代码，便于一起调试。

## 当前范围

按项目文档和 #4 已上架版本快照实现：

- 使用本地模拟的客户适当性资料：OTC 权限、风险等级、可接受的期限与品种、双录/CA 完成情况。
- 风险资料缺失/失效、OTC 未开通、风险等级不匹配（产品风险高于客户风险）时阻断。
- 风险匹配但投资期限或投资品种存在差异时，要求先签署《不适当警示及投资确认书》。
- 风险、期限、品种均匹配时，首次签约要求确认《适当性匹配意见及投资者确认书》。
- 组合含封闭/定开基金时，要求客户可接受期限相容并取得针对相关标的的特别同意；
  #4 快照中锁定期或开放安排体现了这些标的。
- 产品模板要求双录或 CA 认证时，客户未完成对应项即阻断；产品快照缺少这些字段时按“未知”处理，
  不能当作“不要求”（#4 的旧快照可能返回 null）。
- 产品目录和版本校验来自 #4：只返回已同步、已发布、可售的当前版本；
  提交时在订单写事务内再次调用 #4 的 `PublishedProducts.requireCurrent`，版本失效或停售即拒绝。
- 模拟订购：写入本地记录并生成模拟后台回执，不接真实开户、电子签名或资金交易。
- 幂等提交：同一客户使用同一 `idempotencyKey` 重试返回同一条记录；
  同一产品当前版本不能重复签约。
- 记录查询只返回当前登录客户的记录。

投资品种由 #4 已上架快照中的成份基金类别推导（货币/债券/权益/衍生品等）。
金额、起购额、每日累计限额和持有期持续适当性检查不在本次实现内。

## 本地模拟客户

| 账号 | OTC 权限 | 风险等级 | 风险资料 | 可接受最长期限 | 认可的品种 | 双录 | CA |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `customer1` | 已开通 | C3 | 有效 | 中期 | 货币市场、固定收益、权益 | 已完成 | 已完成 |
| `customer2` | 未开通 | C5 | 有效 | 长期 | 全部 | 未完成 | 未完成 |

口令与 #1 一致：`PortfolioDemo26!`。客户资料由 `MockCustomerProfileGateway` 提供，不写入业务表。

产品没有本地模拟目录：必须先通过 #2 → #3 → #4 的流程完成审核、上架和发布，产品才会出现在
`/api/orders/products` 中。入口也可以直接通过 URL 携带 #4 的产品 ID 和版本进入。

## API

所有响应沿用 #1 的统一格式：

```json
{"code":"OK","message":"成功","data":{},"requestId":"..."}
```

写请求需要携带 `GET /api/auth/csrf` 返回的请求头和令牌；前端使用 `writeApi` 自动处理。
产品版本 `version` 是正整数。

### `GET /api/orders/products`

返回 #4 当前可签约的产品快照（已同步、已发布、可售）。

```json
[
  {"productId":"<产品 UUID>","productCode":"P0001","version":2,"name":"示例组合","riskLevel":"R2"}
]
```

### `GET /api/orders/suitability-checks?productId=<id>&version=2`

返回适当性预检结果，不写记录。产品不存在、已停售或版本不是当前版本时返回
`409 PRODUCT_VERSION_INVALID`。

```json
{
  "productId": "<产品 UUID>",
  "version": 2,
  "productCode": "P0001",
  "productName": "示例组合",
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

`eligible=false` 时 `suitabilityResult` 为 `BLOCKED`，原因在 `blockingReasons`。

### `POST /api/orders`

```json
{
  "productId": "<产品 UUID>",
  "version": 2,
  "idempotencyKey": "客户端每次新申请生成的 UUID",
  "confirmedCodes": ["MATCH_CONFIRMATION"]
}
```

成功时返回模拟签约记录：

```json
{
  "id": "...",
  "productId": "<产品 UUID>",
  "version": 2,
  "productName": "示例组合",
  "status": "ACCEPTED",
  "suitabilityResult": "MATCH",
  "receiptCode": "SIM-XXXXXXXXXXXX",
  "receiptMessage": "模拟后台已受理本次签约订购申请",
  "createdAt": "2026-12-29T12:00:00Z",
  "confirmations": [
    {"code": "MATCH_CONFIRMATION", "title": "适当性匹配意见及投资者确认书", "agreedAt": "..."}
  ]
}
```

### `GET /api/orders`

返回当前登录客户的签约记录，按时间倒序，不返回其他客户记录。

### `GET /api/orders/{id}`

返回当前登录客户自己的记录；不存在或属于其他客户均返回 `404 NOT_FOUND`。

### 业务错误码

| HTTP | code | 说明 |
| --- | --- | --- |
| 409 | `PRODUCT_VERSION_INVALID` | 产品已下架、停售，或传入版本不是当前版本 |
| 409 | `SUITABILITY_BLOCKED` | OTC 未开通、风险资料缺失/失效、风险等级强不匹配、双录/CA 未完成、适当性字段未记录等 |
| 409 | `CONFIRMATION_REQUIRED` | 未确认全部必读确认书 |
| 409 | `DUPLICATE_SIGN_ORDER` | 同一客户对同一产品当前版本已有签约记录 |
| 409 | `IDEMPOTENCY_KEY_REUSED` | 幂等键被用于其他产品或版本 |
| 409 | `CUSTOMER_PROFILE_UNAVAILABLE` | 当前账号缺少本地模拟的客户资料 |
| 404 | `NOT_FOUND` | 本人记录不存在（也包括他人的记录） |

未登录、无 `order:self` 权限、CSRF 失效分别沿用 #1 的 401/403 错误格式。

## 与 #4/#5 的接入点

- 后端通过 `ReviewPublishedProductGateway` 调用 #4 的 `PublishedProducts.get`（预检）和
  `PublishedProducts.requireCurrent`（提交时在写事务内加共享锁）。
- 产品适当性字段（投资期限、双录、CA 要求、成份基金锁定期/开放安排）来自 #4 的已上架快照；
  缺失字段不视为豁免。
- #5 的产品详情“模拟签约”入口传 `/orders?productId=<id>&version=<整数版本>`；
  页面会按这个参数调用预检并显示结果。
- #5 必须使用 #4 发布的产品 ID 和版本，不能用 #5 自己模拟的 `p1` 等 ID；
  这些模拟产品不在 #4 的已上架版本中，会被本模块拒绝。
- #4 的 `MarketListingProjection` 在 #5 模块存在时会把发布/停售事件同步到 #5 的表；
  这是 #5 显示真实产品的通道。

## 测试

- 规则单元测试：`backend/src/test/java/edu/neu/portfolio/orders/SuitabilityEvaluatorTest.java`，
  覆盖匹配、风险不匹配、OTC、期限/品种差异、封闭基金、双录/CA 及未知字段阻断。
- 错误处理单元测试：`backend/src/test/java/edu/neu/portfolio/orders/OrderExceptionHandlerTest.java`
- MySQL 集成测试：`backend/src/test/java/edu/neu/portfolio/orders/MySqlOrdersTest.java`。
  覆盖匹配成功、强不匹配、OTC 未开通、未确认协议、版本失效、重复点击（幂等/重复记录）、
  跨客户记录隔离。产品来源使用测试替身隔离 #4；真实 #4 产品联调在完整应用中验证。
- 前端模型单元测试：`frontend/src/features/orders/model.test.ts`。

后端集成测试需要独立的 `*_test` MySQL 库，配置方法见仓库根目录 `README.md`。
