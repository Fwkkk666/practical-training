# Issue #3 修改复验

对应 2026-12-29 的六项修改要求，基于原验收提交 `00867f0` 修订。六项已完成本地复验，继续在原 PR #8 提交审核，保留对 PR #7 的依赖，不合入 main。

| 编号 | 修复及验收结果 | 对应验证 |
| --- | --- | --- |
| 1 | 新基金缺省风险为未核实，授权/资料状态均为 false；缺资料基金不可检索，接口直传也被拒绝；已保存基金撤销授权、资料不完整或风险标识缺失时重新阻断。非法请求不改变配置及产品版本。 | `PortfolioMySqlTest.defaultsAndRevokedMetadataCannotEnterOrPassSubmission`，空库/升级迁移测试。 |
| 2 | 前后端按相同 ECMAScript 空白集合归一化代码、比例和说明；空格、Tab、NBSP、BOM、混合空白不能充当有效说明。20% 无预警，20.01% 送审要求有效说明，草稿可暂缺。 | 49 个共享验收样例，`normalizesUnicodeWhitespaceForChecksAndPersistence`。 |
| 3 | 重复点击无 productId 的入口也会选择可编辑产品；全为只读时显示已保存状态，只有空列表才提示创建；取消离开时保留产品和输入。 | `defaultProductId` 单元测试、浏览器三类场景 × 8 组屏幕/动态设置。 |
| 4 | 1000 字说明可保存，1001 字保存返回 400 / INVALID_ALLOCATION，字段 concentrationNote、错误码 NOTE_TOO_LONG；validate 返回相同字段明细且不保存。 | 共享样例，`longNoteUsesBusinessFieldErrorsWithoutOverwritingTheSavedVersion`。 |
| 5 | 根据允许的整数基金只数判断总权重区间与现金区间是否相交；无解时明确提示数量、单只比例及现金范围。60%–70% 无解样例被拒绝，45% 下限的两只各 45%、现金 10% 对照通过。 | 共享样例，`rejectsAnIntegerCountGapAndAcceptsThe45PercentControl`。 |
| 6 | 可选池与已选成分同时显示锁定期、特殊开放安排和风险；允许上限 30 天时 30 天可入选，31/60 天拒绝；策略上限再次收紧也会重新阻断。原有演示规则保持不变。 | `returnsOpeningAndRiskMetadataAndRejectsExcessLockPeriods`，独立浏览器数据及截图。 |

## 最终测试结果

| 检查 | 通过 | 失败 | 跳过 |
| --- | ---: | ---: | ---: |
| Vue/TypeScript 类型检查与生产构建 | 通过 | 0 | 0 |
| 前端单元测试 | 60 | 0 | 0 |
| 后端全部测试，含真实 MySQL | 79 | 0 | 0 |
| 浏览器全套回归 | 35 | 0 | 21 |
| 其中基金配置专项（包含在上一行） | 24 | 0 | 0 |

浏览器 21 项跳过均为原项目已有条件：8 项服务器超时专项未启用 `PW_SESSION_TIMEOUT_SECONDS`；6 项角色切换组合仅在桌面执行；7 项连接故障重试组合仅在 1440/no-preference 执行。未跳过新增的导航、只读/空列表、锁定期专项。测试脚本中的账户切换和确认对话框等待已对齐真实异步流程，最终全套无失败。

三只基金各 15% 现金 55.00%、非法保存不覆盖和旧版本冲突恢复继续通过。测试环境：JDK 21.0.11、Node 24.16.0、MySQL 8.0.45、Chromium 161。浏览器使用生产构建的 Vite preview 和真实后端；未执行 Docker 镜像构建。

## 数据迁移

旧迁移 `V20261222090000`、`V20261229120000`、`V20261229130000` 内容未改动。新增 `V20261229140000__fund_admission_and_opening.sql`，新增准入的安全默认值和开放安排字段。

两个独立空库分别验证全量初始化和从第三版升级；升级保留产品版本 7、原有成分、现金及说明，不恢复已经撤销的样例授权。其他存量非样例基金的旧默认值无法证明已核实，升级后要求重新确认准入，原配置仍保留供核查。迁移重复执行无额外写入。测试未 clean 或删除任何数据库。

## 截图

- [重复点击导航后正常加载](evidence/issue3/navigation-reclick-1440-no-preference.png)
- [取消离开后保留输入 16%](evidence/issue3/navigation-cancel-keeps-input-1440-no-preference.png)
- [桌面锁定期与特殊开放提示](evidence/issue3/lock-and-opening-1440-no-preference.png)
- [手机锁定期与特殊开放提示](evidence/issue3/lock-and-opening-390-no-preference.png)

复现环境与测试数据安装方式见 [联调约定](integration.md#验证)。截图仅包含模拟验收数据。
