# 产品审核与发布

沿用[本地启动及测试说明](../README.md)与[角色权限约定](integration.md)。迁移 `V20261229150004` 在 #2 和 #3 之后创建审核轮次、上架记录和发布事件表。

## 验收一轮驳回与一次上架

1. 用 `advisor1` 导入远山均衡策略，在产品页填好五项送审材料并提交。提交成功后基本信息和配置均为只读。
2. 用 `ops1` 进入“产品审核”，搜索产品代码。填写理由并驳回。投顾修改保存后，在同一产品上重新提交。
3. 用 `ops1` 通过初审。用 `committee1` 查看两轮快照，选择与申报相同的风险等级，通过终审。若等级不同或基金复检失败，系统会记录原因并退回投顾。
4. 用 `customer1` 查询已发布版本。停售、下架后原链接应返回 404。可查看[桌面终审](evidence/issue4/committee.png)和[手机审核历史](evidence/issue4/history.png)。

创建人、初审人、终审人必须为三个不同账号。每次送审都冻结当时的配置、公开材料、内部说明和模拟交易条款。产品状态每次改变都会推进版本。例如送审 v1、初审驳回、修改保存、重提 v4、初审及终审通过后，上架版本为 v7。送审版本用来定位历史快照，签约使用上架版本。

## 接口

写请求带会话、CSRF 令牌和当前正整数 `version`。同一产品的写入先加行锁，再校验状态及版本。过期或重复审批返回 409，刷新后重新核对。越权返回 403，无权查看的产品返回 404。

| 操作 | 接口 | 参数及范围 |
| --- | --- | --- |
| 投顾查看历史或提交 | `GET / POST /api/products/{id}/reviews` | 限本人。提交带 `materials`，其中 `feature`、`strategy`、`warning`、`manager`、`rationale` 各 1 至 500 字 |
| 审核队列、详情 | `GET /api/reviews`、`GET /api/reviews/{id}` | `pending` 标记本人的待办，详情含历轮快照、结论及发布事件 |
| 运营初审、投委会终审 | `POST /api/reviews/{id}/initial`、`POST /api/reviews/{id}/final` | `decision` 取 `APPROVE` 或 `REJECT`，驳回必填 `reason`，终审通过必填 `riskLevel`（R1 至 R5） |
| 重试同步、停售、下架 | `POST /api/reviews/{id}/retry`、`/stop`、`/delist` | 运营重试或停售，投委会下架。停售、下架必填 `reason` |
| 客户查询 | `GET /api/market/listings`、`GET /api/market/listings/{id}?version=7` | 仅返回已同步、已发布且可售的获批快照。版本参数可省略。结果不含评级依据、集中度说明或审核记录 |

## 产品适当性字段

投顾在 `GET /api/products/catalog` 的 `features[]` 查看各模板的签约要求。后端送审时根据已保存的 `featureCode` 读取这三项，写入 `rounds[].snapshot`。客户端不能在送审请求里覆盖它们。驳回后改选模板只影响新一轮。

以下为本地实训配置，投资期限指组合整体的期限，与单只基金的锁定期分别记录。

| 产品特征模板 | `investmentHorizon` 投资期限 | `dualRecordingRequired` 要求双录 | `caRequired` 要求 CA 认证 |
| --- | --- | --- | --- |
| 稳健 `STABLE` | `SHORT` 短期 | `false` | `false` |
| 均衡 `BALANCED` | `MEDIUM` 中期 | `false` | `true` |
| 进取 `AGGRESSIVE` | `LONG` 长期 | `true` | `true` |

已发布列表、详情及 `PublishedProducts.requireCurrent(id, version)` 均在 `Product` 顶层返回获批快照中的同名字段。Java 期限类型为 `ProductCatalog.InvestmentHorizon`。两个布尔值仅描述产品的要求，客户是否完成双录和 CA 认证由 #6 分别核验。

升级前的快照缺少这些信息时，接口返回 `null`，历史页显示“未记录”。保留原快照，不用今天的模板追溯填充。#6 须区分未知与显式的 `false`，不能据此豁免核验。

## 与专区及签约模块联调

- #5 可调用 `PublishedProducts.list()` 或 `get(id, version)`。同一应用安装了 #5 的 `MarketService` 及对应迁移时，新发布、停售和下架会在同一事务更新专区表。后装模块时需单独核对历史数据，适配器只处理新事件。
- #6 在完成客户身份校验后，在订单的写事务内调用 `PublishedProducts.requireCurrent(id, version)`。读取时加共享锁，直到订单事务结束。版本失效时终止签约，不能自动换成新版本。
- 本地模拟后台默认确认同步。用 `REVIEW_SYNC_AVAILABLE=false` 启动后，终审通过的产品会保留上架记录，客户暂不可见。恢复默认值并重启后，运营在审核记录中重试同步。起购额、日限额和费率使用 `ListingService.TRAINING_TERMS` 的实训值。

按 README 配好独立 MySQL 测试库后，在 `backend` 执行 `.\mvnw.cmd "-Dtest=ReviewMySqlTest" test`，覆盖越权、回滚、并发审批与两轮送审。启动 demo 后在 `frontend` 执行 `npx playwright test review.e2e.ts`，使用与 README 相同的 `PW_BASE_URL`。
