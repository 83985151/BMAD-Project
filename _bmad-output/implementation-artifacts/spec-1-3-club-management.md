---
title: 'Story 1.3 管理员维护社团及负责人归属'
type: 'feature'
created: '2026-11-09'
status: 'done'
route: 'dispatch'
baseline_commit: '017b0b7cce36e83b4eaaaab75bee5e60ea8957ce'
review_loop_iteration: 0
context: ['{project-root}/docs/design/club-management-contract.md']
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** Q-11 和我负责 Story 1.3/P1 已获 A 明确决定，工程仍缺社团管理。

**Approach:** 实现管理员维护社团、负责人归属的数据库、事务服务、页面/API和测试；按已确认契约接 A 身份能力，不复制认证。先完成不依赖 A 的存储服务，再完成身份接入和页面联调。

## Boundaries & Constraints

**Always:** 单 CLUB_MANAGER 最多一社团；名称 trim 后1–100字符、不区分大小写全局唯一且停用仍占用；简介最多1000字符。归属下次请求从数据库读取，不写 Session。软停用保留关联、已有活动和报名；保留既定取消/递补和负责人读权限，禁止新业务及负责人写操作。角色沿用 CLUB_MANAGER，不新增或迁移为 ORGANIZER，保留现有用户ID/密码/状态。V1–V3不改，C的V4不占用；拟V5须核对编号并等待V4进入迁移链后才应用长期开发库。

**Never:** 物理删除、恢复入口、代写报名/活动状态、复制 A 的 CurrentUser/会话解析、把模拟身份算真实联调、直接在 main 开发。

## I/O & Edge-Case Matrix

| 场景 | 输入/状态 | 结果 | 拒绝语义 |
| --- | --- | --- | --- |
| 管理员维护 | 合法名称/简介、存在的负责人 | 提交持久化，刷新一致 | 非法字段400，重名409 |
| 分配及调离 | CLUB_MANAGER存在，可未分配 | 同事务更新唯一归属，下一请求生效 | 账号/社团不存在404，错误角色拒绝且原归属保留 |
| 停用 | 已有社团及关联 | 状态停用，数据及历史保留 | 写业务409 CLUB_DISABLED，已有读权限保留 |
| 越权 | 匿名/错误角色/非本人社团 | 无写入、不泄露资源 | 401/403/统一404，沿用A契约 |
| 失败及并发 | 同名并发、归属并发、数据库异常 | 唯一约束及事务串行保护，不留半更新 | 可辨识冲突，整体回滚 |

</frozen-after-approval>

## Code Map

- `backend/src/main/resources/db/pending/`：暂存待启用V5，不被普通启动加载；不修改历史迁移，C的V4已合并main。
- `backend/src/main/java/cn/edu/club/club/`：新增社团及归属存储、事务服务、内部查询与管理员API。
- `backend/src/main/java/cn/edu/club/account/DevelopmentAccounts.java`：新增迁移后的开发角色兼容；旧ID/摘要不变。
- `backend/src/main/java/cn/edu/club/security/`：仅接A提供的身份/授权实现，不抢写；A的360531abb85a2d987c065b02ff1a6779b527e512已获B同意；本地接入，远程main尚未出现合并记录。
- `frontend/src/App.vue`、`frontend/src/components/ClubManagement.vue`：管理员入口、列表及维护表单，保留登录流程和CSRF。
- `backend/src/test/java/cn/edu/club/club/`、`scripts/Test-ClubManagement.ps1`：隔离MySQL及HTTP/权限测试。

## Tasks & Acceptance

- [x] 实现V5及内部服务、归属唯一约束、统一冲突和回滚；V4已进入main，V5核对编号后进入默认链。
- [x] 接A身份/权限接口，实现管理员API及页面。
- [x] 运行真实MySQL、并发/越权/回滚、前端构建及真实登录联调；保存脱敏证据。
- [x] 同步故事/冲刺/README；代码准备提交C评审，C正式评审及团队done仍待。

Given 合法管理员输入，When 保存并刷新，Then 真实数据库结果一致。
Given 非管理员或失败更新，When 调用接口，Then 被拒绝或整体回滚，原关系不变。
Given 归属变更或停用已提交，When 下一请求访问，Then 使用最新归属并区分停用读写。

## Implementation Notes

- 维护人：谭园园（角色B）；分支 feat/B-club-management，基线 e504c5d578e9ce16fdf9b609b80e94a4e7ebb37f。业务决定来自用户转述A对PR11的明确回复。
- 已同步决策/故事准备记录；源码未开始。A身份实现、C的V4合并是接入依赖，不再作为Q-11业务待确认问题。

## Verification

隔离MySQL验证迁移及回滚、并发和引用保留；真实身份HTTP检查401/403/404/CSRF；前端构建和页面维护/刷新检查。普通构建跳过数据库测试不得算通过；本轮尚未执行这些新功能检查。

- 用户于本轮明确回复“批准并继续”；已重新读取磁盘规格，冻结意图保持原样，开始实施。


### 本轮实施续记

- 已落地 ClubRepository/ClubService/ClubFailure、待启用V5、开发账号角色兼容及隔离测试脚本。V5移出默认迁移目录，避免未合并V4时误升级长期库；隔离测试显式加载db/pending。待启用目录不是已发布迁移链。
- 独立实施任务返回后，复核修正了停用后改名释放名称的问题，并补充新角色下初始化幂等测试。历史账号测试仍验证正式V1–V3链，不改成未经正式启用的V5结果。
- A的CurrentUserProvider及统一授权实现尚不存在，本轮不复制认证、不伪造身份，不创建无法验证权限的HTTP/页面入口。管理员端到端验收和所有矩阵HTTP行仍待真实依赖；规格保持in-progress，故事不进入review/done。


### 2026-11-10 阶段性复核及验收审计

- 三个独立复核层已返回：边界检查无新增发现，盲审9项、验证缺口1项；逐项处置见下表。针对存储实现复核，不表示完整Story1.3已进入评审。
- 本轮112项中91项实际执行通过、21项其他数据库测试跳过，其中14项社团真实MySQL测试均通过；证据为docs/verification/club-management-storage-checks.json。前端源码未改，前期构建通过。
- 矩阵审计：持久化、字段、重复名称、角色目标校验、软停用、事务回滚、归属读取和并发锁均有存储测试；HTTP 401/403/404/CSRF、管理员页面及刷新、A统一身份/权限接入尚未覆盖，因为依赖代码尚未交付。不得把内部服务错误码测试当成真实HTTP权限验收。
- V4+V5完整链、存量活动真实归属迁移、C正式交叉评审仍待；规格和故事保持in-progress。业务规则无需再次批准，也不伪造已完成的CurrentUser实现。

## Review Triage Log

| 来源 | 判定 | 核实及处理 |
| --- | --- | --- |
| blind-1 旧活动同号认领 | high / fixed | V3允许任意club_id，新club空表会复用同号；V5现先拒绝非空旧活动库，且添加活动到社团RESTRICT外键；隔离测试验证失败前账号角色不变，无新club。存量映射方案未实现，明确不能启用到这类长期库 |
| blind-2 同社团全局独占 | medium / fixed | 原FOR UPDATE串行全部新报名；社团状态改FOR SHARE，停用保留独占，双连接测试验证共享兼容及独占NOWAIT真实3572 |
| blind-3 全角空格名称 | medium / fixed | 原String.trim未规范化U3000；改Unicode首尾空白规范化，DB检查首尾Unicode空白，实际MySQL验证全角/空白名及唯一性 |
| blind-4 授权重检400 | medium / fixed | 原assign/lockMembership共用目标角色400；现在授权重检403 ACCESS_DENIED，目标角色仍400，有角色变更用例 |
| blind-5 停用持锁证据 | medium / fixed | 新双连接测试共享读成功、独占NOWAIT返回3572，提交后停用并拒绝后续写；没有用睡眠或启动信号冒充锁等待 |
| blind-6 归属与事务同步 | medium / fixed | 新测试确认持有membership事务期间用户行被锁，提交后变更/解除归属，新事务看到新值/不存在 |
| blind-7 停用及密码迁移 | medium / fixed | 新真实BCrypt ACTIVE/DISABLED旧角色账号，验证ID/hash/status保持、密码匹配及DatabaseUserDetailsService停用映射 |
| blind-8 回滚失败原因 | medium / fixed | 改用未分配用户触发FK错误1452，验证早前社团及归属更新回滚；另验证活动引用阻止删除1451 |
| blind-9 陈旧测试报告 | medium / fixed | 清理全部TEST XML，记录并检查七套本次报告的数量和预期skip，隔离并恢复其他数据库测试开关 |
| verification-1 停用账号缺口 | medium / fixed | 与blind-7同根因，仍独立记录：已增加DISABLED旧角色账号及明确迁移后状态断言 |

- 修复后独立只读复核未发现新的可操作代码缺陷；另发现故事仍有“源码未实现”的过期表述，判定low并已按当前阶段更正。复核未运行测试；运行结果以上述本轮隔离输出为准。规格保持in-progress，完整验收尚未结束。

## 2026-11-10 用户批准续接与约束更正

用户要求在A的Story1.2获同意合并后继续代码实现；PR11仍等待反馈。按用户转述A“请以本条为准”的最新明确决定，将冻结区早先角色方案更正为CLUB_MANAGER，禁止角色重命名，不改V1–V4。早先ORGANIZER迁移及验证记录仅为已撤销的阶段历史，不是本轮实施依据。

接入A提交360531abb85a2d987c065b02ff1a6779b527e512；C的V4已在main。V5本轮可移入默认迁移链（本地已确认无其他V5）；保留非空旧活动库的拒绝保护，不猜测存量归属，不升级用户长期数据库。

续接任务：修正存储代码/测试中的旧角色方案并回退DevelopmentAccounts兼容改动；启用V5；提供管理员列表/创建/编辑/停用/负责人查询和分配API及页面，沿用A统一CurrentUserProvider/AccessAuthorizer和CSRF。HTTP DTO的所有BIGINT ID为字符串；负责人列表只返回必要ID、用户名、账号状态、当前社团ID，不含密码摘要。管理员按userId选择分配/解除归属。业务模块复用内部ClubService，停用后读写分离，不实现活动/报名业务。

新增代码路径：club/ClubAdminController.java、club/ClubExceptionHandler.java，frontend/src/components/ClubManagement.vue；测试club/ClubAdminMvcTest.java和前端组件测试。真实MySQL测试同步V1–V5及角色不变/历史保留、唯一性、并发和回滚。完成真实登录HTTP检查（管理员CRUD、非管理员拒绝、CSRF、归属变更及软停用保留），保存无秘密证据。README/故事/冲刺更新为真实进度，C尚未评审不得标done。不得推送、发PR、评论或合并远程PR。

## 2026-11-10 本轮续接实现与验证

已按最新约束删除V5角色重命名并回退DevelopmentAccounts兼容分支，正式角色保持CLUB_MANAGER。V5移入默认迁移链，V1–V4无改动；非空旧活动库仍受拒绝保护，未升级长期开发库。已实现ClubAdminController/ClubExceptionHandler，管理员社团列表、创建、编辑、软停用、负责人必要字段查询与按userId分配/解除归属；HTTP BIGINT ID均为字符串。App沿用真实登录/CSRF，管理员可维护并刷新列表，停用确认清楚说明保留与不可恢复。

后端隔离MySQL8.4.13验证通过：141项中109项实际执行、32项其他数据库测试按隔离配置跳过；包含15项社团真实MySQL和5项管理员MVC测试。稳定Principal与A的AccessAuthorizer结合数据库实时归属验证旧范围失效/新范围通过/解除后404及停用读写分离。三套既有数据库测试仍固定各自V1–V3/V4范围，避免新V5外键改变它们的历史夹具含义。脚本隔离恢复所有相关测试环境开关并验证本次报告，测试实例已关闭。脱敏证据：docs/verification/club-management-storage-checks.json。

前端同锁版本依赖快照执行全套11项通过，新增编辑/停用路径后社团组件5项通过，合计覆盖12项；生产构建通过，正式锁文件未改。真实登录HTTP和C正式交叉评审仍以独立实际记录为准；未获C评审不得标done。早先ORGANIZER迁移及身份缺失/pending阶段记录均是失效历史，不代表当前代码。


### 2026-11-10 真实身份接口验收

我已用 scripts/Test-ClubManagementHttp.ps1 在全新独立MySQL、随机端口及独立凭据组完成28项真实登录HTTP检查，覆盖三类角色、Session/CSRF、V1–V5、管理员持久化/刷新、大小写重名、负责人分配/调离/解除、错误目标不破坏归属，以及停用保留账号/活动/报名/历史。实例已关闭，日常数据库未升级。证据：docs/verification/club-management-http-checks.json。页面交互由Vue组件测试验证，没有将接口测试冒称浏览器视觉验收。

本地独立复核开始；团队C评审保持待办，不把本地工作流in-review等同于团队Approve或done。


### 续接完整实现独立复核：逐项判定

| 来源 | 判定 | 核实、处置与证据 |
| --- | --- | --- |
| blind-1 Principal摘要保留 | maybe-false / defer | A既有AuthenticatedUser确有不可变摘要字段，但未证明客户端泄露；属接入前实现，需A确认服务端会话凭据擦除策略及影响，另记待办，不擅改已审身份契约 |
| blind-2 401旧CSRF | medium / patch | 新clubRequest确实仅清identity，login复用非空csrf；可达的会话过期后连续403，清令牌并补重新登录测试 |
| blind-3 401提示卸载丢失 | medium / patch | 子组件局部error在父identity清空后卸载；将说明存父error，登录页仍可见 |
| blind-4 非认证操作错误提示 | low / patch | authFailureMessage默认返回身份读取失败导致后备不可达；限制401/403使用该帮助方法，其他使用操作错误 |
| blind-5 保存后刷新失败 | medium / patch | act统一catch不能区分写成功和refresh失败；分别呈现保存结果，避免用户误以为未保存 |
| blind-6 其他负责人未保存选择 | low / patch | refresh重建targets会重置其他草稿；各行有独立保存，补明确逐位保存及刷新重置说明，不改存储规则 |
| blind-7 加载失败显示空社团 | low / patch | clubs初始空且空行无loading/error判断；区分等待、失败和确认空列表 |
| blind-8 停用当前编辑草稿 | medium / patch | 停用刷新仅禁用名称输入，已改草稿未清会与永久保留名冲突；成功停用当前编辑对象后清编辑态 |
| blind-9 HTTP归属证据 | false | 脚本检查名称是管理员membership next read without relogin，实际确用同一admin Session读取；不声称负责人业务HTTP已存在。负责人同Principal旧范围404/新范围通过由15项MySQL中的A真实授权组合测试覆盖，不虚构尚无的业务端点 |
| blind-10 PR11文档范围误读 | low / patch | 对接文档原文只指PR11，但复用到功能分支会误读当前交付；补明确最初文档范围和当前功能验证记录 |
| edge-1 401后旧令牌 | medium / patch | 与blind-2同根因，401清csrf并验证重新登录 |
| edge-2 写请求403无法恢复 | medium / patch | Session失效后CSRF先拒绝写请求403，身份保持；通过/me区分过期与权限拒绝，恢复令牌但不自动重放业务写入 |
| verification-1 App真实适配器未测 | medium / patch | 已验证缺口：组件替身与HTTP脚本均绕过clubRequest，删header原测试仍过；增加真实App+child提交且边界校验令牌 |
| verification-2 表格动态刷新未测 | medium / patch | 已验证缺口：静态fixture不证明显示新名称/状态；增加前后变动响应与DOM结果断言 |
| verification-other 401后旧令牌 | medium / patch | 与blind-2/edge-1同根因；一并修复，保留独立来源记录 |

所有层已收齐后才判定和派修。上述前端修复不修改公共业务接口，不改变已确认Q-11或A的身份来源。


### 修复后最终核对

所有本轮patch已落实并人工逐项核对。前端全套20项一次运行全部通过（身份7、App真实适配器5、社团组件8），修复后生产构建通过；隔离副本src逐文件与正式源码字节相同，正式依赖锁未改。后端源码自109项实际执行和28项真实HTTP通过后未再改变，未把前端修复冒称重跑数据库。V1–V4无差异。

矩阵审计：管理员持久化与字段验证由15项真实MySQL、28项HTTP与动态DOM覆盖；归属/错误角色由MySQL和MVC及HTTP覆盖；停用保留与读写差异由MySQL和HTTP覆盖；匿名/非管理员/CSRF由真实HTTP与MVC覆盖；并发唯一性/归属串行/回滚由真实MySQL覆盖。新增App测试覆盖401与CSRF先返回403后的重新登录、不自动重放写请求及令牌头，组件测试覆盖动态刷新与保存后刷新失败。

规格done只表示本地实施与内审完成；故事转review等待C正式评审，尚未团队验收/合并，不标故事done。对接前A的凭据擦除建议保持未验证待办，不作为本故事阻塞。
