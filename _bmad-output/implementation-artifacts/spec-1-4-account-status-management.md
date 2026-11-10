---
title: 'Story 1.4 管理员维护三类账号状态'
type: 'feature'
created: '2026-11-10'
status: 'done'
route: 'dispatch'
review_loop_iteration: 0
baseline_commit: 'b2bfbde43f389a2cdc1c91c3e4688323dac12c1b'
context:
  - '{project-root}/project-context.md'
  - '{project-root}/_bmad-output/implementation-artifacts/epic-1-context.md'
  - '{project-root}/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** 当前账号只在登录时检查状态；管理员没有安全的账号状态管理接口，停用后已建立的 Session 仍可能继续使用。

**Approach:** 为 ADMIN 提供账号列表和状态修改页面/API，在数据库事务内保护管理员可用性，并在停用提交后撤销目标账号全部会话；前端仅展示服务端返回的无凭据账号数据。

## Boundaries & Constraints

**Always:** 仅 ADMIN 能访问 `/api/admin/accounts`；列表/响应只含 userId、username、role、accountStatus；更新请求仅含目标状态，目标仅 ACTIVE/DISABLED，重复设置成功 no-op；禁止自停用和停用最后一名 ACTIVE ADMIN；状态与管理员数量在事务/锁内重新读取；停用提交后撤销所有目标 Session，旧 GET 与旧 CSRF POST 返回 401/AUTH_REQUIRED；重新启用不恢复旧 Session；登录登记会话后重新检查 ACTIVE；后端不信任 role/userId 参数。

**Never:** 不新建数据库迁移、不添加 session_version 或分布式会话，不改角色/密码/用户名，不实现社团、活动、报名或审计业务，不中断已通过安全过滤器的在途请求。

## I/O & Edge-Case Matrix

| 场景 | 输入 / 状态 | 预期行为 | 错误处理 |
|---|---|---|---|
| 管理账号 | ADMIN GET | 返回三角色账号且无密码字段 | 非 ADMIN 403 |
| 修改状态 | ADMIN PATCH `{"accountStatus":"DISABLED"}` | 事务更新且返回安全 DTO | 非法值 400、不存在 404 |
| 管理员保护 | 自己或最后一名 ACTIVE ADMIN 停用 | 数据不变 | 409 明确业务码 |
| 会话撤销 | 停用提交后旧 Session 请求 | 先失效并返回 401 | 旧 CSRF POST 不得先返回 403 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/account/AccountRepository.java` -- 扩展安全列表、锁定查询、状态更新和 ACTIVE ADMIN 统计；不暴露 passwordHash 到管理 DTO。
- `backend/src/main/java/cn/edu/club/security/{SecurityConfig,AuthController,DatabaseUserDetailsService}.java` -- 接入 SessionRegistry、并发登录复核、过期会话优先于 CSRF 的 401 处理、登出清理。
- `backend/src/main/java/cn/edu/club/security/{CurrentUserProvider,AccessAuthorizer,SecurityExceptionHandler}.java` -- 复用可信 ADMIN 授权并新增账号管理业务错误映射。
- `backend/src/main/java/cn/edu/club/account/` -- 新增 AccountAdministrationService/Controller 与安全 DTO，承载事务和 after-commit 撤销。
- `frontend/src/App.vue` -- ADMIN 专用账号管理区，调用真实 API，学生/负责人无可用入口。
- `backend/src/test/java/cn/edu/club/account/`、`backend/src/test/java/cn/edu/club/security/` -- 覆盖关键状态、越权、管理员保护和会话失效；真实 MySQL 条件不具备时如实跳过。

## Tasks & Acceptance

**Execution:**
- [x] `AccountRepository`、账号管理 service/controller -- 定义 `GET /api/admin/accounts` 与 `PATCH /api/admin/accounts/{userId}/status`，实现锁内状态更新、幂等、管理员保护和安全 DTO。
- [x] `SecurityConfig`、认证/会话组件 -- 用 SessionRegistry 登记、撤销和清理会话，让过期 Session 在 CSRF 前统一 401。
- [x] `App.vue` -- 为 ADMIN 渲染列表、状态动作、刷新和错误提示；其他角色没有管理操作。
- [x] 后端/前端测试 -- 覆盖列表无凭据、越权、状态边界、Session 撤销和关键回归，不将不可用 MySQL 并发验证伪称通过。
- [x] `README.md`、`project-context.md`、Story/sprint/verification -- 固定接口契约、运行方式、真实证据和 review 状态。

**Acceptance Criteria:**
- Given ADMIN 已登录，when 查询或改变三角色账号状态，then 返回安全 DTO、持久化正确且 no-op 成功。
- Given 非 ADMIN 或伪造请求字段，when 调用管理接口，then 服务端拒绝且状态不变。
- Given 管理员保护条件，when 尝试自停用、最后管理员停用或并发停用，then 始终保留至少一名 ACTIVE ADMIN。
- Given 停用提交，when 目标旧 Session 请求 GET/POST，then 均为 401；回滚不撤销，重新启用不复活旧 Session。

## Implementation Notes

接口契约在本规格固定：列表 `GET /api/admin/accounts`；状态更新 `PATCH /api/admin/accounts/{userId}/status`，请求体 `{"accountStatus":"ACTIVE|DISABLED"}`，成功返回安全账号 DTO。

## Verification

**Commands:**
- `C:\Users\lenovo\Documents\Codex\apache-maven-3.9.9\bin\mvn.cmd -gs tools/maven-central-settings.xml -s tools/maven-central-settings.xml -f backend/pom.xml test` -- 关键与全量后端测试通过，跳过如实记录。
- `npm --prefix frontend test` -- 前端组件测试通过。
- `npm --prefix frontend run build` -- 生产构建通过。

**2026-11-10 评审修订：** 同一浏览器连续登录会移除 Session ID 轮换前的 Registry 登记；补审后的登录、账号授权和 Session 清理针对性后端 18/18 通过。隔离 MySQL 8.4.13 的 `AccountDatabaseMySqlTest` 12/12 实际执行、0 跳过，覆盖真实事务回滚后账号与旧 Session 保持有效、停用提交夹在认证与新 Session 登记之间不遗留可用 Session，以及管理员并发至少一次停用成功且最终恰好保留一名 ACTIVE ADMIN。完整隔离运行 205 项、0 失败/错误，58 项其他模块的环境开关测试跳过。

## Final Review and Merge

- Pull request: [#18](https://github.com/83985151/BMAD-Project/pull/18), merged into `main` on 2026-11-10.
- Final source commit: `95b9284f62f210f59704ad82bd14f856d5c94d2d`; merge commit: `d5cef34433deb34f61e0c7a88986976c1a495355`.
- Reviewer B submitted **APPROVED** after rechecking the final fixes. The final review found no merge-blocking issue.
- Independent final review verification: full backend run 208 total (150 passed, 58 environment-gated skipped, 0 failures/errors); `AccountDatabaseMySqlTest` 12/12 executed; targeted backend 18/18 and real HTTP container probes 2/2 passed.
- Frontend was unchanged in the final review round; the previously reviewed 22 frontend tests and production build remained the applicable evidence. The separate run recorded in `docs/verification/A-story-1.4-review-fixes.md` records its own frontend/backend/MySQL results.
- No production database migration was executed. Story 1.4 is complete against its recorded acceptance scope; this does not claim whole-project NFR completion.

## Review Triage Log

| verdict | finding | evidence / route |
|---|---|---|
| false | 进程重启会恢复已撤销 Session | HttpSession 本身同为进程内状态；重启后服务端不存在原 Session。首版进程内 Registry 是冻结约束。 |
| false | 多实例无法跨节点撤销 | 规格明确首版单体、进程内 SessionRegistry，不承诺分布式会话。 |
| false | afterCommit 撤销异常会留下会话 | 当前撤销仅操作 ConcurrentMap-backed SessionRegistry，审查未证明可达异常；分布式可靠投递被明确排除。 |
| false | 未知 JSON 字段应拒绝 | 契约要求后端不信任伪造身份字段；忽略 `role` 不会改变身份或状态目标，并未要求未知字段 400。 |
| low | 恢复 ADMIN Session 后不自动加载账号 | 真实但不影响授权或数据正确性，页面提供明确刷新动作；不在本轮复核要求内，拒绝扩大改动。 |
| false | 停用按钮缺少确认或预禁用 | 规格未要求确认，且禁止自停用/最后管理员由后端权威执行。 |
| false | V5 对既有活动的迁移路径 | 来自已合并 main 的 Story 1.3，不属于 PR #18 相对 main 的变更。 |
| false | 可向停用社团新增负责人归属 | 来自已合并 main 的 Story 1.3，不属于本故事改动。 |
| false | RegistrationWriteService 缺生产适配器 | 来自已合并 main 的报名工作，不属于本故事改动。 |
| low | 验证文档仍写 23 项跳过 | 最新运行是 58 项，已直接修正文案。 |
| false | Story 1.3 规格状态矛盾 | 来自已合并 main 的其他故事文件，不由本轮改写。 |
| false | README 与 Epic 1 状态矛盾 | 审查引用的是 main 合并历史文本；PR #18 当前状态以 sprint-status 和 PR 为准。 |
| false | PR #18 混入 Story 1.3/报名实现 | 它们来自合入的 origin/main；GitHub PR 相对 main 不包含这些既有提交。 |
| medium | `isExpired` 两次查询存在清理竞态 | 两次读取之间条目可被移除；已改为单次读取局部变量。 |
| false | afterCommit 需要重试/outbox | 同上，未证明当前进程内操作的可达失败，且 outbox/迁移超出冻结边界。 |
| false | 额外 role 字段被接受 | 额外字段不会成为身份依据，服务端 Principal 和目标路径仍为唯一可信来源。 |
| medium | 缺少 `isActive=false` 的登录后置复核测试 | 删除该分支原测试仍可通过；已补 401、Session 失效和 Registry 清理断言。 |
| medium | 账号列表 ADMIN 授权缺执行级测试 | 已补服务层 ADMIN 调用、安全 DTO，以及非 ADMIN 拒绝且 Repository 不执行的测试。 |
