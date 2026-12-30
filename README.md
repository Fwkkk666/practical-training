# 组合产品管理子系统

首次运行请先看 [启动与演示说明](启动与演示说明.md)。基金投顾中台实训。仓库包含 Vue 前端、Spring Boot 后端，以及 MySQL 的迁移和本地启动配置。模块路径、权限和 API 见 [联调约定](docs/integration.md)。

基金配置（#3）：投顾在产品草稿中点击“下一步：配置基金”，即可搜索可选基金、增删成分、设置权重、查看自动计算的现金并保存。配置支持刷新回显、版本冲突提示及送审条件校验，详见 [#3 接口与联调](docs/integration.md#3-基金配置)。

## Docker 快速启动

解压源码后，在包含 compose.yaml 的目录打开终端。准备已运行的 Docker 和 Docker Compose v2 或更新版本。首次构建需要联网。

```sh
docker compose up --build -d
docker compose ps
curl -i http://127.0.0.1:8080/api/health
```

访问 http://127.0.0.1:8080。看到登录页、三个服务健康以及上述接口返回 HTTP 200、`data.database` 为 `up` 时，启动成功。PowerShell 可用 `curl.exe`。

默认绑定本机。复制 `.env.example` 到 `.env` 后可修改 `WEB_PORT`。数据库只接收容器网络内的请求。默认值和 demo 数据仅用于本机模拟。其他环境设置 `APP_PROFILE=local` 或环境自己的 profile，使用独立空库及环境注入的数据库凭据。HTTPS 环境设置 `SESSION_COOKIE_SECURE=true`。已有数据卷切换 profile 会保留原来数据。

```sh
docker compose logs --tail=100 db backend web
docker compose stop
docker compose start
docker compose down
docker compose up -d
```

`stop` 与默认的 `down` 都保留数据库。修改配置或源码后使用 `docker compose up --build -d`。

**仅在确认要永久删除当前 Compose 项目的独立演示数据库时**，使用 `docker compose down -v`。它会删除该项目的持久卷和其中的数据。

## Windows 热更新

需要 JDK 21 和 Node.js `24.21.0`。设置 `JAVA_HOME` 指向 JDK 21，并使 `java -version` 和 `node -v` 返回预期版本。Maven Wrapper 自动准备 Maven。Unix 使用 `./mvnw` 和 `export` 设置对应环境变量。

在根目录启动数据库后等待健康。

```powershell
docker compose -f compose.yaml -f compose.dev.yaml up -d --wait db
```

另开 PowerShell，在根目录启动后端。

```powershell
Set-Location backend
$env:SPRING_PROFILES_ACTIVE = 'demo'
$env:DB_PORT = '3307'
$env:DB_NAME = 'portfolio'
$env:DB_USER = 'portfolio'
$env:DB_PASSWORD = 'portfolio-local'
.\mvnw.cmd spring-boot:run
```

第三个 PowerShell 在根目录启动 Vite。

```powershell
Set-Location frontend
npm ci
npm run dev
```

前端在 http://127.0.0.1:5173，后端默认在 http://127.0.0.1:8081，`/api` 由 Vite 同源转发。后端修改后重启进程。若 8081 冲突，在后端终端设置 `SERVER_PORT`，同时在前端终端将 `API_PROXY_TARGET` 改为对应的本机 URL。Vite 端口用 `npm run dev -- --port 5174` 覆盖。

可以复用现有 MySQL 8.4 **实例**中的独立空库。为该新库单独授权，传入 `DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASSWORD`。调整 `MYSQL_DEV_PORT` 后也需同步调整 `DB_PORT`。Compose 读取根目录的 `.env`，本机 Maven 和 Vite 读取各自进程环境。启动失败先检查 Docker 是否可用、端口、凭据和迁移日志。修改 `MYSQL_PASSWORD` 不会更改已有数据卷中的账号密码。

开发结束后按 Ctrl+C 停止两个开发进程，并在根目录执行 `docker compose -f compose.yaml -f compose.dev.yaml down`。

## 本机演示

| 入口 | 账号 | 可用菜单 |
| --- | --- | --- |
| 投顾 | `advisor1`、`advisor2` | 产品草稿、基金配置 |
| 审核员 | `ops1` | 产品审核，运营初审 |
| 审核员 | `committee1` | 产品审核，投委会终审 |
| 客户 | `customer1`、`customer2` | 产品专区、我的订购、我的签约记录 |

登录客户账号后进入 [产品专区](docs/market.md)，可验证产品筛选、区间收益、本人报告权限及签约入口传参。

口令为 `PortfolioDemo26!`，仅在本机 demo 环境的初始账号上有效。首次启动创建各自的固定 ID，后续启动保留数据库里的显示名、口令摘要和启用状态。

`GET /api/auth/me` 返回当前登录身份。登录为 `ops1` 后，同源访问 `GET /api/reviews/access`，应得到 `data.stages: ["initial"]`。终审账号得到 `["final"]`，投顾和客户收到 403，匿名收到 401。完整契约和模块接法见 [联调约定](docs/integration.md)。

## 前端与后端自测

```powershell
Set-Location frontend
npm ci
npm run typecheck
npm run build
npm test
```

后端在 `backend` 下运行 `.\mvnw.cmd test`。使用独立的 `*_test` 空库运行数据库测试。测试应用会执行 Flyway 迁移，保留历史表供核查。

使用测试专用 MySQL 实例，或在独立开发实例中新建测试库及只访问该库的用户。以下 SQL 由该实例的管理员执行一次。

```sql
CREATE DATABASE portfolio_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'portfolio_test'@'%' IDENTIFIED BY '<独立测试账号的密码>';
GRANT ALL PRIVILEGES ON portfolio_test.* TO 'portfolio_test'@'%';
```

```powershell
$env:TEST_MYSQL_URL = 'jdbc:mysql://127.0.0.1:3307/portfolio_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
$env:TEST_MYSQL_USER = 'portfolio_test'
$env:TEST_MYSQL_PASSWORD = '<独立测试账号的密码>'
.\mvnw.cmd test
```

若未配置 `TEST_MYSQL_URL`，只运行无需数据库的用例。

## 浏览器自测

先按 Docker 或热更新方式启动 demo 环境。在 `frontend` 中安装并运行 Chromium 测试。

```powershell
npm ci
npx playwright install chromium
$env:PW_BASE_URL = 'http://127.0.0.1:8080'
npm run test:e2e
```

热更新使用 `http://127.0.0.1:5173`。也可以先运行 `npm run build`，再在独立终端执行 `npm run preview`，用 `http://127.0.0.1:4173` 测试生产前端资源和真实后端。可选的 `PW_SCREENSHOT_DIR`、`PW_JSON_REPORT` 分别接收截图目录和 JSON 报告文件。将路径设在仓库外。

验证真实超时时，在隔离的热更新后端进程启动前设置 `SESSION_TIMEOUT=1m`。在运行 Playwright 的终端设置 `$env:PW_SESSION_TIMEOUT_SECONDS = '60'` 后重跑。用例会空闲 62 秒再刷新。常规运行未设置此变量时跳过超时用例。
