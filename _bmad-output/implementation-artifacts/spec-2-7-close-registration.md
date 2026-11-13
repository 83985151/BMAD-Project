---
title: 'Story 2.7 负责人关闭报名本地准备'
type: 'feature'
created: '2026-11-11'
status: 'in-review'
route: 'dispatch'
baseline_commit: 'a6365a21541ce660843ebf32af1b92b79225ad91'
review_loop_iteration: 0
context: ['{project-root}/project-context.md', '{project-root}/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md']
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

我（谭园园，B）准备负责人手动关闭报名的接口、页面和本地验证。独立分支基于已合并PR26的main；不夹带尚未推送的2.6，不推送或创建PR。2.5尚未完成，不能宣称完整学生详情/取消/递补链路验收。

## Boundaries & Constraints

沿用A的Session/CSRF和CLUB_MANAGER角色；活动→用户/当前归属→社团锁序，归属先于停用反馈。负责人业务入口要求社团启用。关闭仅将registration_closed置true，生命周期、内容、时间、容量、归属、审核/报名/历史全部保留；不删除、不取消、不重开。不修改已执行迁移或日常库，不实现C取消/递补及A学生页面。READ_COMMITTED、UTC毫秒，锁后重检资格，异常整体回滚。用户已确认：首次仅PUBLISHED且锁后now<deadline；待审核/驳回/取消/未知状态拒绝。已关闭且未取消的合法重复关闭，超过截止也按BR-08返回已关闭、零写入；身份、角色、归属及社团状态仍校验。

## I/O & Edge-Case Matrix

| 场景 | 预期 |
| --- | --- |
| 合法首次关闭 | PUBLISHED且锁后now<deadline，仅关闭标识持久化，管理页刷新一致 |
| 已关闭且未取消 | 合法重复只读返回已关闭，截止后仍成功，零写入 |
| 匿名/错角色/跨社团/未归属 | 401/403/404，原数据不变 |
| 停用社团/取消或未知状态/额外字段/旧快照 | 明确拒绝，不能重开或夹带修改 |
| 报名与关闭双向争锁 | 真实服务按活动锁串行；关闭先提交拒绝新报名，报名先提交后记录保留 |
| 并发关闭/事务失败 | 仅一次关闭效果或整体回滚，关联记录不损坏 |
| 网络未知/切换身份活动/迟到响应 | 先核实，不自动重放；旧响应不改当前状态及恢复标记 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/event/EventCreationRepository.java`：已有Event、lock及详情，新增仅关闭标识更新；复用PendingEventEditService.editToken。
- 同目录`JdbcEventRegistrationAccess.java`/`BusinessTime`及`club/ClubService.java`：活动数据源事务守卫、权威时间、当前归属共享锁。
- `registration/application/RegistrationWriteService.java`：真实首次报名内部服务已读关闭标识；可用于事务集成测试。取消/递补服务尚不存在，不冒称通过。
- `frontend/src/components/EventCreation.vue`：review-result详情和最近意见；接入独立EventRegistrationClosure组件，更新快照保留意见。不带入容量分支。

## Tasks & Acceptance

- [x] `backend/src/main/java/cn/edu/club/event/EventRegistrationClosureService.java`及Repository：同锁事务、资格、快照和幂等，仅写关闭标识。
- [x] 同目录`EventRegistrationClosureController.java`和异常映射：GET/POST `/api/manager/events/{eventId}/registration-closure`，POST仅空对象及If-Match；首次缺失/过期快照409；取消/未知状态不能以已关闭绕过资格。合法重复只读不要求旧快照仍等于最新。
- [x] `frontend/src/components/EventRegistrationClosure.vue`、`EventCreation.vue`及对应测试：关闭确认、明确反馈、未知核实、超时恢复/身份隔离、保留审核意见；真实请求头及401清理由App回归验证。
- [x] `backend/src/test/java/cn/edu/club/event/EventRegistrationClosure*Test.java`、`scripts/Test-EventRegistrationClosure.ps1`及环境恢复测试：覆盖矩阵、真实首次报名服务双向争锁、归属/停用/截止/取消竞争、重复及回滚；精确匹配连接/主键等待。
- [x] `docs/verification/event-registration-closure.md`及JSON、README、2.7故事和sprint：只记实际命令/证据；C评审、2.5、真实取消/递补缺口保留。

## Implementation Notes

只定义独立活动入口，不改C生产源码。GET提供活动快照及资格/已关闭结果，POST返回最新已关闭快照；严格空对象拒绝客户端身份/目标状态。服务端资格为准。无需新迁移。关闭对C首次报名的影响用现有真实服务验证；取消及禁止递补只验证既有共享契约和数据保留，不能据此完成C模块。无凭据进入仓库。

外部E盘执行需require_escalated；TEMP/TMP及java.io.tmpdir指向工作区work/bmad-temp。Maven同时-gs/-s tools/maven-central-settings.xml，离线缓存work/m2-cache。MySQL8.4.13位于工作区work/mysql-runtime/mysql-8.4.13-winx64；只使用新建隔离实例。前端同锁依赖work/capacity-frontend/node_modules，运行先校验锁和源码。不递归调用bmad-build或创建子代理；根代理安排独立复核。

## Spec Change Log

- 2026-11-12 用户授权检查2.7并在符合条件时推送、创建PR，取代最初仅本地限制；冻结块保留批准时历史。本实现不依赖或合入2.6，完整故事仍in-progress，B侧准备进入C交叉评审。

## Review Triage Log

| 编号/来源 | 判定/处理 | 核查证据 |
| --- | --- | --- |
| B1 未知POST被GET超越 | medium / patch | 网络超时不证明POST已结束；后发GET可先取得锁读开放。保留恢复标记和旧请求可能完成的提示，只允许核实后的再次明确确认同一幂等动作，绝不自动POST。 |
| B2 同一活动的新快照 | medium / patch | 仅身份键watch未清同ID但内容/状态已变时旧确认。按既有标量快照字段失配清理确认，自己的权威快照父层回传不重置。 |
| B3 处理意见快照 | low / reject | 通常可执行关闭的PUBLISHED不能再次审核，故同PUBLISHED保留意见有效；仅并发审核/重提且操作者刷新关闭状态时可能出现旧展示意见，不影响关闭资格或写入。修复需要额外审核读取/协议及界面分支，不为低频展示问题扩展本次动作；已有意见作为选中时记录保留。 |
| B4 畸形成功响应 | false / reject | 生产控制器返回强类型Result及固定EventView，未发现仓库中可返回缺失身份/字段的成功路径。不能仅以伪造fetch响应证明当前生产代码存在该结果；服务端身份从Principal取得。 |
| B5 编译上下文精简 | medium / defer | 新编译epic-2-context确实精简了停用及部分禁止恢复的叙述；权威规则与代码不受影响。该项修改代理上下文，按流程单独延后核对，不把其精简当业务规则变更。 |
| B6 旧快照测试名称 | medium / patch | 方法名含内容/归属但仅改容量，扩展相应真实数据库路径和零写入断言。 |
| B7 归属/停用反向竞争 | medium / patch | 现有只证明管理变更先赢；增加关闭先赢后阻塞变更的真实服务、精确主键等待及提交顺序断言。 |
| B8 服务内部回滚 | medium / patch | 已有外层throw证明加入外部事务，但未验证服务自身拥有事务时UPDATE后异常。通过测试仓储的读取钩子注入，断言活动及报名/审计均回滚。 |
| B9 真实Session HTTP | false / reject | 记录已明确notRun真实HTTP，MVC实际过滤链及App模拟请求分别列出，没有宣称部署联调通过。此轮本地准备不以它们冒充真实HTTP证据。 |
| B10 取消/递补完成门槛 | false / reject | 故事末节和sprint blocking_items已明确C真实取消/递补及2.5未完成；数据保留测试未被记成完整链路通过，现有完成门槛已满足该建议的要求。 |
| E1 尾随JSON | medium / patch | 默认JsonNode解析未启用FAIL_ON_TRAILING_TOKENS，{}后多余JSON仍可能执行关闭。仅在本控制器局部严格解析并返回既有400，补MVC真实解析断言。 |

验证层未发现其他缺口。B1/B2/E1及测试覆盖补强由原实现代理修正，冻结业务规则不变。


## Verification

真实SecurityFilterChain MVC、Vue/App与构建；隔离MySQL验证关闭/真实首次报名串行、精确锁等待、资格和回滚。记录跳过及未运行HTTP/视觉/NFR边界，检查旧迁移未改及环境恢复。


2026-11-11 本地实施验证：关闭专项20/20（MVC10+隔离MySQL10）、八份精确锁等待、前端120/120及build、环境恢复29/29通过；普通后端289总计、173通过、116环境跳过，零失败/错误。最终隔离证据`.local/event-registration-closure-tests/4d27568bb69d/summary.json`，公开摘要见`docs/verification/event-registration-closure.md`及JSON。旧迁移和C生产源码无改动，未操作日常库、未带入2.6、未推送/创建PR。真实HTTP整轮、视觉及NFR未运行，C评审、2.5和取消/递补执行链路仍未完成，状态保持in-progress待根代理独立核查。

### 2026-11-11 最终本地准备验证

本规格范围完成并经内部三层复核；关闭22/22、10条精确锁等待、Vue/App127/127和构建、普通后端173通过/118环境跳过、环境恢复29。证据见docs/verification/event-registration-closure.md及JSON。上下文精简维护已单列deferred-work。完整Story2.7保持in-progress，C/2.5/真实取消递补及HTTP视觉NFR未验收，未推送/PR。

### 2026-11-12：同步PR32后提交C评审

已合入origin/main 06c89434c58ef875a94649c9952c6b20123a517e（含PR29/31/32），README和deferred-work冲突保留双方内容。2.7仅依赖2.3/2.5，不依赖2.6；当前无容量/下架实现混入。A列表/详情已合入，不再称2.5尚未实现；关闭后的学生展示实际联调仍待验收。

本次关闭22/22（MVC10、MySQL12）、10组精确锁等待；前端133/133及构建；普通后端304项中183通过、121条件跳过，失败/错误0；环境恢复29/29。旧迁移、C生产报名源码及A查询源码保持main原样；未操作日常库。真实取消/递补、公开查询链路、服务器Session HTTP、视觉和P95未验收，完整Story2.7保持in-progress。证据详见关闭验证记录及JSON的pr32Sync。


### 2026-11-13：PR34合并后解决PR35冲突

PR34已合并至main 4791e6c。2.6与2.7基于共同旧主线并行修改活动管理页、App测试、环境恢复入口及进度文档，产生7处文本冲突，并非2.7新增对2.6的业务依赖。本次把该main合入2.7分支，保留容量与关闭两个组件/事件处理、两组App测试、两故事in-progress状态和双方文档。环境恢复同时验证容量/关闭脚本，共六份；2.8未带入。

合并后实测：关闭22/22及10组精确锁等待（75c263a51e24）；容量23/23及8组精确锁等待（9af097f661f3）；前端163/163、生产构建通过；普通后端327项中194通过/133条件跳过，失败/错误0；环境恢复32/32。日志位于本工作区.local/pr35-main-sync/{closure,capacity,backend,environment}.log和.local-pr35-{frontend,build}.log。完整Story2.7仍in-progress，真实取消/递补、公开查询、Session HTTP和NFR边界未因解决冲突而宣称完成。

C已批准旧head 2cbfd6955ce90f9890ebffa35d6f7ae7ce7c5d6d；该批准不自动覆盖此次合并增量，需C复核新head。没有改旧迁移或日常数据库，未合并PR35到main。
