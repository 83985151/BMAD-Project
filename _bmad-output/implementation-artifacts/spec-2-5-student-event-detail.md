---
title: 'Story 2.5 学生查看活动详情与权威状态'
type: 'feature'
created: '2026-11-12'
status: 'review'
route: 'dispatch'
review_loop_iteration: 0
baseline_commit: '0bfccab94520017c8dfafee48d3ed3bfe943545f'
context:
  - project-context.md
  - docs/design/student-event-query-contract.md
  - _bmad-output/implementation-artifacts/epic-2-context.md
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** 学生能浏览活动列表，但无法查看完整活动内容、真实占额、剩余名额及服务端权威报名状态，也不能从详情返回原搜索位置。

**Approach:** 在现有学生查询体系中新增只读详情聚合接口，并用组件状态切换实现列表到详情导航；列表与详情共用可见性、占额和状态计算口径，前端只展示后端结果。

## Boundaries & Constraints

**Always:** 详情仅限 STUDENT；无效ID、不存在及非 PUBLISHED/字段不完整活动统一返回404 RESOURCE_NOT_FOUND；停用社团的已发布活动仍可见；一次聚合查询只统计 EFFECTIVE/PROMOTED；remainingCapacity=max(0,capacity-occupiedCount)；每次请求只取一次 BusinessTime.now，并按 DEADLINE_REACHED、MANUALLY_CLOSED、FULL、OPEN 计算；UTC毫秒响应在页面显式按 Asia/Shanghai 展示；返回列表保留已提交关键词和页码。

**Never:** 不实现报名写入、本人报名历史或 Story 2.6+；不返回名单、审核或审计信息；不新增迁移；不修改 B 的活动写服务或 C 的报名写服务；不把 PREPARE 或 mock 测试冒充真实 MySQL/性能通过；不因本故事把2.4标记完成。

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| 可见详情 | PUBLISHED 且字段完整 | 返回契约全部字段、真实占额、剩余名额和 evaluatedAt | N/A |
| 空报名 | 无 registration_current | occupiedCount=0，remainingCapacity=capacity | N/A |
| 状态边界 | now 在截止前/等于/之后，或关闭/满额 | 严格按既定优先级返回状态 | N/A |
| 占额集合 | 五种报名状态并存 | 仅 EFFECTIVE/PROMOTED 计数 | N/A |
| 停用社团 | club DISABLED、活动 PUBLISHED | 详情仍可访问 | N/A |
| 隐藏资源 | 无效ID、不存在、待审、驳回、取消、字段不完整 | 不泄露差异 | 404 RESOURCE_NOT_FOUND |
| 权限 | 未登录/非学生 | 不返回详情 | 401/403 |
| 页面导航 | 从搜索结果第N页进入并返回 | 恢复原关键词、页码和列表数据 | N/A |
| 页面失败 | 请求失败或404 | 区分失败/不存在并可返回列表 | 不自行推断报名资格 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/event/StudentEventQueryController.java` -- 增加正整数 eventId 详情入口并统一404。
- `backend/src/main/java/cn/edu/club/event/StudentEventQueryService.java` -- 增加 Detail DTO，复用 format/status 并计算剩余名额。
- `backend/src/main/java/cn/edu/club/event/StudentEventQueryRepository.java` -- 增加内容字段与占额聚合的单行可见详情查询。
- `backend/src/test/java/cn/edu/club/event/StudentEventQueryMvcTest.java` -- 覆盖权限、404、字段、时间边界和状态优先级。
- `backend/src/test/java/cn/edu/club/event/StudentEventQueryMySqlTest.java` -- 在隔离 MySQL 覆盖真实占额、状态排除、停用社团和不可见资源。
- `frontend/src/components/StudentEventBrowser.vue` -- 发出详情选择事件，并保持列表查询状态。
- `frontend/src/components/StudentEventDetail.vue` -- 展示完整详情、上海时间、加载/失败/404和返回入口。
- `frontend/src/components/StudentEventBrowser.test.js`、`StudentEventDetail.test.js` -- 覆盖导航、状态保留、跨时区与后端权威显示。
- `docs/design/student-event-query-contract.md`、`README.md`、验证记录及 sprint status -- 同步实施状态、启动测试说明与真实结果。

## Tasks & Acceptance

**Execution:**
- [x] 后端 Controller/Service/Repository -- 实现详情聚合、统一可见性404及共享状态口径。
- [x] 后端 MVC 与隔离 MySQL 测试 -- 覆盖矩阵全部后端行为，真实执行并保存结果。
- [x] 前端 Browser/Detail 组件及测试 -- 实现详情切换、完整字段、上海时间和原列表恢复。
- [x] README、契约实施记录、Story 2.5 验证记录、sprint-status -- 记录真实命令和未完成性能边界。
- [x] 完整回归、构建、提交分支并创建由 B 评审的 PR，不合并。

**Acceptance Criteria:**
- Given 学生访问可见活动，when 请求详情，then 一次服务端时点下返回契约全部字段且占额、剩余名额、状态与真实数据库一致。
- Given 隐藏或不存在活动，when 直接请求详情，then 始终返回相同404且不泄露内容。
- Given 学生从带关键词的第N页进入详情，when 返回列表，then 原已提交关键词、页码和列表仍在。
- Given 前端设备位于任意时区，when 展示详情时间，then 明确按 Asia/Shanghai 展示且不根据本地时间重新判断状态。
- Given 约1000条真实 MySQL 数据，when 详情HTTP串行请求100次，then 保存原始耗时、失败数和最近秩P95，并如实报告是否≤2秒。

## Implementation Notes

- 详情查询通过一条聚合 SQL 获取活动、社团和有效占额，不过滤停用社团。
- 列表与详情复用同一状态优先级；详情一次请求仅取一次 `BusinessTime.now()`。
- 前端采用同组件内状态切换，返回时不重新创建列表组件，因此保留已提交关键词、页码和结果。
- 真实 MySQL 功能测试由脚本创建/清理随机隔离库；三组真实 HTTP P95 未执行并明确保留。

## Spec Change Log

## Review Triage Log

- 2026-11-12 三路独立复核：后端无发现；前端与验证复核提出稳定无障碍标题、上海时区评估时间、真实翻页导航测试、随机库脚本、超额剩余名额及文档状态问题，均已修正并针对性复测。

## Verification

**Commands:**
- `pwsh -NoProfile -ExecutionPolicy Bypass -File scripts/Test-StudentEventQueryMySql.ps1` -- 创建并清理随机隔离库，执行真实 MySQL 功能测试并保存脱敏摘要；三组 HTTP 性能仍待联合验收。
- `C:\Users\lenovo\Documents\Codex\apache-maven-3.9.9\bin\mvn.cmd ... test` -- 后端完整回归和隔离 MySQL 测试通过。
- `npm.cmd test -- --run --maxWorkers=1` -- 前端完整测试通过。
- `npm.cmd run build` -- 前端生产构建成功。

**Observed results (2026-11-12):** 后端完整回归282项（失败0、错误0、跳过109）；Story 2.5 MVC 10/10；隔离 MySQL 3/3；前端完整109/109；生产构建成功。完整后端中的条件 MySQL 组默认跳过，Story 2.5 的3项另由隔离脚本显式启用并通过。性能验收未执行。

**Delivery:** 提交 `8d74dd4` 已推送，PR #32 已创建并请求 B（Ran0615）评审；未合并。
