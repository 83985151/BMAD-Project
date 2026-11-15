# 本人取消资格内部服务

Story2.7 AC2 的资格实现是 `StudentCancellationEligibilityService.evaluate(eventId)`。它是 Spring 内部应用服务，不是取消动作，也没有新增 HTTP 端点。操作者只取既有 `AccessAuthorizer` 的可信 STUDENT 上下文；不接收学生ID、报名ID、当前状态或客户端时间。

服务使用非只读 READ_COMMITTED 事务，先通过 `JdbcEventRegistrationAccess` 锁同一活动，再通过 `JdbcRegistrationRepository.current(studentId,eventId)` 查询本人的当前记录，最后取 `BusinessTime` 的服务器 UTC 毫秒时间。所有路径只有查询和必要行锁，不更新活动、报名、请求、历史或队列。

| 当前锁内事实 | 资格 |
| --- | --- |
| PUBLISHED，now<deadline，本人 EFFECTIVE/PROMOTED/WAITLISTED | ELIGIBLE |
| 已手动关闭或社团停用，但仍满足上一行 | 仍为 ELIGIBLE；不复用新增报名的关闭/社团启用门禁 |
| now=deadline 或 now>deadline | DEADLINE_REACHED |
| 活动取消、待审核、驳回或未知生命周期 | EVENT_NOT_PUBLISHED |
| 无本人当前记录、只有他人/其他活动记录，或本人 CANCELLED/EVENT_INVALIDATED | NO_CANCELLABLE_REGISTRATION |

返回 `eligible`、内部 `Reason` 及 `evaluatedAt`；这些原因不是新分配的公共 HTTP 业务码。非法身份/角色、活动不存在、非法活动ID及不兼容的已有事务沿用既有依赖的拒绝行为，不吞掉异常或默认放行。请求冲突优先级、重复取消和管理员异常处置不由本服务决定。

资格只代表读取当时的事实。独立调用返回后，该事务的活动锁会释放，因此结果不能缓存作下一次取消的许可。未来 Story3.3 必须在同一取消外层事务中调用，取得后续必要锁后仍需按既定契约重检状态/服务器时间，随后执行其自己的原子写入；本服务加入调用方事务并持有活动锁直至外层提交/回滚。只读或非 READ_COMMITTED 外层事务会被活动锁守卫拒绝。

本次不实现学生取消请求/HTTP/确认页面、取消幂等、名额释放、历史追加或递补，不改变3.3/3.4负责人、依赖和状态，不新增或修改迁移。资格判断通过不表示已经取消成功。验证入口为 `scripts/Test-StudentCancellationEligibility.ps1`；实际结果在执行完成后统一归档，不以普通环境跳过测试冒充 MySQL 通过。
