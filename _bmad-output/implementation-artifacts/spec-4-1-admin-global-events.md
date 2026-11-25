---
title: 'Story 4.1 管理员全局活动查询'
type: 'feature'
created: '2026-11-19'
status: 'in-review'
route: 'dispatch'
review_loop_iteration: 0
baseline_commit: 'ebba26135bd1b71a3316eeb2f6ba1f44d0c8d62f'
context:
  - '{project-root}/project-context.md'
  - '{project-root}/_bmad-output/implementation-artifacts/epic-4-context.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** 管理员目前缺少跨社团、跨生命周期定位活动的统一入口，无法从全局活动数据快速进入既有违规活动下架流程。

**Approach:** 新增只读的管理员全局活动列表与详情接口和 Vue 管理页面，严格实现 PR #68 冻结的筛选、游标、字段与权限契约，并导航复用 Story 2.8 下架能力。

## Boundaries & Constraints

**Always:** 仅服务端真实 ADMIN 可访问；覆盖 ACTIVE/DISABLED 社团及全部原始生命周期；列表固定 `event_id ASC`、每页最多 100 条、BIGINT 以字符串输出、时间为 UTC ISO-8601 毫秒；筛选条件 AND 组合且关键词对标题/社团名 OR 匹配，通配符按普通字符处理；查询只读；Q-05、Q-16 保持项目级开放状态。

**Never:** 不复用学生仅 PUBLISHED 查询范围，不按负责人社团缩小范围；不返回报名、人数、审计、操作者或编辑令牌；不新增生命周期写接口、数据库迁移、4.2 审计查询或 4.3 异常报名处置；不复制审核或下架事务。

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| 全局列表 | ADMIN，组合筛选与 `afterId` | 返回最多100条升序摘要，未知生命周期和停用社团不遗漏 | 无匹配返回200空数组 |
| 关键词 | 空白、大小写、重音、`%_!` | 空白等同未传；大小写不敏感、重音敏感，特殊字符按字面匹配 | 超100个码点返回400 |
| 规范参数 | `clubId`、`afterId`、布尔及生命周期 | 仅接受冻结契约规定的格式 | 任一非法参数返回400，不降级为宽泛查询 |
| 管理详情 | 规范正整数活动ID | 返回摘要加正文和公开取消原因 | 非法或不存在统一404 |
| 权限 | 匿名、STUDENT、CLUB_MANAGER | 不返回管理数据 | 分别401、403、403 |
| 下架导航 | PUBLISHED 活动 | 进入既有 EventCancellation 并预选目标 | 非PUBLISHED不显示入口 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/security/AccessAuthorizer.java` -- Service 使用 `requireRole(ADMIN)`，不信任请求参数。
- `backend/src/main/java/cn/edu/club/event/EventCreationRepository.java` -- 复用 JDBC 映射、UTC 时间与 ID 游标惯例，但不复用其状态限定查询。
- `backend/src/main/java/cn/edu/club/event/StudentEventQueryRepository.java` -- 参考动态条件和 LIKE 转义；禁止继承仅 PUBLISHED 的范围。
- `backend/src/main/java/cn/edu/club/event/EventCancellationController.java` -- 已有下架写入口，保持不变。
- `frontend/src/App.vue` -- 增加管理员功能导航，继续通过 `clubRequest` 处理身份、CSRF 和错误。
- `frontend/src/components/EventCancellation.vue` -- 增加可选初始 eventId 以承接导航，不复制取消逻辑。
- `_bmad-output/planning-artifacts/club-event-registration/stories/4-1-admin-global-events.md` -- 冻结契约与工作拆解，只按真实进展勾选。
- `_bmad-output/implementation-artifacts/sprint-status.yaml` -- Story 4.1 唯一开发状态来源。

## Tasks & Acceptance

**Execution:**
- [x] `backend/src/main/java/cn/edu/club/event/AdminGlobalEvent*.java` -- 实现参数解析、ADMIN 授权、只读 Service、动态查询、列表/详情 DTO 与统一错误边界。
- [x] `backend/src/test/java/cn/edu/club/event/AdminGlobalEvent*Test.java` -- 覆盖 MVC 权限/字段/校验及真实 MySQL 筛选、分页、停用社团、未知状态和只读性。
- [x] `frontend/src/components/AdminGlobalEvents.vue`、`AdminGlobalEvents.test.js` -- 实现筛选、分页、详情、空态、错误和已发布活动下架导航。
- [x] `frontend/src/App.vue`、相关集成测试、`EventCancellation.vue` -- 接入管理员页签并安全预选目标活动，保持既有功能可用。
- [x] `README.md`、Story 文件、Sprint 状态及 `docs/story41-admin-global-events-local-results.md` -- 记录入口、真实命令、实际结果与未运行项。

**Acceptance Criteria:**
- Given 管理员和跨社团全生命周期数据，when 查询列表或详情，then 返回冻结字段、当前社团信息和稳定游标结果且不泄露敏感数据。
- Given 任意筛选组合和边界输入，when 发起查询，then SQL 语义、格式校验、错误状态和空结果符合 PR #68。
- Given 非管理员身份，when 直接请求接口，then 后端在查询前拒绝且不扩大既有学生或负责人可见范围。
- Given 已发布活动，when 从全局页面进入下架，then 复用现有取消接口、资格、If-Match、报名失效、事务与审计逻辑。

## Implementation Notes

- 新增独立的管理员查询 Controller、只读 Service 和 JDBC Repository；现有审核、学生查询、负责人查询及下架写服务均未改动。
- 关键词 SQL 使用 `utf8mb4_0900_as_ci` 与 `ESCAPE '!'`，实现大小写不敏感、重音敏感及 `%`、`_`、`!` 字面匹配。
- 管理员前端改为功能页签；从全局活动导航到既有下架组件时只传入初始活动 ID，不复制写流程。
- MySQL 专项第一次因夹具社团名同时包含特殊字符导致断言错误；修正夹具后在 MySQL 8.4.13 隔离库 3/3 通过。
- 复核后补齐鉴权先于详情 ID 解析、Unicode 空白、已提交筛选快照、失败分页重试、下架目标清理及 App 级导航回归；完整回归再次通过。

## Spec Change Log

## Review Triage Log

| Finding | Verdict | Resolution / Evidence |
| --- | --- | --- |
| 非法详情 ID 在鉴权前返回 404 | confirmed | ID 解析移入已执行 `requireRole(ADMIN)` 的 Service；MVC 覆盖匿名 401、非管理员 403。 |
| 管理查询另造错误码 | confirmed | 改为现有结构的 `INVALID_EVENT_INPUT`，保留字段错误。 |
| `String.strip()` 未覆盖全部 Unicode 空白 | confirmed | 使用 `isWhitespace` + `isSpaceChar` 按码点裁剪；MVC 覆盖 NBSP、FIGURE SPACE、NNBSP。 |
| 翻页读取筛选框草稿 | confirmed | 分离 draft/submitted；分页只复用已提交筛选。 |
| 下一页失败会污染游标或列表 | confirmed | 游标仅按当前成功页计算，失败后可用同一游标重试；前端回归覆盖。 |
| 手动进入下架页残留全局列表目标 | confirmed | 普通下架页签显式清空初始目标；App 集成测试覆盖。 |
| 缺少全局列表到下架组件集成验证 | confirmed | 新增 App 级导航测试，验证预选及后续清理。 |
| MySQL 只读验证仅比较行数 | confirmed | 改为查询前后完整业务列快照比较。 |
| 隔离库创建失败仍执行删除 | confirmed | 增加 `databaseCreated` 守卫，仅删除本次成功创建的随机库。 |
| 组件缺少恰好 100 条与失败重试边界 | confirmed | 100 条显示下一页及失败后同游标重试已覆盖。 |
| 列表没有上一页 | rejected | 冻结契约只要求 `afterId` 向后游标，不要求上一页。 |
| MySQL 专项未走真实 HTTP 授权 | accepted-risk | HTTP 权限由 MVC 验证，真实 MySQL 专项用于 SQL/分页/只读；证据不将其表述为端到端 HTTP。 |
| 未重跑真实下架写入后查询 | accepted-risk | Story 2.8 写服务未修改；仍明确记录为未运行，不把导航测试冒充真实写入联调。 |
| 生命周期尾随空格会被 MySQL 比较忽略 | medium | 输入拒绝首尾 Unicode 空白，SQL 同时使用 `BINARY` 严格比较；真实 MySQL 回归覆盖 `PUBLISHED ` 不命中，未知生命周期读取保持不变。 |
| 重复点击当前下架页签会重建组件并丢失原因 | medium | 当前已在下架页时直接保持组件；仅从其他页手动进入时清空旧预选目标，集成测试覆盖原因保持。 |
| 预选导航测试不能证明第二个目标贯穿提交 | medium | 改用两个活动和按 URL 区分的详情，断言第二项详情请求、展示及取消提交 URL。 |

## Verification

**Commands:**
- Maven 3.9.9（项目 `-gs/-s`）完整 `test` -- 498 项发现，224 项执行通过，274 项条件跳过，0 失败/错误。
- `npm test -- --run`（`frontend`）-- 前端完整测试通过。
- `npm run build`（`frontend`）-- 生产构建通过。
- `pwsh -NoProfile -File scripts/Test-AdminGlobalEventsMySql.ps1` -- MySQL 8.4.13 隔离库 3/3 通过并删除随机库。
- `pwsh -NoProfile -File scripts/Test-EventCancellationCloseout.ps1 -MySqlHome '<MySQL8.4目录>' -Story41EvidenceOnly` -- 2026-11-25 真实 Boot/Session/CSRF + MySQL 8.4.13 定向 1/1 通过；同批证明管理员下架成功、全局列表/详情与已提交数据库一致，并且两次 GET 前后七张相关业务表逐行不变。证据见 `docs/verification/A-story41-ac5-ac7-20261125/`，等待 B 复核，故事状态暂不提前改为 done。
