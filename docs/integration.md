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
