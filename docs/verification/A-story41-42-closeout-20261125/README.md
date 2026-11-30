# A｜Story 4.1 / 4.2 收尾证据交接

核对日期：2026-11-25  
本 PR 基线：`main@0aa94c702ad82009444b496ea342b35b0a88fbb1`  
B 的原始盘点基线：`339ee352c1b1b912c3e10878a455410f9c3b4bd5`

## 结论先行

本文件记录 PR92 当时的证据盘点；PR92 合并后，A 已于 2026-11-25 按其中唯一缺口补跑 AC5/AC7 同批链。新增结果独立归档于 [Story 4.1 AC5/AC7 最小补证](../A-story41-ac5-ac7-20261125/README.md)，不改写本文件当时的历史结论。

本 PR 是 A 对 Story 4.1 / 4.2 的一次性证据整理与 AC 映射，不修改产品代码、数据库迁移或故事状态；本 PR 新增产品测试执行数为 **0**。所有历史测试继续绑定其真实被测提交和执行范围，不合并计数、不冒称在当前 main 上重跑。

- **Story 4.1：** AC1、AC2、AC3、AC4、AC6 已有技术证据；AC5 仍缺真实下架成功后调用全局列表/详情并与同批数据库对照的 HTTP 证据；AC7 现有只读快照仅覆盖 `club_event` 业务列，故为 PARTIAL。不能据此把 4.1 标记 done。
- **Story 4.2：** AC2、AC3 有已复核的查询证据；AC5 有 PR79/80 的真实 REGISTRATION 来源与 v2 游标增量；AC1、AC4 的既有写服务成功/回滚证据与查询证据已按方法和提交映射，供 B 作最终验收判断。映射是跨独立执行批次的组合证据，不伪称一次完整端到端同批运行。
- 两个故事当前均保持 `in-progress`。4.2 正式依赖 4.1，不能只因 4.2 的查询切片和 4.3 的 REGISTRATION 增量通过就越过 4.1 依赖。
- Q-05 继续独立 open；已冻结的 4.1/4.2 查询契约不重开。项目级 NFR、浏览器、压力及其他未执行范围不随本 PR 升级为 PASS。

## 一、Story 4.1：管理员全局活动查询

### 固定实现与已有验证

- 实现提交：`7df3a868c6cfaeaf989dd6b842e5d42b6fdf0d72`；合并提交：`839fd7f6878661d50d83d3a507eb171adead1156`；见 [PR #69](https://github.com/83985151/BMAD-Project/pull/69)。
- MVC：6/6；隔离 MySQL 8.4.13：3/3；前端完整回归：26 个文件、324/324；前端构建：31 个模块；后端完整回归：498 项发现、224 项执行通过、274 项环境条件跳过、0 失败/错误。
- B 对固定提交 `49459dd` 提出的生命周期尾随空格、重复点击下架页签丢失状态、预选第二活动证明不足，A 已在 PR #69 内修复。修复后有 MVC 6/6、MySQL 3/3、`cancellation-app.test.js` 9/9 的定向记录；详情见 [A 修复回复](https://github.com/83985151/BMAD-Project/pull/69#issuecomment-6999694343)。
- 原实现/测试入口：[Story 4.1 本地验证记录](../../story41-admin-global-events-local-results.md)、[AdminGlobalEventMvcTest](https://github.com/83985151/BMAD-Project/blob/0aa94c702ad82009444b496ea342b35b0a88fbb1/backend/src/test/java/cn/edu/club/event/AdminGlobalEventMvcTest.java)、[AdminGlobalEventMySqlTest](https://github.com/83985151/BMAD-Project/blob/0aa94c702ad82009444b496ea342b35b0a88fbb1/backend/src/test/java/cn/edu/club/event/AdminGlobalEventMySqlTest.java)。

### 逐 AC 结论

| AC | A 本次证据结论 | 已有证据与边界 |
| --- | --- | --- |
| AC1 跨社团全生命周期列表 | TECHNICAL_EVIDENCE_AVAILABLE | PR69 的 MySQL 夹具覆盖停用社团、未知生命周期、可空字段；MVC/服务查询覆盖摘要字段。属于原作者历史执行。 |
| AC2 组合筛选 | TECHNICAL_EVIDENCE_AVAILABLE | `filtersAndPaginatesByNumericId` 覆盖组合筛选、字面 LIKE、大小写/重音、停用社团、未知状态；PR69 修复回复补充生命周期尾随空白拒绝及真实 MySQL 回归。 |
| AC3 稳定游标分页 | TECHNICAL_EVIDENCE_AVAILABLE | MySQL 100/5 数值 ID 分页与前端游标消费已有测试；不冒称真人浏览器验收。 |
| AC4 详情字段最小化 | TECHNICAL_EVIDENCE_AVAILABLE | MVC 覆盖管理员详情字段与非法/不存在 ID；服务/DTO 源码保持只读字段范围。MockMvc 不冒称真实 Session HTTP。 |
| AC5 真实下架后查询 | **EVIDENCE_GAP** | 已证明从全局页预选正确活动并进入既有下架组件；尚未归档同一真实 HTTP 批次中的“管理员成功下架 → GET 全局列表 → GET 详情 → 同批数据库对照”。 |
| AC6 角色隔离 | TECHNICAL_EVIDENCE_AVAILABLE | `protectsBeforeQuery` 覆盖匿名 401、学生/负责人 403、鉴权先于 Repository 读取；这是 MockMvc 证据，不扩大成真实浏览器/跨标签验收。 |
| AC7 只读与已提交状态一致 | **PARTIAL** | `queriesAreReadOnly` 对查询前后 `club_event` 全业务列做快照；未证明真实下架后的 HTTP 列表/详情与同批数据库状态一致，也未比较所有报名/审核/审计表。 |

### AC5 / AC7 唯一剩余的最小证据链

只需一条定向真实链，同时覆盖 AC5 和 AC7，不重跑 PR69 的筛选、分页、完整回归：

1. 在随机隔离 MySQL 8.4 + 真实 Boot/Session 环境中，以真实管理员登录并取得 CSRF。
2. 对一个已发布活动调用既有 `POST /api/admin/event-cancellations/{eventId}/cancel`，记录成功响应及提交后的数据库状态；不另造下架写接口。
3. 使用同一管理员 Session 调用 `GET /api/admin/events?lifecycle=CANCELLED` 和 `GET /api/admin/events/{eventId}`，核对列表/详情与该次已提交的 `club_event` 状态、公开取消原因等字段一致。
4. 在两次 GET 前后比较同批业务表快照，至少覆盖活动、报名当前态/历史、请求关联、队列、审核及取消审计记录；确认查询本身零写入。保存脱敏 HTTP、数据库对照、执行提交、测试命令和隔离环境清理结果。

[PR #51 的 Story 2.8 主线验收](https://github.com/83985151/BMAD-Project/pull/51) 已证明真实管理员下架 HTTP、活动审计、报名失效及七表快照等底层取消链，但它没有调用 Story 4.1 的管理员全局列表/详情接口，不能替代上面这条证据。当前没有可核实的已执行记录，本 PR 不把它写成 PASS。

另：PR69 的 B 最终 APPROVE 回执在现有 PR API 归档中未定位到；只保留已合并事实和 B 的原修改意见/A 修复回复，不补造审批记录，也不据此推断代码缺陷。

## 二、Story 4.2：管理员操作记录查询

### 固定实现、B 的既有批准与后续增量

- PR72 固定实现：`3628231795443b988fcbf17d785246f40189f341`；合并提交：`c778781e4d4c71a2adccfd2254ef0a05a830f695`；见 [PR #72](https://github.com/83985151/BMAD-Project/pull/72)。
- B 已对固定实现正式 APPROVE，并在增量回复中明确两项补测已关闭、批准当前实现切片；同时明确“Story 4.2 继续 in-progress”，这不是整故事签收：[B 批准回执](https://github.com/83985151/BMAD-Project/pull/72#pullrequestreview-5986972896)、[B 增量复核](https://github.com/83985151/BMAD-Project/pull/72#issuecomment-7029224563)。
- PR72 查询专项：MVC 5/5；MySQL 8.4.13 隔离库 6/6、0 失败/错误/跳过；前端完整回归 28 个文件、330/330；构建 32 个模块；后端完整回归 508 项发现、229 项执行通过、279 项环境条件跳过、0 失败/错误。
- B 要求的 55 条同来源、同毫秒跨第 50 条页边界及 `to` 排除已在 PR72 内补齐并获 B 增量复核；`from` 包含边界也保留。**不重跑这组已批准的分页专项。**
- PR79 后，REGISTRATION 不再是“永远空结果”：真实管理员处置记录、独立 eventId 和 v2 游标已接入；PR80 对 Story 4.3 的正式签收仅作为对应增量证据，不能扩大为 Story 4.2 整故事签收：[PR #79](https://github.com/83985151/BMAD-Project/pull/79)、[PR #80](https://github.com/83985151/BMAD-Project/pull/80)。

### 逐 AC 证据映射

| AC | A 本次映射结论 | 固定证据入口与边界 |
| --- | --- | --- |
| AC1 关键字段可追踪 | EVIDENCE_MAPPED_FOR_B_REVIEW | 写入侧：`EventReviewMySqlTest.approvePersistsTrustedAuditAndUtcSnapshot`、`rejectResubmitSameContentKeepsHistoryAndInvalidatesOldReviewSnapshot`；下架侧：`EventCancellationProductionMySqlTest.mixedAndRepeat`、`historyAndAuditAndProjectionRollback`；真实 HTTP 下架与活动审计另见 PR51；读取侧：`AdminAuditRecordMySqlTest.preservesMultipleHistoryAndSourceSpecificDetail`。这些是不同隔离执行批次，不能写成同一次端到端批次。 |
| AC2 组合筛选、半开时间与复合游标 | ACCEPTED_IMPLEMENTATION_SLICE_EVIDENCE | PR72 的 55 条同毫秒跨页、`from` 包含/`to` 排除已获 B 正式增量复核；PR79 的 `auditV2MixedSourcesAndOldCursorRejected` 另证明混合来源与旧版本游标拒绝。各自绑定原版本/执行，不累加成一个新用例数。 |
| AC3 普通角色拒绝与字段最小披露 | TECHNICAL_EVIDENCE_AVAILABLE | `AdminAuditRecordMvcTest.authorizationPrecedesParsingAndReading`、`returnsMinimalListAndSourceSpecificDetails` 覆盖 401/403、先授权后读取及 snapshot/凭据/Session/CSRF/editToken/报名信息不披露；PR79 的真实 HTTP `authorizationAndCsrf` 与 `realAuditPrivacyAndNoReapply` 补充真实 Session/CSRF 范围。 |
| AC4 成功、回滚与查询结果一致 | EVIDENCE_MAPPED_FOR_B_REVIEW | 审核写入成功/失败：`EventReviewMySqlTest.approvePersistsTrustedAuditAndUtcSnapshot`、`auditInsertFailureRollsBackTransition`、`twoAdministratorsOnlyOneReviewCommits`；下架写入：`EventCancellationProductionMySqlTest.historyAndAuditAndProjectionRollback`、`registrationCancellationBothOrders`；查询读取：`AdminAuditRecordMySqlTest.committedHistoryIsVisibleButRollbackAndDuplicateConstraintFailureLeaveNoFalseRecord`。写服务测试与查询测试分批执行；查询专项的直接 SQL 回滚断言不单独冒充写服务全流程。 |
| AC5 REGISTRATION 真实处置兼容 | INCREMENT_EVIDENCE_AVAILABLE | `AdminRemediationHttpMySqlTest.realAuditPrivacyAndNoReapply`、`auditV2MixedSourcesAndOldCursorRejected` 覆盖真实管理员处置写入、审计查询、来源详情与 v2 排序/旧游标拒绝；PR79 真实 Boot/Session/MySQL 专项 22/22，PR80 完成 Story 4.3 对应 AC 签收。不能把 4.3 的局部签收等同 4.2 五条 AC 全部 ACCEPT。 |

### AC1 / AC4 的映射说明

B 在 2026-11-25 的矩阵要求 A 优先整理既有审核/驳回/下架写服务成功与回滚记录，再由 B 核对；本 PR 已按此要求列出真实测试类、方法和查询侧方法。具体含义：

- 审核成功写入由真实 `EventReviewService` MySQL 测试覆盖，包含可信操作者、服务端 UTC 时间和追加历史；审核审计插入失败测试断言生命周期回滚且无历史。
- 下架成功/失败由真实 `EventCancellationService` MySQL 测试覆盖，包含有效/已转正/候补失效、活动级审计、投影/历史故障回滚及竞争顺序。
- Story 4.2 查询 MySQL 专项验证多条 REVIEW/CANCELLATION 历史、来源专属详情，以及提交可见、回滚不可见、唯一约束失败不产生虚假记录。
- PR51 的真实 Boot/Session/CSRF 下架主线批次提供活动级审计和同批七表对照；PR79 的真实 Boot/Session/MySQL 批次提供 REGISTRATION 写入到 4.2 审计查询的 HTTP 证据。

因此 AC1/AC4 目前是**可供 B 集中判定的跨来源组合证据**，不是本 PR 新跑的一次“真实审核/驳回/下架 HTTP → 审计查询 HTTP”同批集成测试。若 B 认为 AC1/AC4 必须有同批链，只需在一次评审中指出具体动作和缺失断言；不得要求重跑已通过的 55 条分页专项、无关全量回归或让 C 重做 A 的故事。

## 三、请 B 一次性处理的事项

B：

1. 对 Story 4.1：按本矩阵接受 AC1、AC2、AC3、AC4、AC6 的既有技术证据；AC5/AC7 只保留上文那一条真实下架后全局列表/详情 HTTP + 同批 DB 对照链作为明确缺口。不要把底层 Story 2.8 下架通过或静态导航测试写成 AC5/AC7 通过。
2. 对 Story 4.2：集中核对 AC1/AC4 的写服务—查询映射；AC2 直接沿用 PR72 已批准的 55 条分页补证；AC3 沿用权限/隐私测试；AC5 采信 PR79/80 的真实 REGISTRATION/v2 增量。完成一次 AC 级结论并统一登记。
3. 不再向 A/C 询问已冻结的 4.1/4.2 契约，不要求 C 接替 A，不要求重复执行无关全量测试。若有实质阻断，请在本 PR 一次列明“AC 编号 + 具体证据矛盾/缺项 + 最小补证”，不要拆成多轮泛化核对。
4. 在 AC 证据正式签收前，两个故事均保持 `in-progress`；不要把本 PR 的文档整理视为整故事 APPROVE/DONE，也不要关闭 Q-05 或扩大为全项目 NFR 通过。

## 四、证据来源索引

- [B 的 2026-11-25 原始 AC 盘点](../B-final-acceptance-audit-20261125/story41-42-matrix.md)
- [Story 4.1 原始验证记录](../../story41-admin-global-events-local-results.md)
- [Story 4.2 原始验证记录](../../story42-admin-audit-local-results.md)
- [Story 2.8 主线真实 HTTP/数据库验收](../B-story28-main-acceptance/README.md)
- [Story 4.3 对 Story 4.2 的 REGISTRATION/v2 增量矩阵](../C-story43-signoff-20261123/signoff-matrix.md)
- [Story 4.3 真实 HTTP 22/22 摘要](../C-story43-remediation/http-delivery/summary.json)
- [PR69](https://github.com/83985151/BMAD-Project/pull/69) · [PR72](https://github.com/83985151/BMAD-Project/pull/72) · [PR79](https://github.com/83985151/BMAD-Project/pull/79) · [PR80](https://github.com/83985151/BMAD-Project/pull/80) · [PR51](https://github.com/83985151/BMAD-Project/pull/51)
