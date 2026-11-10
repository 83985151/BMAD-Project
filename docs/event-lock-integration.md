# B 活动加锁接口接入说明

维护人：谭园园（角色 B）；日期：2026-11-08。

## 本轮交付

我从已包含 PR #6、#7、#8 的 main `ba0faeb648a0ad98f344574db965c821f531c501` 创建 `feat/B-event-access`，复用本地 `feat/B-event-lock` 的已有活动锁代码，并补上正式 V3 最小活动表和新的隔离验证。V1/V2不变；不复制旧证据，不修改C的报名纯判断代码，不实现A的登录。

本轮可供C调用的能力是 **同一外层事务内取得活动行锁并返回最新快照**。不等于活动创建、审核、容量调整、取消、报名持久化或整条故事已完成。

## C 如何调用

通过Spring注入 `cn.edu.club.event.EventRegistrationAccess`：

```java
LockedEvent lockForRegistration(Long eventId);
```

业务入口先鉴权，再从Spring代理进入 `@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)` 的非只读事务。在该入口内先调用活动锁，再调用 `BusinessTime.now()`，然后通过C的服务统计占额、判断和保存。所有关联写必须使用同一数据源、事务管理器、连接和线程，异常整体回滚。

接口使用MANDATORY，不另起事务；返回后行锁仍保持到外层提交或回滚。禁止在异步线程继续使用快照、事务外写入、捕获异常后提交部分状态，或仅重试局部SQL。`LockedEvent`不是锁令牌，也不是前端DTO。

返回字段：eventId、clubId、lifecycle、registrationClosed、deadline、capacity、publicCancellationReason。没有冗余报名人数，统计由C维护。关闭、截止和取消信息仍返回，由C区分合法同轮重试和新增；本接口不代替权限或完整生命周期资格判断。

| 情况 | 内部行为 |
| --- | --- |
| 无外层事务、只读、错误隔离级别或其他数据源事务 | IllegalTransactionStateException |
| 空、零、负活动ID | IllegalArgumentException |
| 不存在的活动 | EventNotFoundException |
| SQL失败、死锁、锁等待超时 | 传播Spring数据访问异常，外层整体回滚，不自动重试 |

HTTP状态和业务错误码由未来业务入口另行对齐；当前没有新增公开HTTP端点。

## V3 数据结构与明确边界

`V3__event_registration_access.sql` 新建 `club_event`，不插活动数据：

| 列 | 约定 |
| --- | --- |
| event_id | BIGINT自增主键；应用入口拒绝非正ID，Java Long，未来JSON字符串 |
| club_id | BIGINT正数，保留服务端社团关联位置 |
| lifecycle | 非空、无首尾普通空格的ASCII代码，最长40；报名最小代码及门禁见下方接续说明，完整状态机仍未定 |
| registration_closed | BOOLEAN，默认false，数据库约束仅0/1 |
| deadline | UTC DATETIME(3)，非空 |
| capacity | INT正数；不低于有效人数的跨表校验由持锁业务服务完成 |
| public_cancellation_reason | 可空VARCHAR(500)，未取消允许空 |

这些物理字段为本PR接入实现方案，交C评审；不宣称新增业务规则已获全员确认。社团表和负责人归属尚未实现，因此本轮不创建虚构社团表、不设无目标外键。1.3确定结构后追加社团外键迁移及授权服务；当前正数检查不能代替真实社团存在性或归属校验。

`EventLifecycle`保留非空代码的值对象，未知代码原样返回，不自动视为可报名。C的 `RegistrationFacts.Activity` 只是其内部事实，不是对外活动接口；构造该事实前仍需调用层按最终状态/停用规则鉴权和筛选。本轮不擅自把未知、待审核或驳回状态映射为开放。最终枚举、完整创建字段、标题/内容/地点/时间及生命周期动作在对应故事追加；此最小表不能直接充当完整2.1交付。

公开原因的强制填写、活动取消后C的多记录失效及必需审计，需要未来同一事务协调。当前没有活动取消写入口；本轮回滚测试中的关联探针是测试夹具，不是报名或审计已经实现。

## 时间

JDBC将UTC DATETIME(3)读为LocalDateTime，再显式按UTC转Instant，不依赖JVM所在时区。`BusinessTime`默认Clock.systemUTC，可在测试注入Clock，now()截断到毫秒。所有后续时间输入/写入亦须先截断到毫秒，不能依赖数据库对更细精度的默认舍入。取得锁后读取now，前端时钟不能决定资格；API偏移格式和北京时间展示仍由A/C接口实现。

## 独立测试

```powershell
./scripts/Test-EventLock.ps1 -MySqlHome '本机MySQL8.4程序目录'
# 缓存完整可加 -Offline；可用 -MavenRepository 指定缓存。
```

工具启动全新本机实例、随机端口和 `b_event_lock_` 随机库，临时密码不打印、不提交。业务测试账号只授权本次测试库；临时观测账号仅可读Performance Schema的data_lock_waits、data_locks、threads三表，不授予全局PROCESS。结束时关闭本次实例；数据及诊断保存在忽略的 `.local/event-lock-tests/`，不重置已有开发库。通过clean package避免残留类或旧报告冒充结果。

验证范围包含V2升级V3、迁移校验及重跑、字段约束/主键、无事务/只读/隔离/跨数据源拒绝、同活动不同连接阻塞、不同活动独立、提交后最新快照、外层关联失败整体回滚释放锁、跨JVM时区映射及毫秒时钟，并保留C纯判断和原MVC回归。未启用独立MySQL环境时这些数据库测试明确跳过，不得记为通过。

Flyway在MySQL8.4上的兼容性提示沿用既有说明，本轮保留日志，不擅自升级依赖。真实报名并发、候补转正、权限端到端与完整NFR仍需后续验证。运行结果在执行后记录，不预填。

## 接续责任

C评审本轮B实现，接入时开上述外层事务并提供统一占额、报名失效和转正服务。A继续真实认证/CurrentUser和社团/页面协作。B继续社团及活动创建、审核、关闭、容量、取消等分步实现，并在字段/状态变更时同步契约、迁移和测试。未决Q-06/Q-11/Q-12不由技术接口默认解决；本轮不将1.3、2.1或3.1整条故事标完成。

## 本轮实测结果

2026-11-08，MySQL8.4.13独立实例：活动锁12项真实数据库测试、C纯判断67项、MVC3项、时钟1项全部通过。该轮账号数据库9项明确跳过，随后另起隔离实例执行账号回归：9项账号数据库测试通过，打包账号初始化、重复初始化及凭据组互斥检查通过，证明新增V3未破坏原初始化流程；账号回归轮的活动锁11项明确跳过。两轮独立数据库测试合起来覆盖92个不同测试用例，不把跳过算通过或把重复执行的回归数量相加。

证据见 [活动锁摘要](verification/B-event-access/event-summary.json)、[活动锁Maven原始记录](verification/B-event-access/event-maven-output.txt)、[账号兼容回归摘要](verification/B-event-access/account-regression-summary.json)、[账号回归Maven原始记录](verification/B-event-access/account-regression-maven-output.txt)。证据是B本机结果，C正式评审及独立复现另行记录。

最终活动锁轮补测已覆盖：V2既有账号全部字段保留、成功等待后读取最新容量、等待期间跨过截止后按锁后时间拒绝，以及不同JDBC会话时区的UTC映射。测试脚本变更口令前核对服务端数据目录，正常关闭失败时只终止本脚本启动的实例。

## 2026-11-09 C复核意见跟进

我接受C提出的成功等待测试补强：线程启动和200ms超时不能证明已进入数据库锁等待。现改为等待连接先提供真实CONNECTION_ID，由独立只读观测连接（默认连接Performance Schema且不能读取账号表）查询MySQL的data_lock_waits/data_locks/threads，精确匹配本次持锁/等待连接、当前隔离库、club_event主键记录1及WAITING→GRANTED依赖。只有观测到实际依赖且等待者未结束，才更新容量、推进可控时钟并提交持锁事务，随后检查最新容量和锁后截止判断。25ms间隔仅用于观测轮询，10秒是失败上限，均不作为已发生等待的证据；无证据会失败，不退回固定延迟判断。

实际依赖行以EVENT_LOCK_WAIT_EVIDENCE记录在本轮Maven日志，并由脚本校验后写入event-summary.json的lockWaitEvidence。临时观测凭据不输出，环境变量在清理后恢复，生产账号和开发库权限不变。

原理依据：[MySQL data_lock_waits说明](https://dev.mysql.com/doc/refman/8.4/en/performance-schema-data-lock-waits-table.html)及[data_locks说明](https://dev.mysql.com/doc/refman/8.4/en/performance-schema-data-locks-table.html)。这些表记录等待锁与持有锁之间的实际依赖；本轮不通过线程启动或Future尚未返回推断数据库状态。

C已报告本人电脑复现83项通过、9项账号测试跳过，尚未Approve。这是C的反馈，不冒充本人的运行记录或最终批准。B修订后的实际运行结果在执行结束后记录。

### 报名迁移与删除约定

我同意C报名表引用club_event.event_id，使用ON DELETE RESTRICT：有报名关联的活动禁止物理删除，活动取消仍通过状态变更、报名失效和历史保留实现，不级联删除报名。此处记录B对C提案的接受，不等于C的V4已经实现或执行。

本轮已核对远端现有分支，没有发现V4；B为C报名存储安排V4，执行顺序V1→V2→V3活动表→V4报名存储。A及其他成员后续新增迁移需避开这一安排，实际落文件前仍须同步核对；未推送的本地分支不在远端检查范围内。本轮没有创建V4、改写V1/V2/V3或替C设计报名表。生命周期映射、停用规则和完整业务验收继续保留原边界。

本次修订实测：2026-11-09，在MySQL8.4.13新隔离实例中83项通过（活动MySQL12、C纯判断67、MVC3、时钟1），9项账号测试明确跳过。实际观测到等待连接53被持锁连接52阻塞，当前库club_event/PRIMARY/记录1的请求状态WAITING，持有状态GRANTED；观测发生在持锁事务提交前，之后最新容量及截止判断断言通过。原始记录和锁等待证据已更新到上述event-maven-output.txt/event-summary.json。连接ID只对应这一运行，复现时以新记录为准。未重跑账号专项、不把旧账号证据误记为本轮新执行。

独立代码复核建议已落实：观测账号不再读取业务库，只有三张Performance Schema表的SELECT权限；实测断言其不能读取app_user。等待线程若在返回连接ID前失败，原始异常会传回主线程，不再只留下超时。最终隔离复测仍为83项通过、9项账号测试跳过，无失败或错误。


## 2026-11-10：C报名接入的生命周期补充

我在本轮采用四个最小代码PENDING_REVIEW、REJECTED、PUBLISHED、CANCELLED，供A/C核对。当前EventLifecycle新增cancelledForRegistration()：仅PUBLISHED返回false、CANCELLED返回true，其他代码抛出内部EventRegistrationStateException；false不代表允许新增，关闭/截止/社团停用及既有重试规则仍分别检查。原先“过渡值对象/未定义枚举”描述是本补充前的边界，完整Q-06状态机仍未完成。详细映射、调用方式和真实验证范围见 [生命周期接入说明](design/event-lifecycle-contract.md)。本次不改活动锁签名、数据库迁移或C生产报名服务。
