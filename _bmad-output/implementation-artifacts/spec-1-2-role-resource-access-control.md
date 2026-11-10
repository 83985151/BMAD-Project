---
title: 'Story 1.2 按角色与资源归属限制访问'
type: 'feature'
created: '2026-11-09'
status: 'done'
route: 'dispatch'
review_loop_iteration: 0
baseline_commit: 'e504c5d578e9ce16fdf9b609b80e94a4e7ebb37f'
context:
  - '{project-root}/project-context.md'
  - '{project-root}/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** Story 1.1 的认证主体只保留用户名和角色，数据库主键会丢失；项目尚无统一当前用户、角色授权和资源归属校验，前端也缺少角色与会话失效反馈。

**Approach:** 以数据库记录构造自定义 Principal，并提供可信 `CurrentUser`、集中角色检查和本人/社团归属检查；扩展 `/api/auth/me` 与 Vue 页面反馈，通过组件级和 MVC/单元测试证明身份不能由客户端伪造。

## Boundaries & Constraints

**Always:** 身份、角色和归属只来自服务端 SecurityContext/数据库；Java 内部 userId 为 `long`、JSON 为字符串；角色仅 `STUDENT`、`CLUB_MANAGER`、`ADMIN`；401=`AUTH_REQUIRED`、角色不足 403=`ACCESS_DENIED`、对象不存在或越权 404=`RESOURCE_NOT_FOUND`；Session、CSRF 和 HttpOnly 基线保持不变；社团归属不写入 Session。

**Never:** 不创建社团表、不增加 `app_user.club_id`、不修改 V1/V2、不实现 Story 1.3/1.4 或活动/报名/名单接口、不决定 Q-12 旧 Session 撤销时机、不以菜单隐藏替代后端授权。

## I/O & Edge-Case Matrix

| 场景 | 输入 / 状态 | 预期行为 | 错误处理 |
|---|---|---|---|
| 当前身份 | 已登录数据库 Principal | 返回 userId 字符串、username、role、status；无密码 | 错误 Principal/未登录为 401 |
| 角色校验 | 单角色或允许列表 | 仅列出的真实角色放行 | 不足为 403 |
| 本人资源 | 当前 userId 与 ownerUserId | 相等放行 | 不等为 404 |
| 社团资源 | 服务端解析出的可选 currentClubId | 同社团放行 | 缺失或不等为 404 |
| 前端恢复 | `/me` 返回 401/403 | 清除旧身份或显示无权提示 | 不保留上个用户数据 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/account/AccountRepository.java` -- 已提供数据库 userId、角色和状态，不改 V2。
- `backend/src/main/java/cn/edu/club/security/DatabaseUserDetailsService.java` -- 改为构造自定义数据库 Principal。
- `backend/src/main/java/cn/edu/club/security/AuthController.java` -- `/me` 统一返回 CurrentUser，登录响应沿用同一安全 DTO。
- `backend/src/main/java/cn/edu/club/security/SecurityConfig.java` -- 保留公共入口、认证和 CSRF，统一 401/403 JSON。
- `backend/src/main/java/cn/edu/club/security/` -- 新增角色/状态枚举、Principal、CurrentUserProvider、角色授权与归属检查、404 异常映射。
- `backend/src/test/java/cn/edu/club/security/` -- 覆盖 Principal、身份、角色、归属、伪造参数、401/403/404 和 Story 1.1 回归。
- `frontend/src/App.vue` -- 使用 `/me` 真实角色展示标签，处理 401/403，不提供未实现业务入口。
- `README.md`、`project-context.md`、Story 1.2、`sprint-status.yaml`、`docs/verification/` -- 记录真实契约、状态和原始验证结果，不标记故事 done。

## Tasks & Acceptance

**Execution:**
- [x] `backend/.../security` -- 建立数据库 Principal、CurrentUserProvider、角色与归属授权组件及统一异常响应。
- [x] `AuthController`/`SecurityConfig` -- 接入可信当前身份并保持登录、Session、CSRF 回归。
- [x] `backend/src/test/.../security` -- 覆盖三角色、真实 userId、伪造身份、401/403/404、本人和社团归属边界。
- [x] `frontend/src/App.vue` -- 展示三类角色中文标签，并在会话失效/无权时清理或提示。
- [x] 文档与证据 -- 更新运行契约和进行中状态，保存测试原始输出。

**Acceptance Criteria:**
- Given 无有效 Session，when 请求受保护当前身份，then 返回 401/AUTH_REQUIRED 且无受保护数据。
- Given 三类数据库账号，when 登录并读取身份或执行角色检查，then userId/role 来自数据库且伪造字段不能提权。
- Given 本人或社团资源检查，when owner/club 相同、不同或未分配，then 仅相同归属放行，其余统一 404。
- Given 页面恢复会话或收到拒绝，when 响应为 401/403，then 清除旧身份或显示明确提示，不展示未实现业务入口。
- Given Story 1.1 回归测试与构建命令，when 执行，then 实际结果被保存且失败/跳过如实记录。

## Implementation Notes

- 自定义 `AuthenticatedUser` 是唯一受信数据库 Principal；`CurrentUserProvider` 拒绝匿名和错误 Principal 类型。
- `AccessAuthorizer` 集中提供角色允许列表、本人资源和社团资源检查；无社团表阶段由未来服务端查询层提供 nullable currentClubId。
- 全量 Maven 测试 110 项：89 通过、21 跳过、0 失败、0 错误；前端 Vue 组件与反馈测试 7 项全通过，生产构建通过。21 项 MySQL 测试明确为跳过，不作为真实数据库验证通过。证据位于 `../../docs/verification/A-story-1.2/`。

## Verification

**Commands:**
- `mvn -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml test` -- 后端全量测试成功，MySQL 跳过项单独记录。
- `npm --prefix frontend run build` -- 前端生产构建成功。
- `./scripts/verify.ps1` -- 在适用时执行项目综合验证并保存原始输出。

## Review Triage Log

| 来源 | verdict / route | 证据与处理 |
|---|---|---|
| Blind Hunter：前端原始输出仅含 2 项 | medium / patch | 当前测试已有新增覆盖而证据过期；重新运行并保存 7 项 Vitest 真实输出。 |
| Blind Hunter：摘要误称 403 清除身份 | medium / patch | 实现与测试均保留当前认证身份；摘要已更正并说明受限操作停止、身份只来自服务端 Principal。 |
| Blind Hunter：后端证据仍为 104 项 | medium / patch | 新增 MVC 测试后旧总数失真；全量复跑并更新为 110 项。 |
| Blind Hunter：缺少现有入口权限表 | medium / patch | Story 已补当前真实认证入口、后续角色/本人/社团入口的服务端校验表。 |
| Blind Hunter：没有生产角色专属入口 | false / rejected | 冻结边界明确禁止提前实现 Story 1.3/1.4、活动、报名和名单接口；当前代码库无可安全复用的角色专属业务入口，创建占位生产接口反而伪造业务。权限组件由后续真实入口接入。 |
| Blind Hunter：角色菜单仅文本 | low / patch | 原导航缺少可操作项；加入指向当前真实账号身份区域的“账号与身份”入口，不虚构未实现业务。 |
| Blind Hunter：`requireSameClub` 未内置角色 | false / rejected | 角色与归属是刻意分离、可组合的检查；权限表明确业务入口必须先 `requireRole` 再解析服务端归属，避免在通用归属组件中擅自决定管理员/负责人业务规则。 |
| Blind Hunter：MVC 只测拒绝路径 | medium / patch | 已增加管理员角色、本人、同社团三条成功路径，防止“全部拒绝”仍通过。 |
| Blind Hunter：缺少伪造/过期凭据 HTTP 语义 | medium / patch | 已增加伪造 JSESSIONID、role、userId 的 HTTP 请求，验证统一返回 401/AUTH_REQUIRED；无有效 SecurityContext 即覆盖失效 Session 的服务端语义。 |
| Blind Hunter：文档将跳过项写成完整验证 | medium / patch | 摘要和 spec 明确 21 项 MySQL 测试为跳过，绝不作为真实数据库验证通过。 |
| Edge Case Hunter：空 resolver 导致 500 | medium / patch | `requireSameClub` 现对 null resolver 统一抛出 ResourceNotFoundException，保持 404 隐匿语义。 |
| Edge Case Hunter：前端证据与当前测试矛盾 | medium / patch | 与第一项同一证据文件但单独记录；已用当前 7 项组件测试覆盖重新生成。 |
| Verification Gap：页面只做源码正则检查 | medium / patch | 已改用 Vitest + Vue Test Utils + jsdom 挂载真实 App，模拟 `/csrf`、`/me`，验证三角色渲染、后续 401 清除身份、403 保留身份。 |

## Review Triage Log

| 来源 | verdict / route | 证据与处理 |
|---|---|---|
| Blind Hunter：前端原始输出仅含 2 项 | medium / patch | 当前测试已有新增覆盖而证据过期；重新运行并保存 7 项 Vitest 真实输出。 |
| Blind Hunter：摘要误称 403 清除身份 | medium / patch | 实现与测试均保留当前认证身份；摘要已更正并说明受限操作停止、身份只来自服务端 Principal。 |
| Blind Hunter：后端证据仍为 104 项 | medium / patch | 新增 MVC 测试后旧总数失真；全量复跑并更新为 110 项。 |
| Blind Hunter：缺少现有入口权限表 | medium / patch | Story 已补当前真实认证入口、后续角色/本人/社团入口的服务端校验表。 |
| Blind Hunter：没有生产角色专属入口 | false / rejected | 冻结边界明确禁止提前实现 Story 1.3/1.4、活动、报名和名单接口；当前代码库无可安全复用的角色专属业务入口，创建占位生产接口反而伪造业务。权限组件由后续真实入口接入。 |
| Blind Hunter：角色菜单仅文本 | low / patch | 原导航缺少可操作项；加入指向当前真实账号身份区域的“账号与身份”入口，不虚构未实现业务。 |
| Blind Hunter：`requireSameClub` 未内置角色 | false / rejected | 角色与归属是刻意分离、可组合的检查；权限表明确业务入口必须先 `requireRole` 再解析服务端归属，避免在通用归属组件中擅自决定管理员/负责人业务规则。 |
| Blind Hunter：MVC 只测拒绝路径 | medium / patch | 已增加管理员角色、本人、同社团三条成功路径，防止“全部拒绝”仍通过。 |
| Blind Hunter：缺少伪造/过期凭据 HTTP 语义 | medium / patch | 已增加伪造 JSESSIONID、role、userId 的 HTTP 请求，验证统一返回 401/AUTH_REQUIRED；无有效 SecurityContext 即覆盖失效 Session 的服务端语义。 |
| Blind Hunter：文档将跳过项写成完整验证 | medium / patch | 摘要和 spec 明确 21 项 MySQL 测试为跳过，绝不作为真实数据库验证通过。 |
| Edge Case Hunter：空 resolver 导致 500 | medium / patch | `requireSameClub` 现对 null resolver 统一抛出 ResourceNotFoundException，保持 404 隐匿语义。 |
| Edge Case Hunter：前端证据与当前测试矛盾 | medium / patch | 与第一项同一证据文件但单独记录；已用当前 7 项组件测试覆盖重新生成。 |
| Verification Gap：页面只做源码正则检查 | medium / patch | 已改用 Vitest + Vue Test Utils + jsdom 挂载真实 App，模拟 `/csrf`、`/me`，验证三角色渲染、后续 401 清除身份、403 保留身份。 |
