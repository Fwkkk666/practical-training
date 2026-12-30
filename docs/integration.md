# 模块联调约定

按 [README](../README.md) 启动和停止。前端按 `src/features` 组织，后端以 `edu.neu.portfolio` 下的业务包划分，公共 HTTP 契约在 `http`，身份主体及权限在 `identity`。

| Issue | 页面前缀 | API 前缀 | 入口权限与业务校验 |
| --- | --- | --- | --- |
| #2 | `/advisor/products` | `/api/products` | `ADVISOR` 的 `product:edit`。模块校验草稿所有者和版本。 |
| #3 | `/advisor/portfolio` | `/api/portfolio` | `ADVISOR` 的 `portfolio:edit`。向 #4 提供配置校验服务。 |
| #4 | `/review` | `/api/reviews` | `OPS_REVIEWER` 仅 `review:initial`，`COMMITTEE_REVIEWER` 仅 `review:final`。投顾由 #2 的产品入口提交，后端调用 #4 服务。 |
| #5 | `/market` | `/api/market` | `CUSTOMER` 的 `market:read`。模块仅展示符合发布条件的产品。 |
| #6 | `/orders` | `/api/orders` | `CUSTOMER` 的 `order:self`。模块仅返回当前主体的记录。 |

审核员共用一个入口，初审和终审分别授权。#4 在每个送审版本上校验创建人、运营初审人、投委会终审人分别为三人。上架和发布按需求说明书分别记录。各模块负责业务表和数据级授权。

## HTTP 与用户对象

开发和容器模式统一通过当前网页源发起 `/api` 请求。统一响应示例。

```json
{"code":"OK","message":"成功","data":{"database":"up"},"requestId":"9f407220-d5c2-4aa0-a0b4-da743e7db043"}
```

错误体格式相同，`data` 可为 `null`。使用真实 HTTP 状态。400 输入无效，401 未登录或凭据错误，403 无权限或 CSRF 令牌无效，404 资源不存在，409 数据冲突，500 服务错误，503 数据库或上游不可用。反馈问题时提供 `requestId`，避免复制请求头和口令。

```json
{"id":"66cf73ae-7211-4a10-b6d9-14a61df54431","username":"ops1","displayName":"运营初审","roles":["OPS_REVIEWER"],"permissions":["review:initial"]}
```

| 方法与路径 | `data` |
| --- | --- |
| GET `/api/health` | `{"database":"up"}`，实际查询 MySQL。 |
| GET `/api/auth/csrf` | `{"headerName":"X-CSRF-TOKEN","token":"<本次令牌>"}`。 |
| POST `/api/auth/login` | JSON 输入 `username`、`password`，返回用户对象。 |
| GET `/api/auth/me` | 当前用户对象。 |
| POST `/api/auth/logout` | `null`。 |
| GET `/api/reviews/access` | 仅审核员可访问，`{"stages":["initial"]}` 或 `{"stages":["final"]}`。此路径保留给权限探测。 |

写请求使用 `GET /api/auth/csrf` 返回的请求头和值。登录和退出都会更新会话状态，继续写入前获取新令牌。会话标识由 HttpOnly Session Cookie 管理，CSRF 令牌仅在请求所需的内存中使用。

## 新增功能

在前端 `features/modules.ts` 的对应模块元数据中维护入口名称、路径和权限，路由及导航从同一配置生成。将占位组件替换为模块页面时，保留权限元数据。页面内按钮使用 `session.hasPermission(permissions.product)`，其中参数为 `features/session/model.ts` 中的权限值。读请求使用统一的 `api`，写请求复用 `features/session/api.ts` 的 `writeApi`，它在发起写请求前获取 CSRF 令牌。前端测试可在测试代码传入虚拟 `CurrentUser`。

后端在对应业务包内建控制器和服务。安全链按 API 前缀检查入口权限，方法权限已启用。新增细分操作时使用 `@PreAuthorize("hasAuthority('review:initial')")` 等约束，从控制器 `@AuthenticationPrincipal CurrentUser currentUser` 获取已认证主体，用 `currentUser.id()` 做业务范围校验。

## 迁移与数据

在 `backend/src/main/resources/db/migration` 新增 `VyyyyMMddHHmmss__description.sql`，编号使用 UTC 格式。合并前核对新编号唯一且大于主线当前最大版本。首个版本为 `20261222090000`，新编号小于或等于此值时向后顺延。已执行的迁移通过新文件修正。Hibernate 只校验表结构，Flyway 禁用 clean。角色词汇随迁移安装，用户仅由显式 demo 初始化或后续开户流程建立。公开 ID 为不含用户名的字符串，建档后保持稳定。

MySQL 用 utf8mb4，数据库会话和 JDBC 使用 UTC，接口时间使用带偏移的 ISO 8601，例如 `2026-12-22T09:00:00Z`。业务金额和比例通过 `BigDecimal`、`DECIMAL` 和 JSON 十进制字符串表达。实际精度归对应业务模块。

## #3 基金配置

本模块基于 #2 的 `feature/2-product-drafts` 分支，复用其产品、基金池和配置表。迁移 `V20261229130000` 扩展配置字段；新增 `V20261229140000` 修正基金准入默认值并增加开放安排/风险提示字段，不更改旧迁移。部署时须包含 #2 的 `V20261229120000`。

从产品草稿详情点击“下一步：配置基金”，或访问 `/advisor/portfolio?productId=<产品ID>`。首次进入及重复点击无参数入口时，均默认选本人的可编辑产品；若全部不可编辑，则展示首个产品的已保存配置和当前状态；只有列表确实为空时提示创建草稿。取消放弃未保存修改时，保留当前产品 ID 和输入。入口权限仍为 `portfolio:edit`，列表读取复用 #2 的 `/api/products`（投顾同时具有 `product:edit`）。

| 方法与路径 | 行为 |
| --- | --- |
| GET `/api/portfolio/products/{id}` | 读取本人的当前配置、产品版本/状态、交集约束、送审校验结果。 |
| GET `/api/portfolio/products/{id}/funds?q=代码或名称` | 只返回符合当前公司基金池、授权、准入、类别、风险及锁定期约束的样例基金；空 q 返回全部可选基金。 |
| PUT `/api/portfolio/products/{id}` | 保存本人的草稿或已驳回产品。请求携带产品版本，成功后该版本加一；与 #2 共用版本号。 |
| POST `/api/portfolio/products/{id}/validate` | 校验请求里的配置是否满足送审条件；不保存、不送审、不改变产品状态。 |

PUT 和 validate 的请求示例（比例单位为百分数，使用十进制字符串）：

```json
{"version":1,"funds":[{"code":"010201","weight":"15.00"},{"code":"010202","weight":"15.00"},{"code":"010203","weight":"15.00"}],"concentrationNote":""}
```

现金完全由服务端重算，示例得到 `cashWeight: "55.00"`。基金名、类别也从基金池读取，不接受客户端提供的身份、现金或基金描述。比例大于 0%，至多两位小数，合计不超过 100%；重复基金、已出库、未授权、资料不完整或不符合产品约束的基金均拒绝。

约束取策略与产品模板的交集（更高下限、更低上限、共同类别），基金风险上限同时受产品拟报等级限制。数量、单只比例与现金范围由 `portfolio_allocation_rule`、`portfolio_rule_category` 配置；本地样例默认现金允许 0%–100%。例如将某模板 `max_cash` 设为 `30.00` 后，三只各 15% 的配置会被拒绝。准入样例字段 `admission_ready` 汇总表示基金结构、风险标识、后台/TA 档案资料完整可用，`lock_days` 不能超过策略与模板允许的锁定期。样例数据均为本地模拟，不代表真实基金或实际持仓。

新增基金默认 `risk_level=0`（未核实）、`authorized=false`、`admission_ready=false`，必须显式核实后才可入选。新增迁移为五只已知样例明确风险资料，保留已有授权/资料撤销状态；其他存量基金的旧默认值无法证明已核实，升级后暂停其准入并要求重新核实，不删除基金、已保存配置或版本。每次保存、校验及终审服务调用都会按当前资料重新校验。

两端还会检查是否存在**整数基金只数**，使基金总比例与允许现金区间相交；无解返回 `RULE_CONFLICT`，提示数量、单只比例及现金范围。例如 1–2 只、每只 60%–70%、现金 0%–10% 无解；将下限改为 45% 后，两只各 45%、现金 10% 可通过。

基金查询与已选成分均返回 `lockDays`、`openingArrangement`、`riskNotice`。存在锁定期或特殊开放安排时，页面在可选池和已选成分中同时显示期限、开放安排和流动性风险提示。原有五只演示基金及策略/模板的锁定期规则仍为零；特殊场景仅由独立验收数据安装。

草稿允许重置为零只基金、100% 现金；非空草稿校验准入、单只比例、数量上限和现金范围，送审额外校验基金数量下限。非货币、非指数基金目标比例超过 20% 会预警，草稿可暂缺集中度说明，送审要求补齐说明。目标权重不替代实际客户/策略持仓集中度核查。

validate 返回 `valid`、`totalWeight`、`cashWeight`、`errors` 和 `warnings`。每个问题包含稳定的 `code`、`field` 和中文 `message`。非法保存返回 HTTP 400 / `INVALID_ALLOCATION`，`data` 带同一校验结构；版本过期或状态锁定返回 409；他人产品返回 404。任一失败均不覆盖原配置。前端显示实时校验，后端独立复核。

代码、比例及集中度说明首尾空白统一采用 ECMAScript `String.trim` 的字符集合，包括普通空格、制表符、NBSP（U+00A0）及 BOM。纯空白不能充当有效说明；草稿与送审的区别不变。说明上限按两端一致的 UTF-16 长度 1000 校验：1000 可保存，1001 的保存请求返回 400 / `INVALID_ALLOCATION`，`data.errors` 包含 `NOTE_TOO_LONG` / `concentrationNote`；validate 接口返回 200、`valid=false` 及同样的字段错误，不写入数据。

### #2 / #4 / #5 的服务接法

- #2 创建和导入通过 `PortfolioService.initializeConfiguration(productId, funds)` 初始化配置，共用准入、比例及持久化规则，调用必须处于产品创建事务中。修改导入草稿不改变样例源。
- #4 送审事务调用 `PortfolioService.configurationForSubmission` 取得通过校验的配置，与 `validateForSubmission` 共用规则。终审调用 `recheckForApproval` 复检并比对送审成分，业务驳回与审核记录一起提交。详见[审核及发布接口](review.md)。
- #4 / #5 可在可信服务内部调用 `readConfiguration(productId, expectedVersion)` 获取成分和现金。该服务不做调用者身份判断，调用方必须先校验权限、产品范围、审核或发布状态；没有对客户公开该内部接口。#5 只披露获准发布的版本，不能披露内部集中度说明，也不能把目标配置当实际持仓。

### 验证

前端 `npm test` 与后端 `mvnw test` 共用 `backend/src/test/resources/allocation-cases.json` 的 49 个验收场景，覆盖 Unicode 空白、20%/20.01% 边界、说明长度及整数数量可行性。后端配置 README 中的 `TEST_MYSQL_*` 后还会运行真实 MySQL 权限、保存、失败不覆盖、版本、导入、撤销准入及并发测试。

迁移测试另外需要 `MIGRATION_EMPTY_MYSQL_URL` 和 `MIGRATION_UPGRADE_MYSQL_URL`，分别指向两个全新空的 `*_test` 库，使用同一组 `TEST_MYSQL_USER` / `TEST_MYSQL_PASSWORD`。`PortfolioMigrationMySqlTest` 会拒绝非空库，不执行 clean 或删库；分别验证全量初始化、从 `20261229130000` 升级、原配置/版本及已撤销状态保留、迁移重跑无额外写入。重复运行此专项需重新提供空库。

启动 demo 前后端后，在 `frontend` 运行：

```powershell
$env:PW_BASE_URL = 'http://127.0.0.1:5173'
npm run test:e2e -- portfolio.e2e.ts
```

浏览器用例在独立的 demo 库中运行，会创建验收草稿；覆盖搜索、三只各 15%、保存后刷新、非法输入、旧版本冲突、重置及送审检查。沿用项目配置验证 1440/768/390/360 像素及减少动态效果模式。

要运行锁定期和只读/空列表专项，请先在**全新独立 demo 库**启动后端，再执行 `backend/src/test/resources/portfolio-browser-fixture.sql`，并在 Playwright 终端设置 `$env:PW_PORTFOLIO_FIXTURES='1'`。该文件只包含模拟验收数据，不进入生产迁移，不应执行于共享库。只读验收账号 `issue3_readonly` 沿用本机 demo 口令；`advisor2` 必须保持无产品。未启用此数据集时，这两个专项会明确跳过。

`PW_SCREENSHOT_DIR` 可输出 `navigation-reclick-*`、`navigation-cancel-keeps-input-*` 和 `lock-and-opening-*` 证据截图；PR 复验说明中的截图存于 `docs/evidence/issue3/`。
