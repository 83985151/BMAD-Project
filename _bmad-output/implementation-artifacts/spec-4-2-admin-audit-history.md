---
title: 'Story 4.2 管理员审计记录查询'
type: 'feature'
created: '2026-11-19'
status: 'in-review'
route: 'dispatch'
review_loop_iteration: 1
baseline_commit: '5a0115f06e1d89590cd6fce7cdc2bb2f17f996bb'
context:
  - '{project-root}/project-context.md'
  - '{project-root}/docs/design/admin-audit-query-contract.md'
  - '{project-root}/_bmad-output/implementation-artifacts/epic-4-context.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** 管理员无法统一查询已真实提交的审核、驳回和下架历史，难以追踪谁在何时因何原因处理了哪个活动。

**Approach:** 基于 V7/V8 的两张追加历史表新增只读 ADMIN 列表与详情接口，以统一记录、固定复合排序和不透明游标查询，并增加管理员“操作记录”页面。

## Boundaries & Constraints

**Always:** 严格遵循 `docs/design/admin-audit-query-contract.md`；仅服务端 ADMIN 可读；来源只限 `event_review_history` 与 `event_cancellation_history`；固定 50 条，按时间降序、CANCELLATION 优先、来源 ID 降序；时间采用 UTC 毫秒和 `[from,to)`；BIGINT 用字符串；鉴权先于参数/recordId 解析；查询只读且保留多次历史。

**Never:** 不修改 V7/V8、Story 2.3/2.8 写入事务或旧历史；不新增迁移、回填、写接口或总数；不暴露 snapshot、凭据、Session/CSRF、编辑令牌或报名人信息；不读取学生报名历史冒充管理员处置；不实现 Story 4.3。

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| 统一列表 | EVENT 与任意合法筛选 | `records` 最多50条及可空 `nextCursor`，全部条件 AND | 无匹配200空列表 |
| 预留对象 | `objectType=REGISTRATION` | 当前固定返回空列表 | 不访问报名历史 |
| 参数边界 | 规范 ID、动作、带时区时间、游标 | `[from,to)` 且复合游标稳定续页 | 非法参数400，不放宽查询 |
| 详情 | `REVIEW:<id>` / `CANCELLATION:<id>` | 公共字段加 `opinion` 或 `publicReason` | 非法、未知、不存在统一404 |
| 权限 | 匿名、学生、负责人 | 查询前拒绝 | 401、403、403 |
| 并列时间 | 两来源同毫秒 | CANCELLATION 在 REVIEW 前，随后来源 ID 降序 | 翻页无重无漏 |

</frozen-after-approval>

## Code Map

- `backend/src/main/resources/db/migration/V7__event_review_history.sql`、`V8__event_cancellation_history.sql` -- 冻结数据来源与字段，只读不修改。
- `backend/src/main/java/cn/edu/club/event/EventReviewService.java`、`EventCancellationService.java` -- 现有状态与历史同事务写入语义；本故事不得改动。
- `backend/src/main/java/cn/edu/club/event/AdminGlobalEventService.java` -- 复用 ADMIN-first、规范 ID、UTC 毫秒和只读查询惯例。
- `backend/src/main/java/cn/edu/club/event/AdminAuditRecord*.java` -- 新增 Controller、Service、Repository、校验失败边界与统一 DTO。
- `frontend/src/components/AdminGlobalEvents.vue` -- 复用草稿/已提交筛选、失败页重试和安全文本展示模式，但不可复用其数组响应或 afterId。
- `frontend/src/App.vue` -- 增加 ADMIN“操作记录”页签并继续使用 `clubRequest` 身份处理。
- `scripts/Test-AdminAuditRecordsMySql.ps1` -- 随机隔离 MySQL 库专项，不接触日常数据库。

## Tasks & Acceptance

**Execution:**
- [x] `backend/src/main/java/cn/edu/club/event/AdminAuditRecord*.java` -- 实现统一 UNION 查询、复合游标、严格筛选、详情和最小披露。
- [x] `backend/src/test/java/cn/edu/club/event/AdminAuditRecordMvcTest.java` -- 覆盖权限、参数、字段、详情及无 snapshot 泄露。
- [x] `backend/src/test/java/cn/edu/club/event/AdminAuditRecordMySqlTest.java`、`scripts/Test-AdminAuditRecordsMySql.ps1` -- 验证多次历史、筛选、同毫秒排序、连续分页、只读及事务结果一致性。
- [x] `frontend/src/components/AdminAuditRecords.vue`、测试及 `App.vue` -- 实现筛选、游标分页、详情、空态、错误和同请求重试。
- [x] Story、Sprint、README 与本地验证记录 -- 仅记录实际执行结果和未完成项。

**Acceptance Criteria:**
- Given 真实审核、驳回和下架历史，when ADMIN 查询列表或详情，then 返回可信操作者、对象、动作、时间和原因且保留多次记录。
- Given 组合筛选、相同毫秒跨表记录和多页数据，when 连续查询或失败重试，then 固定顺序无重复遗漏并复用已提交筛选与同一游标。
- Given 回滚或竞争失败写入，when 查询历史并对照数据库，then 仅已提交成功动作存在记录，查询本身不改变任何业务数据。
- Given 非管理员或 `REGISTRATION` 预留查询，when 请求接口，then 权限正确拒绝或返回空结果，且不泄露敏感字段或报名历史。

## Implementation Notes

- 新增独立只读查询层，以 `UNION ALL` 合并 V7/V8 历史并在派生表上执行固定复合 keyset；未修改任何旧迁移或写事务。
- 前端保留草稿与已提交筛选快照；失败续页保持当前结果并以相同游标重试，复合 recordId 在详情 URL 中编码。
- MySQL 8.4.13 隔离专项验证基础 56 条跨表分页，并额外用 55 条同来源同毫秒 REVIEW 让复合游标页边界落在并列组内；明确插入恰好位于 `to` 的匹配记录验证半开区间排除。多次审核、同毫秒来源顺序、只读、直接事务提交/回滚及唯一约束失败后的查询一致性共 6/6 通过；不把它表述为重新验证旧写服务的完整竞争流程。

## Spec Change Log

## Review Triage Log

| Finding | Verdict | Evidence / action |
| --- | --- | --- |
| 极端 epoch 游标可能导致 500 | real | 已在解析时校验 MySQL DATETIME 范围并补 400 测试。 |
| from/to 超数据库范围可能导致 500 | real | 已校验 UTC 年份 1000–9999。 |
| UNION 外层筛选必然全表物化 | false | MySQL 8.4 支持派生条件下推；当前无性能失败证据，且本故事不新增索引迁移。 |
| 多个筛选字段无就地错误 | real | 已覆盖 action、actorUserId、from、to。after 无可编辑输入，保留总错误提示。 |
| 需要上一页或累积列表 | false | 冻结契约定义仅 `after` 的向前游标，不包含上一页。 |
| 空审核意见误显示公开原因 | real | 已按 REVIEW/CANCELLATION recordId 区分。 |
| MySQL 专项未调用真实写服务 | real | 修正文档与测试命名，不再声称重新验证 2.3/2.8 写流程。 |
| 唯一约束失败被称为并发竞争 | real | 修正为“重复记录受唯一约束拒绝”。 |
| 静态分页缺少跨请求插删快照 | false | 契约明确不提供跨请求快照；当前验证冻结复合顺序无重无漏。 |
| 最小披露测试仅检查 snapshot | real | 补凭据、Session/CSRF、编辑令牌、报名信息缺失断言。 |
| 前端缺少若干失败路径 | partial | 补全字段错误和新查询失败旧数据清理；身份失效由共享 `clubRequest` 既有测试覆盖。 |
| 应记录向前分页限制 | false | 这是冻结接口定义而非未披露缺陷，页面明确只提供“下一页”。 |
| 亚毫秒输入被静默截断 | real | 改为拒绝非毫秒精度并补 MVC 回归。 |
| 游标应绑定筛选哈希 | false | 冻结游标不包含筛选哈希；前端用已提交筛选续页和重试。 |
| 操作者应使用历史用户名 | false | 冻结契约明确展示当前用户名，历史表仅保存可信 actor ID。 |
| 新筛选失败仍显示旧结果 | real | 新查询开始即清空旧页；续页失败仍保留当前页。 |
| App 管理员入口缺少集成测试 | real | 新增 ADMIN 点击“操作记录”并验证首个请求的 App 测试。 |
| B 增量：同来源同毫秒未跨第 50 条边界 | medium | 已新增 55 条同毫秒 REVIEW，连续两页断言 ID 全序降序、无遗漏、无重复。 |
| B 增量：`to` 时刻没有匹配夹具 | medium | 已插入恰好等于 `to` 的同对象/动作/操作者记录并断言不返回。 |
| 未知查询参数应拒绝 | false | carried：冻结契约未要求拒绝未知参数，Spring 对未声明参数的忽略不改变已声明筛选语义。 |
| 重复查询参数应拒绝 | maybe-false | 契约未定义重复参数；本轮 B 固定范围不依赖该行为，没有证据表明正常页面会生成重复参数。 |
| 翻到下一页仍保留旧详情 | low | 现象可发生但不影响查询或提交；B 本轮只要求 MySQL 两项定向验证，不在此增量扩大前端范围。 |
| 前端代码应全部中文化 | low | 内部动作/对象代码是冻结契约的权威值，直接展示不会改变行为。 |
| 表格可访问性元数据不足 | low | 属展示改进，不影响本轮两项 MySQL 验收，未改动。 |
| AC4 使用直接 SQL 而非旧写服务 | real | carried：验证记录已明确限定为查询读取一致性，不宣称重验 Story 2.3/2.8 完整写流程。 |
| 只读断言只比较三张表计数 | false | 查询实现仅执行 SELECT，且服务标注只读事务；当前计数覆盖本故事可写业务来源。 |
| 最小披露应断言精确字段全集 | low | carried：已逐项断言冻结契约禁止的敏感类别不存在，DTO 仍为显式 record 字段。 |
| Epic context 缺少 Story 4.2 细则 | false | 冻结细则由 Story 与 `docs/design/admin-audit-query-contract.md` 管理，Epic context 不替代契约。 |
| Epic context 缺少迁移与测试证据守则 | false | AGENTS.md 与项目上下文仍明确约束迁移和不得伪造测试结果。 |
| 前端详情异常与畸形时间覆盖不足 | low | 不属于 B 本轮 MySQL 定向复核范围，现有共享请求层处理鉴权失败。 |
| 全量回归缺少持久原始日志 | false | 本地验证记录保存命令、计数与边界；MySQL 另保存脱敏机器摘要，未声称 CI 工件。 |
| MySQL 专项未进入普通 `verify.ps1` | false | 项目规范明确真实 MySQL 专项独立运行，普通 Maven 条件跳过不等于专项未执行。 |
| 前端六个筛选参数未全部断言 | low | 前端已统一遍历筛选对象生成参数；本轮不扩大为前端测试修订。 |
| CANCELLATION 详情前端分支未覆盖 | low | 后端来源专属字段已有验证，属于后续前端覆盖改进而非本轮 MySQL 缺口。 |
| 清理失败可能被原测试失败遮蔽 | low | 随机库本轮已成功删除；双重故障仅影响诊断信息，不影响两项验收结论。 |
| Epic context 删除异常处置刷新规则 | false | Story 4.2 是只读审计查询，不实施异常处置；该行为仍由后续 Story 4.3 冻结。 |

## Design Notes

列表 Repository 使用两张历史表 `UNION ALL` 成统一派生表，来源排序值固定为 CANCELLATION=1、REVIEW=0；复合键 `(occurredAt, sourceRank, sourceRecordId)` 按降序做 keyset。游标采用规范 Base64URL 编码并严格解析三个值，不接受客户端排序或单表 ID 游标。

## Verification

**Commands:**
- Maven 项目 `-gs/-s`，`-Dtest=AdminAuditRecordMvcTest test` -- 5/5 通过。
- `pwsh -NoProfile -File scripts/Test-AdminAuditRecordsMySql.ps1` -- MySQL 8.4.13 隔离专项 6/6 通过并删除随机库。
- `npm.cmd test -- AdminAuditRecords.test.js admin-audit-app.test.js` -- 6/6 通过。
- `npm.cmd test` -- 28 个文件、330/330 通过；`npm.cmd run build` -- 32 个模块构建通过。
- Maven 项目 `-gs/-s test` -- 508 项发现，229 项执行通过、279 项条件跳过，0 失败/错误。
