# Issue #2 投顾草稿与导入 · 本地验收

2026-12-30　仅使用隔离 MySQL 和虚拟账号。当前工作区为 **issue2 · f5529c2**。

## 结论与适用版本

| 本地目录 | 对应起点 | 验证范围 |
|---|---|---|
| `issue2` | [PR #7](https://github.com/Fwkkk666/practical-training/pull/7) · `f5529c2` | 独立交付 #2。基金池按启用状态及资料完整性筛选，沿用已有配置写入。配置页标明待接入，无 #3 规则表和审核服务。 |
| `issue2-pr8` | [PR #8](https://github.com/Fwkkk666/practical-training/pull/8) 原提交 `00867f0` | 复用 #3 初始化、交集、基金准入和配置保存。审核页未接入。 |
| `issue2-review` | [PR #9](https://github.com/Fwkkk666/practical-training/pull/9) · `5a32086`，基于新版 #3 `22da9f6` | 在独立副本验证 #2 和真实 #3、#4 接口。保留新模板的投资期限、双录、CA 及基金开放安排。 |

三个目录分别承载完整的本地改动。补丁按基线三选一，不能依次叠加。没有合并分支、推送、创建 PR、关闭 Issue 或改动 #5。保留各模块原路由和授权。

**审核接口和版本有一项未对齐的依赖。** 附件的目标为 `POST /api/products/{id}/submit` 和 `GET /api/products/{id}/history`，评级字段是 `ratingBasis`。前两份代码保留该预接线，默认不设置 `VITE_PRODUCT_REVIEW_ENABLED`，显示审核服务待接入。该开关不能用于直接连接 PR #9。未收到附件提及的 00 统一联调契约和 03 OpenAPI，历史响应格式仍待确认。

PR #9 已有 `AdvisorReview`，联调副本复用它，只保留一套送审表单。真实接口是同一路径 `/api/products/{id}/reviews` 的 POST 与 GET。提交体包含 `version` 和 `materials`，后者是 `rationale`（评级依据）、`manager`、`strategy`、`feature`、`warning`。历史来自 `rounds[]`。送审后重读产品和历史。前端不改写状态或换算版本。

| 过程 | 新建 | 保存三只基金 | 送审 | 运营驳回 | 修改 | 重提 |
|---|---:|---:|---:|---:|---:|---:|
| 附件目标 | v1 | v2 | v3 | v3 | v4 | v5 |
| PR #9 实测 | v1 | v2 | v3 | v4 | v5 | v6 |

[ReviewService.initial](https://github.com/Fwkkk666/practical-training/blob/5a32086063c4b4544063deff7742dd92347da9b8/backend/src/main/java/edu/neu/portfolio/review/ReviewService.java#L73-L82) 在驳回时也调用 [ReviewRepository.advance](https://github.com/Fwkkk666/practical-training/blob/5a32086063c4b4544063deff7742dd92347da9b8/backend/src/main/java/edu/neu/portfolio/review/ReviewRepository.java#L52-L65)，每次状态变更均加一。两轮快照记录提交前的 v2 和 v5。若要求驳回不增版，需要 #4 统一调整审核状态流转和版本断言。联调副本没有改动审核后端。

## 实测证据

| 场景 | 结果 |
|---|---|
| 新建、刷新、修改、刷新 | ID 和产品代码稳定。列表、详情从 v1 同步至 v2。新建现金 100.00%。 |
| 角色、归属、并发 | 非投顾 403，其他投顾读写 404，待审和已上架拒绝修改 409。两个并发 PUT 仅一个 200，另一个 409，最终版本只加一。 |
| 禁用 010201 后重放 BALANCED | #2 返回 400 BAD_REQUEST，requestId 为 `0fdbe8f5-0c8f-4e73-b5ec-e84633c39978`。产品、配置头、明细保持 20/20/50。原 PR #8 返回 400 INVALID_ALLOCATION，明细 INELIGIBLE_FUND，三表保持 28/28/50。 |
| 恢复、重复导入和回滚 | 恢复后策略与 FOF 返回 200。两次 BALANCED 的代码为 CP41BFAE9D58 和 CP1242D5E9EC，ID 不同。010201 为 25.00%，现金 5.00%。在产品、配置头、五条明细写入后注入异常，事务外计数与写入前一致。 |
| #3 配置与编辑 | 010201、010202、010203 各 15.00%，现金 55.00%。改 STABLE 返回 400 并提示先调整或重置，requestId 为 `f262636c-e569-4715-b887-2d26f2bb469e`。旧版请求 409。复检失败时版本、产品与配置均不变，兼容修改只加一版。 |
| 冲突恢复 | 乙页 409 后保留输入。取消重读或 GET 失败仍保留，确认后同步列表、状态、表单、配置和版本，再手动保存。另测读取未完成时切页，写入期间仍保护未保存修改。 |
| 真实双轮审核 | PR #9 样例 CP6DBA554D90，重提后两轮都保留原代码及 55.00% 现金。另一页过期写入失败，重读待审产品后为只读。独立审核用例还覆盖初审、终审上架和客户读取。前两份的待审、驳回仅用数据库夹具验证页面及编辑权限。 |
| 布局 | 空态和已建草稿均覆盖 1440、768、390、360 像素及正常、减少动效模式。检查页面无横向溢出、按钮焦点和取消切换。 |

## 验证统计

各格依次为通过 / 失败 / 跳过。不同轮次存在重叠，不累加。

| 范围 | Maven | 前端单测 | 类型检查和构建 | 浏览器全套 | 导航及冲突增量 |
|---|---|---|---|---|---|
| #2 单分支 | 18 / 0 / 0 | 8 / 0 / 0 | 通过 | 28 / 0 / 20 | 24 / 0 / 0 |
| 原 PR #8 | 57 / 0 / 0 | 37 / 0 / 0 | 通过 | 36 / 0 / 20 | 24 / 0 / 0 |
| PR #9 联调 | 99 / 0 / 0 | 65 / 0 / 0 | 通过 | 77 / 0 / 27 | 已纳入全套 |

12 月 29 日的两份原始验收另跑空列表专项，各 20 / 0 / 20。12 月 30 日沿用既有结果，仅对前两份补做构建和受导航改动影响的专项。PR #9 首轮 68 / 1 / 27，工作台快速切页时详情 GET 阻止了导航。将读写忙碌状态区分后增加确定性回归，并复验。原工作台 20 个按视口限定的重复组合跳过，PR #9 另有 7 个重复并发审核组合按原条件跳过。真实会话超时已执行，数据库测试无跳过。

## 复现

按 README 使用 JDK 21、Node 24 和独立 MySQL。本轮使用 Node 24.15、MySQL 9.7.1、Chromium 161。Flyway 提醒该 MySQL 高于其已验证版本，迁移通过。未验证 Docker 和其他 MySQL 版本。

1. 后端配置 `TEST_MYSQL_URL`、`TEST_MYSQL_USER`、`TEST_MYSQL_PASSWORD`，库名以 `_test` 结尾。三份依次使用 i2_test、i8_test、r9_test。PR #9 还需两座新的空库 r9empty_test、r9upgrade_test，分别由 `MIGRATION_EMPTY_MYSQL_URL` 和 `MIGRATION_UPGRADE_MYSQL_URL` 指定。账号只访问测试库。
2. 浏览器环境分别使用 web2_test、web8_test、web9_test。按 README 配置 `DB_*`，启用 demo、`SESSION_TIMEOUT=1m`。PR #9 在新 web9_test 完成启动迁移后，执行一次 `backend/src/test/resources/portfolio-browser-fixture.sql`，设置 `PW_PORTFOLIO_FIXTURES=1`。advisor2 保留空列表，写用例用 advisor1。只在专用新测试库使用夹具。
3. 在对应目录执行以下命令。离线参数适用于已有依赖缓存的本机。启动服务各用独立终端，端口依次为 18602/15602、18608/15608、18609/15609。示例使用 PR #9。

```sh
# backend
./mvnw -o test
SPRING_PRO- [backend/src/main/java/edu/neu/portfolio/product/ProductCatalog.java](../backend/src/main/java/edu/neu/portfolio/product/ProductCatalog.java)
- [backend/src/main/java/edu/neu/portfolio/product/ProductController.java](../backend/src/main/java/edu/neu/portfolio/product/ProductController.java)
- [backend/src/main/java/edu/neu/portfolio/product/ProductRepository.java](../backend/src/main/java/edu/neu/portfolio/product/ProductRepository.java)
- [backend/src/main/java/edu/neu/portfolio/product/ProductService.java](../backend/src/main/java/edu/neu/portfolio/product/ProductService.java)
- [backend/src/test/java/edu/neu/portfolio/product/ProductCatalogTest.java](../backend/src/test/java/edu/neu/portfolio/product/ProductCatalogTest.java)
- [backend/src/test/java/edu/neu/portfolio/product/ProductDraftMySqlTest.java](../backend/src/test/java/edu/neu/portfolio/product/ProductDraftMySqlTest.java)
- [docs/issue2-acceptance.md](../docs/issue2-acceptance.md)
- [frontend/e2e/product-empty.e2e.ts](../frontend/e2e/product-empty.e2e.ts)
- [frontend/e2e/product.e2e.ts](../frontend/e2e/product.e2e.ts)
- [frontend/e2e/workspace.e2e.ts](../frontend/e2e/workspace.e2e.ts)
- [frontend/src/features/product/ProductWorkspace.vue](../frontend/src/features/product/ProductWorkspace.vue)
- [frontend/src/features/product/api.ts](../frontend/src/features/product/api.ts)_ACTIVE=demo SERVER_PORT=18609 SESSION_TIMEOUT=1m ./mvnw -o spring-boot:run

# frontend
npm ci --offline --no-audit --no-fund
npm run build
npm test
npx playwright install --only-shell chromium
API_PROXY_TARGET=http://127.0.0.1:18609 npm run dev -- --port 15609

# frontend 的另一终端
export PW_BASE_URL=http://127.0.0.1:15609 PW_SESSION_TIMEOUT_SECONDS=60
export PW_PORTFOLIO_FIXTURES=1
npm run test:e2e
# 前两份修复后的增量验收，先切换至对应 PW_BASE_URL
npm run test:e2e -- --grep "pending detail read|keyboard login|draft refresh"
```

## 当前工作区改动

目录按基金代码读取数据库，权重仅在策略中维护。服务端重新校验导入，按所有人、版本及可编辑状态条件更新。带 #3 的副本在同一事务调用 `initializeConfiguration`，新建传空集合，导入仅传代码和十进制权重。修改策略、风险或模板后以草稿规则调用 `recheckDraft`，不会重复保存或强制空草稿满足送审只数。前端包含权限、重读、未保存保护和精确标题回归。

- [backend/src/main/java/edu/neu/portfolio/product/ProductCatalog.java](../backend/src/main/java/edu/neu/portfolio/product/ProductCatalog.java)
- [backend/src/main/java/edu/neu/portfolio/product/ProductController.java](../backend/src/main/java/edu/neu/portfolio/product/ProductController.java)
- [backend/src/main/java/edu/neu/portfolio/product/ProductRepository.java](../backend/src/main/java/edu/neu/portfolio/product/ProductRepository.java)
- [backend/src/main/java/edu/neu/portfolio/product/ProductService.java](../backend/src/main/java/edu/neu/portfolio/product/ProductService.java)
- [backend/src/test/java/edu/neu/portfolio/product/ProductCatalogTest.java](../backend/src/test/java/edu/neu/portfolio/product/ProductCatalogTest.java)
- [backend/src/test/java/edu/neu/portfolio/product/ProductDraftMySqlTest.java](../backend/src/test/java/edu/neu/portfolio/product/ProductDraftMySqlTest.java)
- [docs/issue2-acceptance.md](../docs/issue2-acceptance.md)
- [frontend/e2e/product-empty.e2e.ts](../frontend/e2e/product-empty.e2e.ts)
- [frontend/e2e/product.e2e.ts](../frontend/e2e/product.e2e.ts)
- [frontend/e2e/workspace.e2e.ts](../frontend/e2e/workspace.e2e.ts)
- [frontend/src/features/product/ProductWorkspace.vue](../frontend/src/features/product/ProductWorkspace.vue)
- [frontend/src/features/product/api.ts](../frontend/src/features/product/api.ts)
