# 客户产品专区（Issue #5）

对应 [项目分工 #5](https://github.com/Fwkkk666/practical-training/issues/5)、仓库《需求文档》UC03 和《组合产品管理子系统业务白皮书》第 5 至 8 章。模块独立运行，尚未接入小组的登录、数据库、审核或签约服务。示例名称、净值、基准与报告均为本地模拟数据。

## 本地运行

在项目仓库根目录使用 Node.js 22 或更新版本，无需安装运行依赖。

```sh
cd customer-products
node --test catalog.test.mjs
node server.mjs
```

打开 [产品专区](http://127.0.0.1:5175/)。端口可通过环境变量 PORT 修改。按 Ctrl+C 停止。

浏览器回归检查可选。保持服务运行，在同一目录的另一个终端运行 `node browser-check.mjs`。检查脚本使用 Playwright 和 Chromium，已安装的环境可分别通过 PLAYWRIGHT_PATH 和 CHROME_PATH 指定 Playwright 的 index.mjs 以及浏览器可执行文件。缺少依赖时可在本地执行 `npm install --no-save --package-lock=false playwright` 和 `npx playwright install chromium`。该检查覆盖 1366、820、390、320 像素宽度。

## 课堂演示

1. 搜索“远山”，再选 R3，打开 100217。首笔起购 10,000 元，交易规则中日上限 100,000 元。
2. 切换近 1 月和近 3 月，观察起始日期、组合收益、比较基准和最大回撤。鼠标移动或聚焦图表后按左右键查看逐日数值。近 3 年历史不足时显示缺失提示。
3. 对照“目标配置”和“我的持仓报告”。远山宽基指数的目标比例为 25.00%，演示客户报告中为 26.30%。两者分别标注生效日和报告估值日。其他组合没有获准披露的报告。
4. 点击“模拟签约”，独立演示仅显示交接参数。清除筛选后查看第 2 页的“远山稳健新选”，验证空净值状态。
5. 访问 [未上架产品](http://127.0.0.1:5175/?id=draft)，查看拒绝提示。对应接口 `GET /api/products/draft` 返回 404。

## 联调约定（待小组确认）

| 模块 | 接入方式 |
| --- | --- |
| #1 登录与权限 | `createApp({ catalog, identify })` 中的 identify(req) 由服务端会话提供 id、role 和 canView(productId)。演示默认固定为 demo 客户，禁止直接用于线上身份校验。 |
| #3 组合配置 | target 包含 effectiveAt、funds、cash。每只基金给出 code、name、category、weight。比例单位为百分数，25 表示 25%。请提供当期生效版本，现金单列。 |
| #4 审核与发布 | id 为组合 ID，code 为对外产品代码。仅 status 为 LISTED、version 与 syncedVersion 相等、materialsReady 与 saleOpen 均为 true 时对客户可见。每次查询均需读取最新发布状态。 |
| #6 签约 | 监听 window 的 `subscription:start` 事件，调用 event.preventDefault() 接管跳转。event.detail 为 `{ productId: "p1", version: 2 }`。受理时必须在服务端复查当前版本、销售状态和本人资格。 |

独立演示的 catalog 为内存数组。正式接入时，由后端在每次请求中读取授权范围内的最新数据，再调用 catalog.mjs 中的 query。前端不传用户 ID。reports 仅提供报告服务判定仍在披露期的快照，按日期倒序排列。报告须与客户、产品相符且已签约、允许披露、已发布。接口不返回后台账户清单或订单流水。

- `GET /api/products?q=远山&risk=R3&page=1&size=5` 按名称或产品代码检索，风险可选 R1 至 R5。默认每页 5 条，最多 50 条，返回 page、size、total 和 items。
- `GET /api/products/p1?period=3m` 返回获准展示的资料、目标配置、本人报告或 null，以及区间走势。period 支持 1m、3m、6m、1y、3y、all，默认 3m。all 指当前连续估值段。
- 参数错误返回 400，未登录返回 401，角色不符返回 403，未发布、无产品授权或不存在统一返回 404。错误正文为含 message 的 JSON 对象。

## 收益是怎么算的

区间收益率 = 期末单位净值 ÷ 期初单位净值 − 1。例如 1.05 ÷ 1.00 − 1 = 5%。最大回撤取区间内各日相对之前最高净值跌幅的最大值。1.00 → 1.10 → 0.99 的区间收益为 −1%，最大回撤为 10%。接口返回小数，前端转百分数并保留两位，净值显示四位。

series 按日期升序输入 date、nav、benchmark、segment。每段以正净值起算，资金退出后重入时切换 segment。仅计算上架后当前段，按末日倒推自然月并取不晚于目标日的最近估值日。非估值日省略，缺失估值保留该日并明确填 null。区间内净值有缺口时暂停该区间指标，缺失基准只断开基准线。实盘接入时由清算服务提供净值和来源，不能拼接 fixtures.mjs 中的样例。

模拟序列截至 2026-12-18，按工作日生成，未套用真实节假日历。当前模块只提供浏览、计算和签约入口，不执行交易。
