# 客户产品专区（#5）

按 [仓库启动说明](../README.md) 启动统一服务。客户由工作台进入 `/market`，详情可通过 `/market?id=p1` 直达。沿用 [联调约定](integration.md) 的会话、权限和响应格式，不需要单独启动 Node 服务。

## 演示验收

1. 使用 demo 账号 `customer1` 登录。搜索“远山”后选择 R3，打开“远山均衡优选”（代码 100217）。首次起购 10,000 元，日累计转入上限 100,000 元。
2. 切换近 1 月、近 3 月，观察起点、组合与基准曲线、区间收益和最大回撤同步变化。可用鼠标、触摸或聚焦图表后用方向键逐日查看。近 3 年历史不足时展示缺失提示。
3. 对照目标配置和我的持仓报告。远山宽基指数目标为 25.00%，本人 2026 年三季度快照为 26.30%。切换为 `customer2` 后访问同一链接，不能读取前一位客户的报告。
4. 清空筛选后翻到第二页，“远山稳健新选”没有净值。直达 `/market?id=draft` 会显示未开放，接口返回 404。
5. 点击“模拟签约”后，页面重新请求当前详情并核对 ID 和版本。符合条件才进入 `/orders?productId=p1&version=2`。该操作只跳转，不创建申请。签约和资格复核由 #6 负责。

数据限实训演示。Flyway 只建表，`demo` 环境下 MarketDemo 在账号初始化后写入示例产品、工作日模拟净值和基准、目标成分及独立的本人报告。数据截至 2026-12-18，未套用真实交易日历。各产品按估值日截取同一 CSI300 模拟日历。重复启动只校正标有该演示来源、基准名及对应产品代码的 p1 至 p6 首段非空基准值，保留净值、持仓、报告及原迁移。

## 客户查询接口

需要 `market:read`。匿名返回 401，无权限返回 403。客户端不传用户身份。未发布、已停售、未同步或不存在的产品均返回 404。

| 请求 | 响应中的 data |
| --- | --- |
| `GET /api/market?q=远山&risk=R3&page=1&size=5` | page、size、total 和 items。每项含 product 和 summary。q 按名称或代码匹配，risk 可选 R1 至 R5，每页默认 5 条，上限 50。 |
| `GET /api/market/p1?period=3m` | product、terms、summary、period、performance、target 和 report。period 支持 1m、3m、6m、1y、3y、all，默认 3m。all 表示当前连续估值段。 |

金额单位为元。权重和现金比例使用百分数，`"25.00"` 表示 25%。收益和回撤使用小数，`"0.05"` 表示 5%。小数通过字符串传输，缺失值为 null。生效日、估值日使用日历日期。报告披露时间按 UTC 存储和判断。

## 数据来源和版本

| 启动环境 | 专区数据来源 |
| --- | --- |
| 仅启用 `demo`，未启用 `integration` | 展示独立样例和审核上架产品。样例按预设成分核对，审核产品按发布快照核对版本、现金和逐只基金。 |
| 启用 `integration`，同一应用有 #4 | `ReviewPublications` 调用 #4 的 `PublishedProducts.list()`，再与 #4 事务写入的 `market_product`、`market_target` 逐项比对。可配合 `demo,integration` 初始化实训账号，此时 MarketDemo 不写入样例。 |
| 无 #4 且未启用独立样例 | 消费 `portfolio_public_product` 和 `portfolio_public_target`。缺表或列不符合时返回 503，服务日志指出视图依赖。不会回退到示例。 |

正式 02 视图定义尚未取得。视图分支只通过 MySQL 临时表模拟验证，暂按产品列 `approved_version`、`approved_cash`、`approved_fund_count` 和目标列 `approved_code`、`approved_weight` 核对快照。#5 不安装发布视图。已验证的跨模块路径使用 [#4 的发布服务](https://github.com/Fwkkk666/practical-training/pull/9)。

列表总数、分页和详情在同一套规则下读取。当前版本须已上架并同步、资料齐备、销售开放、上架和生效日期已到。先按 ID 和版本关联成分，再校验代码唯一、权重为正、至少一只基金、含现金精确合计 100% 和批准快照一致性，最后排序分页。产品和配置在同一个只读事务内读取。

客户接口的 `product.id` 沿用 #2 的产品标识。#4 将送审快照编号保存在 `submittedVersion`，并在送审、初审和终审时递增产品版本。专区的 `product.version` 使用 #4 发布服务返回的已同步版本，与 [#6 的预检参数](https://github.com/Fwkkk666/practical-training/pull/10) 一致。例如配置在 v2 送审时，批准快照仍对应 v2，发布与预检使用 v5。送审历史和内部评级说明不进入客户 DTO。

- 详情返回 404 或跳转复核失败时，移除旧详情、图表和签约入口，保留错误提示，重新请求服务端列表与总数。快速切换时取消旧请求。
- #6 接收产品 ID 和版本号。URL 参数不具备授权效力，办理申请时仍需在服务端复核状态、版本和适当性。
- `market_report` 和 `market_position` 保存独立持仓快照。只返回当前登录主体在协议有效、允许披露、已发布且未过期范围内最近一份报告，无权限或无数据时返回 null。不能用目标持仓填补实仓。
- `market_valuation` 只读取上架后当前 segment 的估值。非估值日省略，缺失估值显式保留 null。全部退出后重入需切换 current_segment。区间按末日倒推自然月，选择不晚于目标日的最近估值日。区间收益为末值除以首值减一，最大回撤取各日相对区间内此前峰值跌幅的最大值。净值缺口不跨越，基准缺失不影响组合收益。

## 测试

按根目录 README 配置独立 `*_test` 库后，在 backend 下执行 `./mvnw test`。前端执行 `npm run build`、`npm test` 和 `npm run test:e2e`。独立专区用例使用 demo 样例。

跨模块用例需要单独的本地测试库和同时包含 #2 至 #6 的应用。使用 `demo` 或 `demo,integration`，保留现有路由与授权，在页面映射中为 market 指定 MarketPage。将 PW_BASE_URL 指向本机集成前端。在 frontend 下执行下列命令。测试会创建、发布并停售一个实训产品，只进入适当性预检，不提交订单。

```sh
PW_MARKET_INTEGRATION=1 PW_BASE_URL=http://127.0.0.1:18755 npm run test:e2e -- market.integration.e2e.ts --project=1440-no-preference
```
