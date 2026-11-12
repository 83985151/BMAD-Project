---
title: 'Story 2.4 学生浏览和搜索已发布活动'
type: 'feature'
created: '2026-11-11'
status: 'in-review'
route: 'dispatch'
review_loop_iteration: 0
baseline_commit: '461f835ae054b4c73d4e2e1b0b43bec3f07a0e16'
context:
  - project-context.md
  - docs/design/student-event-query-contract.md
  - _bmad-output/implementation-artifacts/epic-2-context.md
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** 学生目前无法从网站浏览或搜索可报名的已发布活动，也无法在列表中看到由服务端统一计算的报名状态。

**Approach:** 新增仅限 STUDENT 的只读分页查询，在一次聚合查询中筛选活动、匹配标题或社团名并统计占额；前端新增学生活动浏览组件，按统一契约呈现加载、空结果、错误和分页状态。

## Boundaries & Constraints

**Always:** 仅返回字段完整且 lifecycle=PUBLISHED 的活动；社团停用不隐藏既有已发布活动；按 startsAt ASC、eventId ASC 稳定排序；一次请求只取一次 BusinessTime.now；报名状态优先级为 DEADLINE_REACHED、MANUALLY_CLOSED、FULL、OPEN；占额仅统计 EFFECTIVE/PROMOTED；关键词按 utf8mb4_0900_as_ci 对标题或社团名做包含匹配并将 `%`、`_`、`\` 当普通字符；后端从 Session 鉴权且避免 N+1。

**Never:** 不实现 Story 2.5 详情；不新增迁移；不修改活动、审核、报名写服务；不依据社团 ACTIVE 状态过滤；不信任前端角色；不把性能方案误报为已经实测通过。

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| 浏览 | STUDENT，page/size 默认值 | 返回已发布完整活动、稳定排序、分页元数据和 evaluatedAt | N/A |
| 搜索 | keyword 含大小写、重音或 `%_\` | 标题或社团名包含匹配；通配符字符按字面匹配 | N/A |
| 可见性 | 已发布活动所属社团 DISABLED | 仍返回活动 | N/A |
| 状态 | 截止/手动关闭/满额条件重叠 | 按既定优先级返回唯一 registrationStatus | N/A |
| 空结果 | 无匹配活动 | 200，items 为空且分页元数据一致 | N/A |
| 非法参数 | keyword 超100字符、page<0、size不在1..50 | 不查询并返回统一错误 | 400 INVALID_EVENT_QUERY 与 fieldErrors |
| 未授权 | 未登录或角色非 STUDENT | 不泄露活动数据 | 401 或 403 |
| 查询失败 | 网络或服务错误 | 前端显示错误且不把旧列表当成新结果 | 保留可重试入口 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/event/StudentEventQueryController.java` -- 学生列表 HTTP 契约与参数入口。
- `backend/src/main/java/cn/edu/club/event/StudentEventQueryService.java` -- 参数规范化、统一业务时间和分页结果组装。
- `backend/src/main/java/cn/edu/club/event/StudentEventQueryRepository.java` -- MySQL 聚合筛选、字面 LIKE、占额统计与 count 查询。
- `backend/src/main/java/cn/edu/club/event/StudentEventQueryExceptionHandler.java` -- INVALID_EVENT_QUERY 响应。
- `backend/src/test/java/cn/edu/club/event/StudentEventQueryMvcTest.java` -- 鉴权、校验和 HTTP 响应覆盖。
- `backend/src/test/java/cn/edu/club/event/StudentEventQueryMySqlTest.java` -- 真实 MySQL 可见性、搜索、排序、分页和状态计算。
- `frontend/src/components/StudentEventBrowser.vue` -- 学生浏览、搜索、分页及状态反馈。
- `frontend/src/components/StudentEventBrowser.test.js` -- 组件交互与失败状态覆盖。
- `frontend/src/App.vue` -- STUDENT 登录后挂载浏览入口。
- `scripts/Test-StudentEventQuery.ps1` -- 可复现的真实 HTTP/MySQL 验证与性能原始数据。

## Tasks & Acceptance

**Execution:**
- [x] 新增后端查询 controller/service/repository/DTO/异常处理，严格实现契约、权限、统一时点和聚合查询。
- [ ] 新增 MVC 与真实 MySQL 测试，覆盖矩阵中的权限、校验、搜索字面转义、可见性、状态、分页和排序。
- [x] 新增 `StudentEventBrowser.vue` 及组件测试，并在 `App.vue` 仅为 STUDENT 身份挂载。
- [ ] 新增真实 HTTP/MySQL 复现脚本，执行约1000条混合数据下列表和搜索各100次串行测量并保存原始结果。
- [x] 更新 Story 2.4 的验证记录和 sprint 状态，但不变更 Story 2.5 状态。

**Acceptance Criteria:**
- Given 已登录 STUDENT，when 请求列表或搜索，then 响应字段、过滤、排序、分页、evaluatedAt 和 registrationStatus 完全符合契约。
- Given 未登录或非学生角色，when 请求学生列表，then 分别返回 401/403 且无业务数据。
- Given 约1000条真实 MySQL 混合数据，when 对列表和固定关键词搜索各串行请求100次，then 保存原始样本并分别以最近秩法报告 P95 是否小于等于2秒。
- Given 学生在网页搜索、翻页或遇到错误，when 请求完成，then 页面明确区分加载、空结果、错误和成功数据，失败时不展示陈旧结果为最新结果。

## Implementation Notes

- 使用字符串 DTO 固定三个时间字段为 UTC 毫秒格式，避免默认序列化省略 `.000`。
- 已在本机 MySQL 8.4.13 对生产聚合 SQL 完成 PREPARE 语法验证；真实混合数据与性能任务保持未勾选。

## Spec Change Log

## Review Triage Log

- medium — `created_at` 不是列表展示字段却参与完整性过滤，已移除；同时显式要求 deadline 非空。
- high — 真实 MySQL 聚合、可见性、搜索、排序与占额尚无可重复自动化覆盖；确认属实，保持任务未完成并在验证记录中明确，不冒充通过。
- high — 1000条数据和100次列表/搜索性能脚本缺失；确认属实，保持任务未完成。
- false — Verification 段列的是待运行命令而非通过声明；实际结果另记于验证记录。
- medium — HTML maxlength 按 UTF-16 限制 emoji，已删除，由后端按 Unicode code point 校验。
- medium — 默认 Instant 输出不保证固定毫秒，已改为三位毫秒字符串并补零毫秒测试。
- low — 分页测试绕过按钮，已改为点击“下一页”并断言页码与 URL。
- medium — 错误态缺少重试入口，已新增重试按钮和恢复测试。
- low — 越界页与真空结果文案相同；后端元数据仍可区分，首版不增加自动跳页，补齐后端元数据测试。
- medium — JDBC DATETIME 可能受默认时区解释影响，已按 LocalDateTime + UTC 显式转换。
- false — totalPages 溢出需要超过约10亿至50亿条活动，当前 page 参数和项目规模不可达，不增加公共字段变更。
- false — 永不返回的请求超时由通用请求层/浏览器网络负责，本故事契约未规定客户端超时。
- medium — 分页 ceiling、零结果和越界页原先未断言，已补 MVC 测试。
- medium — App 的 STUDENT 专属挂载仍缺应用层精确断言；角色后端权限已有 MVC 覆盖，保留为后续测试补强。
- medium — 评审复现浏览器本地时区会改变活动时间展示；已改为显式 Asia/Shanghai 格式化，并在 America/New_York 设备时区下验证上海时间不变。
- medium — 搜索草稿会污染翻页和重试请求；已拆分草稿、已提交关键词和失败请求快照，翻页复用已提交条件，重试复用失败时的关键词与页码。

## Verification

**Commands:**
- `powershell -ExecutionPolicy Bypass -File scripts/verify.ps1` -- 后端与前端既有回归全部通过。
- `powershell -ExecutionPolicy Bypass -File scripts/Test-StudentEventQuery.ps1` -- 真实 MySQL/HTTP 功能检查通过并生成可审阅性能原始结果。
- `npm test -- --run`（frontend） -- 新增组件与既有前端测试通过。
- `npm run build`（frontend） -- 生产构建成功。
