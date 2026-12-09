---
title: 社团活动系统项目实现规则
status: adopted
updated: 2026-11-25
repository: https://github.com/83985151/BMAD-Project
repository_access: local-clone-verified
scope: 项目实现规则、已合并能力与当前开发状态
---
# 项目实现规则

## 1. 状态与来源

本实现规则由用户于2026-10-30批准采用。已确认规则及其后正式批准的动作契约共同限定业务；原文件的旧待定措辞不重开已经批准的条款。故事状态以 `_bmad-output/implementation-artifacts/sprint-status.yaml` 为入口，运行依赖以 `backend/pom.xml`、`frontend/package.json` 和锁文件为准。

当前交付状态见 [README](README.md) 与 [Sprint 状态](_bmad-output/implementation-artifacts/sprint-status.yaml)。21 个 Story、4 个 Epic 已完成。Story 3.4 按已签收范围关闭，NFR-005 按 #96 定向复验范围登记，实验 A 已执行并归档。各轮未执行及部分完成的验证保留原边界。

本文件后面带日期的早期追加记录保留原时点，不能拿其中“仅基础工程/尚未实现/待确认”覆盖后来正式合并与签收。以下当前约束引用现有实现/批准来源，不新增业务决定或改变AGENTS管理区块。B的真实技术材料另见[收尾交接](docs/handoff/B-technical-closeout-20261125/README.md)。

## 2. 已批准的基础工程选型

声明版本来自当前manifest；表中既有本机检测/验证描述引用历史记录，不表示本次文档整理重新构建或重测。

| 项目 | 本包声明 | 确认状态 |
| --- | --- | --- |
| Java | 17，UTF-8 | pom.xml 已声明；本机 17.0.18 已检测 |
| Maven | 至少 3.6.3，本机 3.9.2 | 官方兼容要求已核对；本包不含 wrapper |
| Spring Boot | 3.5.16 | 固定在 pom.xml，已通过本地编译及3项MVC测试，真实MySQL/Flyway/前端代理联调通过，见docs/database-integration-report.md |
| 前端 | Vue 3.5.44，Vite 8.3.5，plugin-vue 6.0.10 | 固定在 package.json，package-lock.json 已生成，生产构建通过 |
| Node | ^20.19.0 或 >=22.12.0 | package.json 声明；本机 24.18.0 |
| 数据库 | MySQL 8.4 系列、InnoDB、utf8mb4 | 用户批准 MySQL 8.4 系列开发基线，本机8.4.13独立实例3307及真实联调已验证；不代表业务验收 |
| 认证 | Spring Security Session，同源代理，CSRF 开启，BCrypt | 已批准；Story 1.1 登录、Story 1.2 身份/权限基础设施及 Story 1.4 账号状态管理与 Session 撤销均已实现并合并（PR #18 已获 B APPROVED） |
| 数据访问与迁移 | Spring JDBC、Flyway；版本随 Boot BOM | 基础依赖已声明，领域表按故事新增 |
| Excel | 后端 Apache POI poi-ooxml 6.0.0，Java基线17 | 当前pom已声明；3.6已签收，历史WPS及未执行项按原边界保留 |

上述工程方案已由用户批准采用；此记录不虚构团队投票或运行验证。源码和 manifest 确定实际版本，环境扫描不替代项目版本声明。生产 HTTPS、备份等未列入本轮基础工程。

## 3. 目录与模块写入权

- `frontend/`：Vue 页面，只经 `/api` 与后端交互；开发代理指向本机 8080。
- `backend/`：Spring Boot，Controller 接入、Service 执行业务、Repository/数据访问负责 SQL。`system/` 仅健康检查，`security/` 仅认证边界，业务模块由对应故事增加。
- 活动模块拥有活动状态；报名服务拥有有效/候补状态。跨模块通过服务协作，同一事务内协调，不互相直接改核心表。
- `database/`：仅数据库与本地开发账号初始化示例；领域结构统一用 Flyway。

## 4. 必须遵守的业务和技术约束

1. 后端同时校验认证、角色、社团归属和本人资源；身份、操作者、社团归属从服务端取得，不能信任请求体。
2. 报名、取消、转正、容量更新和活动取消锁定同一活动记录，先活动后相关报名，统一锁顺序；锁内重读状态、有效人数和服务器时间。
3. 关联状态、名额与必需审计同一事务提交，异常整体回滚；禁止活动提交后另起事务补候补。
4. 有效人数包含已转正者，不能超过容量；容量是正整数且不低于有效人数。
5. 学生+活动只有一个当前报名记录，历史追加保存。取消后再报名重新判断，有空位有效，满额按本次提交排队尾；重复请求不重复占额或重置已有队列。
6. 服务器 `now < deadline` 才允许新增和学生取消；等于截止即拒绝。活动设置报名开始时间时，新增还须满足 `now >= registrationStartsAt`。旧活动该字段为空时沿用原报名规则。前端时钟和请求发出时刻不作为依据。
7. 手动关闭拒绝新增，但截止前仍可取消；不再自动转正，不提供重新开放。禁止把“不能新增”直接当成“不能取消”。
8. 待审核可编辑；已发布标题、内容、时间、地点锁定。容量独立处理，接口不得夹带修改核心字段。
9. 正常开放报名期扩容按序转正；手动关闭不转正。候补顺序必须为稳定服务端顺序，持久wait_seq按活动单调分配、FIFO按ASC，动态展示位置不作为持久序号；既有正式口径见docs/design/admin-registration-remediation-contract.md，中央 Sprint 台账 Q-13 已按既有契约和验收补登关闭。
10. 下架即活动取消，有效/已转正/候补统一失效，与学生主动取消区分；不再让学生逐个取消，不再恢复参与；保留历史及本人可见公开原因。
11. Excel 后端每次重新鉴权后导出完整授权数据，不受当前分页截断；取消活动导出保留历史失效，不误标当前有效。
12. Flyway 已执行迁移不回写，新变化追加新版本；只在对应故事需要时新增表，数据库规则与自动化测试一起维护。
13. Session Cookie 保持 HttpOnly；CSRF 保持开启。Story 1.1 已实现数据库登录、登出和 CSRF 流程，Story 1.2 已实现服务端 Principal、角色授权及本人/社团资源归属校验，相关实现已合并。Story 1.4 按 BR-09 扩展账号状态管理和 SessionRegistry 撤销；该实现已通过 B 评审并随 PR #18 合并到 main。前端不能自行声明身份。
14. 密码和数据库连接凭据只使用本地环境配置，不写仓库；`.env.example` 是说明文件，Spring 不自动读取 `.env`。

15. 按BR-07，当前有效或候补重复报名返回已有结果，按幂等成功处理；不重复占额或重置队列，轮次/版本、请求关联及恢复按已交付的3.1/3.3及docs/design/registration-contract.md后续确认部分；管理员取消终态与学生主动取消分别按4.3契约处理，不混用重报资格。
16. 按BR-08，已手动关闭且未取消活动的合法重复关闭返回“已关闭”，按幂等成功处理；不重新开放，不擅定其他状态转换资格。
17. 按BR-09，账号只使用ACTIVE/DISABLED；仅ADMIN可管理，禁止自停用及停用最后一名有效ADMIN；停用事务提交后撤销目标账号全部Session，事务回滚不得撤销；旧Session的GET和携带旧CSRF token的受保护POST均返回401，重新启用不恢复旧Session；登录/停用并发不得留下可用Session。首版使用进程内SessionRegistry，不增加数据库迁移或session_version。

## 5. 接口与时间约定及提案

- 路径前缀 `/api`；健康检查 `GET /api/system/health`，200/503、仅返回 UP/DOWN，不公开数据库错误和配置。
- 当前安全层返回未认证 401 `AUTH_REQUIRED`、禁止操作 403 `ACCESS_DENIED`；业务错误建议统一 `{code,message,fieldErrors}`，需要接口实现时固定具体码，不把待定字段写成既有事实。
- 输入用DTO并在后端校验；页面校验仅改善体验。通用业务错误仍按各故事评审确定具体码。时间输入使用带偏移ISO-8601并由服务端归一化到UTC毫秒；时间输出统一使用UTC ISO-8601（Z）和毫秒精度。数据库DATETIME(3)按UTC显式转换，BusinessTime.now()返回截断到毫秒的Instant。Story 2.4/2.5的学生查询路径、参数、DTO、可见性和状态映射已冻结，详见`docs/design/student-event-query-contract.md`：GET /api/student/events（keyword/page/size）和GET /api/student/events/{eventId}；ID按字符串传输。

## 6. 测试与完成标准

基础工程测试覆盖健康接口、认证/CSRF边界及本机MySQL/Flyway/前端代理检查；这些证据不替代各业务故事的验收。真正的事务、并发、队列和取消失效必须在MySQL上测试，不能用H2或mock替代数据库证据。Story 1.4已随PR #18合并并完成B评审。Story 2.3已随PR #26合并，C在最终提交上APPROVED。Q-07/Q-08已由PR #28及A确认的学生查询契约解决；三组查询P95与后续非空详情补证已按各自固定版本归档并签认，见docs/verification/B-query-stories-closeout/final-signoff.json，不要求重跑。Q-14固定6人12轮在单工作站loopback均低于180秒，PR75批准批次、PR81签收AC5，PR84登记closed；不扩大为弱网或普遍性能。

A 代码由 B 评审，B 由 C 评审，C 由 A 评审。作者修复后由评审人复核。未实施、未测试或未完成交叉评审与修复复核的故事不标记为 done，所有真实决策和原始测试结果随开发保存。Story 1.4 的 PR #18 已由 B 完成 APPROVED 评审并合并；后续 A 的新代码仍按 A→B 流程评审。

## 7. 仍需补齐

当前产品迁移目录包含 V1–V12。V12 为现有活动添加可空的 `registration_starts_at`，保留无开始时间的活动原有行为。已执行的迁移保留原文件，新安装按 README 在独立实例应用迁移并核验。实验 A 冻结包仍是 V1–V9。

已批准的候补、名单导出和异常处置按其正式契约维护。Q-10、Q-11、Q-13、Q-15 已按现有契约及验收补登关闭，依据见 [Sprint 中央台账](_bmad-output/implementation-artifacts/sprint-status.yaml)。Q-06 已按本期范围关闭：独立草稿保存、独立「已结束」状态及相关入口/触发不在本期范围；已实现规则保持不变。Q-05 保持开放，后续据实际工时与可用容量记录复盘，本次交付可继续。已签收的局部验证保留各自状态与范围。

精简规则仍由根AGENTS.md承接；三人 Git 和评审遵循GIT_WORKFLOW.md。真实测试和失败记录保留原提交/执行人，不将当前文档更新说成新产品测试。

## 8. Git 协作入口

遵守 `GIT_WORKFLOW.md`：每项任务独立分支，个人修改不直接提交 main，经 PR 审查合并；明确选择提交文件，禁止随意 git add .，不提交凭据；公共接口/数据库调整先与队友沟通。规则来源原文未改写。

## 9. 课程第5项复核与维护（2026-10-30）

以下为历史过程记录，保留当时事实。当前工程状态和后续已批准契约以本文件第1–8节及对应正式签收为准；不把旧“待定/待执行”当成新的任务。

本文件是课程要求的项目实现规则，不能用AGENTS.md代替。技术版本与manifest已核对；第4节现列出16条项目特有约束，超过至少8条要求。根AGENTS.md保留对应精简规则，本轮不修改已批准的管理区块，两份文件关于身份、模块写入权、活动锁、事务、截止、关闭、下架、导出和测试证据的口径一致。

第5节的业务错误响应与时间序列化仍明确标为提案，不将其写成已实现契约。新增公共接口、迁移版本、字段校验或用户可见错误时，实施人先写明具体契约，经对应评审人核对后同步本文件及故事。登录、列表等页面规则由A补充，测试隔离/数据集及并发负载由C补充；我会按A/C实际反馈补充，不把尚未提供或确认的意见记为已提交。

当前测试证据仅覆盖工程层。开始业务测试前，C需明确独立测试数据库、测试数据准备/清理、并发请求同步与时间边界控制；这些未确定细节留在实施准备报告中，不声称已经采用或执行。已确认的六项业务规则无需重问。

冲刺跟踪入口为 `_bmad-output/implementation-artifacts/sprint-status.yaml`，计划与准备检查放在规划目录。该状态文件创建时的“21个故事全部 backlog”仅是历史初始基线，不是当前状态。截至 2026-11-11，Story 1.1、Story 1.2、Story 1.4 和 Story 2.1 已完成；Story 1.4 经 PR #18 合并且 B 已 APPROVED，Story 2.1 经 PR #20 合并且 C 已 APPROVED；其他故事以状态文件中的当前记录为准。持续更新、多次 Git 提交和评审证据只能随真实开发形成，不补造历史或把未完成故事标记为 done。

两个冲刺建议及阻塞项推进方式见 `_bmad-output/planning-artifacts/club-event-registration/sprint-plan.md`。状态文件由已安装BMAD6.12.4生成，负责人/优先级/工期仍需团队逐项核对，不用初始跟踪文件替代持续更新与真实多次提交。

## 10. 2026-11-01 C审查跟进

维护人：谭园园（角色B）。本次按已确认规则修正文档旧句，并确认BR-07/08两项响应语义。根AGENTS.md中的重复不占额、同活动锁、关闭不重开等约束与本文件一致，无需改写其管理区块。重复请求的具体HTTP/业务码、请求标识、旧轮次防护、锁超时/死锁重试、时间精度、候补键、名单快照和停用生效点仍待接口评审，不由本次文档整理擅自确定。C的Q编号与B的Q-编号按内容映射，处理记录见 docs/reviews/B-response-to-C-review.md。

## 登录数据库准备（2026-11-08）

维护人：谭园园（角色B）。按A当时请求新增V2，不改V1；app_user稳定BIGINT主键、唯一用户名、BCrypt摘要、单角色外键、ACTIVE/DISABLED状态和UTC毫秒时间。用户名大小写不敏感、重音敏感的具体数据库口径交A/C评审；未来修改已执行结构必须追加迁移。此段记录 2026-11-08 的数据库准备决定；账号停用后的 Session 撤销规则随后由 Q-12/BR-09（PR #14）确定。

开发账号只由显式工具创建，不加入应用自动启动流程或公开HTTP入口；本机密码通过隐藏输入/随机生成并DPAPI加密保存，数据库仅存摘要。重复初始化不静默改密码、提权或启用账号。详见 [登录数据库接入说明](docs/login-database-contract.md)。后续 Story 1.1/1.2 认证与授权实现已随 PR #13 合并；Story 1.4 的账号状态及 Session 撤销实现已通过 PR #18 合并到 main。

## Story 1.2 身份与授权基础设施（2026-11-09）

维护人：A。数据库 Principal 统一保留 BIGINT userId、用户名、`STUDENT`/`CLUB_MANAGER`/`ADMIN` 角色和登录时账号状态快照；对外 CurrentUser 的 userId 序列化为字符串且不返回密码摘要。角色校验与本人/社团资源归属校验集中在 security 组件，资源越权按 `RESOURCE_NOT_FOUND` 隐藏存在性。当前无社团表，社团校验通过服务端 `ClubMembershipResolver` 按当前 userId 解析归属，不写 Session、不信任请求参数。Story 1.2 已通过 PR #13 合并（2026-11-10）；该故事当时未决定旧 Session 撤销时机，后续由 Q-12/BR-09（PR #14）收敛，具体账号状态管理与会话撤销已由 Story 1.4 完成，并通过 PR #18 合并到 main。

## Story 1.4 账号状态管理规则（2026-11-10）

维护人：A。Q-12 已由 PR #14 合并并记录为 [BR-09](_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md#br-09-账号状态管理员保护与会话撤销)。账号状态仅为 ACTIVE/DISABLED；仅 ADMIN 管理；禁止自停用和停用最后一名有效管理员；允许由其他有效管理员重新启用。停用事务提交后，通过进程内 SessionRegistry 将目标账号全部既有 Session 标记过期；事务回滚不得撤销会话；旧 Session 的 GET 和携带旧 CSRF token 的受保护 POST 均返回 401；登录与停用并发不得留下可用 Session；重新启用不恢复旧 Session。首版不新增数据库迁移或 session_version。Story 1.4 的代码实现已通过 PR #18 合并到 main；B 已最终 APPROVED，相关验收、测试及修复复核证据见 `docs/verification/A-story-1.4-review-fixes.md`。Story 1.4 已完成；该结论不代表整个项目的 NFR 已验收。

## 活动锁接口接续（2026-11-08）

维护人：谭园园（角色B）。PR6目标接口按 [活动锁接入说明](docs/event-lock-integration.md) 落地，本次独立分支基于已合并PR6/7/8的main；历史章节的分支及未合并描述仅是当时记录。V3是最小活动锁结构，不改V1/V2，不预建C报名表或虚构社团表。生命周期暂保存非空代码，未知状态不默认放行；club_id正数不能替代归属授权，正式外键及完整字段留到相应故事。

EventRegistrationAccess只加入调用方非只读READ_COMMITTED事务；同时校验实际数据源连接非自动提交、隔离级别和绑定关系。先活动行锁，再取得BusinessTime UTC毫秒时间，再由C统计和操作；关联异常整体回滚。deadline使用UTC DATETIME(3)，显式LocalDateTime转Instant，后续写入先截断毫秒。适配层内部快照不直接用于HTTP响应，不替代鉴权及业务生命周期。C现有纯判断策略保持原样；本轮不把活动或报名故事整体标完成。


## 2026-11-10：报名生命周期最小识别

维护人：谭园园（角色B）。我在本轮采用PENDING_REVIEW、REJECTED、PUBLISHED、CANCELLED四个代码，A/C本轮核对仍待。报名提交/重试构造C事实前使用EventLifecycle.cancelledForRegistration()：仅PUBLISHED为false、CANCELLED为true；其余状态抛内部异常停止该入口处理，不默认开放。false不能替代关闭、服务器截止、社团状态及请求前置条件判断；合法同轮只读重试与新增/重报分开。学生取消/递补及名单不套用新增门禁。完整草稿/结束/重提仍属Q-06剩余项。详见 [生命周期接入说明](docs/design/event-lifecycle-contract.md)，不修改C生产逻辑、不回写迁移。


Q-11来源补记：PR #11 中 A 已明确社团软停用规则，C 随后核对 B 的 0b3875f82045cb8af918e4fa5a2d05bd05658e0d 并同意文档合并。因此旧章节的 Q-11 待确认描述仅作历史记录；以生命周期接入说明的确认溯源及报名契约末尾补充为准。Q-12 已由 PR #14 / BR-09 关闭；Q-06 尚有剩余生命周期问题需要继续处理。


## Story 2.1 活动创建（2026-11-11状态同步）

Story 2.1 由 B 负责实现、C 负责评审。PR [#20](https://github.com/83985151/BMAD-Project/pull/20) 于 2026-11-10 合并到 main，C 对最终提交 `3ecc88a4faab7419b1b00b0e6ac05eed79bea9f8` 提交 `APPROVED`；合并提交为 `e87aa68d974adb3c25a679ce277376adcf45eaa0`。因此该故事当前状态为 done，不再是 review。

C 最终复核确认三个并发场景的等待连接、持锁连接、目标表和 PRIMARY 主键锁依赖证据准确；活动创建专项 17/17、环境恢复 26/26 通过。此前实施验证还记录隔离 MySQL 17/17、真实 Session/CSRF HTTP 47/47、普通后端 134 通过和 56 项环境条件跳过，以及已验证的前端 39/39 和生产构建。最终评审未重新运行 HTTP、前端或完整后端回归，跳过项不计为通过。详细记录见 `docs/verification/event-creation-checks.md`。

PR #20 未升级长期日常开发数据库；Story 2.1 完成不等于所有成员本机数据库均已应用 V6，也不代表完整报名链路或项目级 NFR 已完成。


## Story 2.6 B侧本地准备（2026-11-11）

按用户批准的独立spec实现负责人容量GET/PATCH `/api/manager/events/{eventId}/capacity`，本轮仍为in-progress。请求仅capacity和If-Match，响应含活动快照、registrationCapacityReady、occupied/remaining及adjustable；缺少唯一协作适配器时人数为null、所有写入409 REGISTRATION_CAPACITY_NOT_READY。当前没有C生产适配器，不能把测试SQL夹具当成C真实联调。

沿用A身份/CSRF、活动→用户/归属→社团锁、实际非只读READ_COMMITTED连接和UTC毫秒；归属先于停用反馈，仅PUBLISHED且now<deadline、社团启用才可调额。容量为正INT且不低于锁内真实占额（含PROMOTED）；关闭后可调额但不递补、不重开，开放扩容才调用候选同事务协作端口。候选occupied/promoteWaitlisted签名仍待C核对；未改变原报名生产逻辑、旧迁移、日常数据库、2.4/2.5或PR26审核代码。

接口本地候选契约、真实执行证据及缺口见[容量准备验证](docs/verification/event-capacity-preparation.md)。本轮未推送/创建PR，不宣称C已评审、真实C集成或完整Story2.6完成。

### PR26同步（2026-11-11）

PR26审核/重提已合并至main a6365a2，当前容量功能分支已同步，Story2.3记录done、2.6仍in-progress。保留review-result及容量组件，容量快照更新不清除已显示审核意见。当前容量23/23、审核22/22、前端133/133及构建通过；普通后端174通过/118环境跳过；环境恢复29通过。无C生产适配器，未推送/PR，未更新日常库。

### PR32同步及B侧准备评审（2026-11-12）

用户已授权推送Story2.6并创建供C评审的PR，取代此前仅本地限制。容量分支已同步main 06c8943，包含PR29/31/32；A学生列表/详情实现已合入，真实容量变更后的查询联调仍待完成。本次容量23/23与8组精确等待、前端139/139及构建、普通后端184通过/121条件跳过、环境恢复29/29。无C生产容量适配器，真实递补/历史及C评审仍待；完整Story2.6维持in-progress，不夹带2.7/2.8、不改旧迁移或日常库。此前审核专项结果不算本次重跑。

## Story 2.7 B侧关闭准备提交评审（2026-11-12）

用户已授权同步并提交Story2.7 PR，由B（谭园园）实现、C评审。独立分支feat/B-close-registration已合入main 06c8943（含PR29/31/32），不依赖或混入2.6/2.8实现。沿用Session/CSRF及负责人归属校验，仅在社团启用、PUBLISHED且锁后now<deadline时首次关闭；合法已关闭重复截止后仍只读成功，取消/未知状态拒绝，不能重开。活动→用户/归属→社团锁，仅更新关闭标识，保留数据和历史，无新迁移。

本次关闭22/22与10组精确等待、前端133/133及构建、普通后端183通过/121条件跳过、环境恢复29/29。真实首次报名与关闭串行已验证；A查询实现已合入，但关闭后的完整公开查询、学生取消/禁止递补、真实HTTP、视觉和NFR仍未验收，完整Story2.7保持in-progress。验证记录为docs/verification/event-registration-closure.md及JSON，不宣称C已评审，不操作日常库。


## Story 2.8 B侧准备提交评审（2026-11-13，历史快照）

用户已授权同步PR35后的main a4c29ced43f5be1b077064c50b3b4e32afd583a8并在复测通过后推送PR，覆盖早前仅本地限制。管理员取消沿用Session/CSRF、活动先锁、同事务失效端口与专用审计；公开原因1–1000 Unicode码点，重复取消保留原结果。无唯一C生产适配器时首次409零写入，B不直接改报名表。V8取消审计及原因列扩展为待A/C协调提案，不回写V1–V7；本轮未操作日常库。取消21/21、关闭22/22、容量23/23、审核22/22、前端192/192及构建、普通后端202通过/146条件跳过、HTTP拒绝边界120/120、环境清理54/54通过。完整故事仍in-progress，C生产失效/本人结果/名单/导出、成功取消HTTP、NFR及正式C评审待完成。最新证据见docs/verification/event-cancellation-preparation.{md,json}。

### 当前决定补记：A确认V8及历史取消规则（2026-11-13）

A已正式将V8分配给Story2.8（PR37不占迁移版本），仅扩公开原因列500→1000及新增追加式取消审计，每活动最多一条，V1–V7不改。旧CANCELLED缺审计时保留原活动、原因、审核/报名记录，不虚构回填，允许cancellation detail为空；这不构成本次B准备PR阻断。B本机3307/club_events旧CANCELLED只读核查0条仅代表该库，不外推其他库。V8不改任何报名数据；C生产适配器启用前只读检查已取消活动是否残留EFFECTIVE/PROMOTED/WAITLISTED，有则先独立、可审计治理，不伪造历史、不改学生主动取消、不递补。完整Story2.8仍in-progress；本次仅同步文字及SQL文件头，不重跑全量测试，具体规则见docs/design/event-cancellation-contract.md。

## 2026-12-09：Q-06 范围关闭

2026-12-09 结项确认：独立草稿保存与独立「已结束」状态均不纳入本期交付，列为后续迭代候选。本期创建直接提交待审核；不新增 DRAFT/ENDED 状态、入口或结束触发，报名截止由服务端时间判定，不改既有生命周期、驳回重提、审核、关闭、容量和报名规则。Q-06 按本期范围关闭（closed），不再阻塞交付；不宣称延期功能已实现或测试。

前文 Q-06 待确认描述为历史记录；当前执行以此结项决定及中央台账为准。
