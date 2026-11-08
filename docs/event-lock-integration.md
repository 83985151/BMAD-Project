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
| lifecycle | 非空、无首尾普通空格的ASCII代码，最长40；暂不定义完整状态枚举 |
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

工具启动全新本机实例、随机端口和 `b_event_lock_` 随机库，临时密码不打印、不提交。只授权本次测试库，结束时关闭本次实例；数据及诊断保存在忽略的 `.local/event-lock-tests/`，不重置已有开发库。通过clean package避免残留类或旧报告冒充结果。

验证范围包含V2升级V3、迁移校验及重跑、字段约束/主键、无事务/只读/隔离/跨数据源拒绝、同活动不同连接阻塞、不同活动独立、提交后最新快照、外层关联失败整体回滚释放锁、跨JVM时区映射及毫秒时钟，并保留C纯判断和原MVC回归。未启用独立MySQL环境时这些数据库测试明确跳过，不得记为通过。

Flyway在MySQL8.4上的兼容性提示沿用既有说明，本轮保留日志，不擅自升级依赖。真实报名并发、候补转正、权限端到端与完整NFR仍需后续验证。运行结果在执行后记录，不预填。

## 接续责任

C评审本轮B实现，接入时开上述外层事务并提供统一占额、报名失效和转正服务。A继续真实认证/CurrentUser和社团/页面协作。B继续社团及活动创建、审核、关闭、容量、取消等分步实现，并在字段/状态变更时同步契约、迁移和测试。未决Q-06/Q-11/Q-12不由技术接口默认解决；本轮不将1.3、2.1或3.1整条故事标完成。

## 本轮实测结果

2026-11-08，MySQL8.4.13独立实例：活动锁12项真实数据库测试、C纯判断67项、MVC3项、时钟1项全部通过。该轮账号数据库9项明确跳过，随后另起隔离实例执行账号回归：9项账号数据库测试通过，打包账号初始化、重复初始化及凭据组互斥检查通过，证明新增V3未破坏原初始化流程；账号回归轮的活动锁11项明确跳过。两轮独立数据库测试合起来覆盖92个不同测试用例，不把跳过算通过或把重复执行的回归数量相加。

证据见 [活动锁摘要](verification/B-event-access/event-summary.json)、[活动锁Maven原始记录](verification/B-event-access/event-maven-output.txt)、[账号兼容回归摘要](verification/B-event-access/account-regression-summary.json)、[账号回归Maven原始记录](verification/B-event-access/account-regression-maven-output.txt)。证据是B本机结果，C正式评审及独立复现另行记录。

最终活动锁轮补测已覆盖：V2既有账号全部字段保留、成功等待后读取最新容量、等待期间跨过截止后按锁后时间拒绝，以及不同JDBC会话时区的UTC映射。测试脚本变更口令前核对服务端数据目录，正常关闭失败时只终止本脚本启动的实例。
