---
title: 'Story 1.3 管理员维护社团及负责人归属'
type: 'feature'
created: '2026-11-09'
status: 'in-progress'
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

**Always:** 单 ORGANIZER 最多一社团；名称 trim 后1–100字符、不区分大小写全局唯一且停用仍占用；简介最多1000字符。归属下次请求从数据库读取，不写 Session。软停用保留关联、已有活动和报名；保留既定取消/递补和负责人读权限，禁止新业务及负责人写操作。角色统一为 ORGANIZER，通过新迁移兼容历史 CLUB_MANAGER，保留用户ID/密码。V1–V3不改，C的V4不占用；拟V5须核对编号并等待V4进入迁移链后才应用长期开发库。

**Never:** 物理删除、恢复入口、代写报名/活动状态、复制 A 的 CurrentUser/会话解析、把模拟身份算真实联调、直接在 main 开发。

## I/O & Edge-Case Matrix

| 场景 | 输入/状态 | 结果 | 拒绝语义 |
| --- | --- | --- | --- |
| 管理员维护 | 合法名称/简介、存在的负责人 | 提交持久化，刷新一致 | 非法字段400，重名409 |
| 分配及调离 | ORGANIZER存在，可未分配 | 同事务更新唯一归属，下一请求生效 | 账号/社团不存在404，错误角色拒绝且原归属保留 |
| 停用 | 已有社团及关联 | 状态停用，数据及历史保留 | 写业务409 CLUB_DISABLED，已有读权限保留 |
| 越权 | 匿名/错误角色/非本人社团 | 无写入、不泄露资源 | 401/403/统一404，沿用A契约 |
| 失败及并发 | 同名并发、归属并发、数据库异常 | 唯一约束及事务串行保护，不留半更新 | 可辨识冲突，整体回滚 |

</frozen-after-approval>

## Code Map

- `backend/src/main/resources/db/pending/`：暂存待启用V5，不被普通启动加载；不修改历史迁移，C的V4仍在未合并分支。
- `backend/src/main/java/cn/edu/club/club/`：新增社团及归属存储、事务服务、内部查询与管理员API。
- `backend/src/main/java/cn/edu/club/account/DevelopmentAccounts.java`：新增迁移后的开发角色兼容；旧ID/摘要不变。
- `backend/src/main/java/cn/edu/club/security/`：仅接A提供的身份/授权实现，不抢写；当前main尚无该能力。
- `frontend/src/App.vue`、`frontend/src/components/ClubManagement.vue`：管理员入口、列表及维护表单，保留登录流程和CSRF。
- `backend/src/test/java/cn/edu/club/club/`、`scripts/Test-ClubManagement.ps1`：隔离MySQL及HTTP/权限测试。

## Tasks & Acceptance

- [x] 实现待启用迁移及内部服务、归属唯一约束、统一冲突和回滚（正式迁移链启用仍待V4）。
- [ ] 接A身份/权限接口，实现管理员API及页面。
- [ ] 运行真实MySQL、并发/越权/回滚、前端构建及真实登录联调；保存脱敏证据。
- [ ] 同步故事/冲刺/README，C评审及修复后再判断done。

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
