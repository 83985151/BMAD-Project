---
title: 已合并报名契约的B活动加锁基础能力
type: feature
created: 2026-11-08
status: done
route: oneshot
---

<frozen-after-approval>

## Intent

我在用户已更新的 main ba0faeb648a0ad98f344574db965c821f531c501 上接续既有活动锁代码，向 C 交付 PR6 约定的 EventRegistrationAccess/LockedEvent 和 UTC 毫秒时钟。复用原 feat/B-event-lock，不带回旧文档/旧证据，不改 C 已合并的报名判断策略或 A 的认证入口。

本次是独立技术增量，不等于完成1.3或2.1：在独立分支加入最小 club_event 的 V3 迁移，保留 V1/V2；列仅覆盖已接受的活动快照，不新增生命周期动作、报名/社团表、负责人归属或 HTTP 写入口。活动状态暂为非空代码值对象，未知状态原样返回但不提供任何默认放行逻辑。club_id保留正数关联位置，社团外键待1.3正式结构确定再追加迁移；文档明确为结构接入方案、由C评审，不冒充全部业务规则已确认。迁移只在全新隔离测试实例执行，不修改当前开发库。

调用方已有同一数据源、同一线程、非只读 READ_COMMITTED 事务才可取活动行锁；无事务、错误数据源/隔离、只读、非法ID均拒绝，不存在明确异常。关闭/取消/截止信息仍返回给C判分支，不另存占额、不重试局部步骤。锁保留到外层提交/回滚。deadline按 UTC DATETIME(3) 显式映射到 Instant；取得锁后由调用方读取 BusinessTime.now()。未增加账号/社团停用或完整状态机决策。

真实 MySQL 验证从 V2 升到 V3、迁移重跑、最小字段约束、同活动锁阻塞、不同活动独立、外层关联写整体回滚、最新快照及UTC；原基础和C判断测试保留。脚本随机端口/独立库/临时密码、不输出秘密；clean package避免跨分支旧类残留。更新接入说明、README、项目上下文与独立状态项；不将整条故事标完成。自动复核后本地提交，按已授权交付步骤推送独立PR供C评审，不自动合并。

</frozen-after-approval>

## Implementation Notes

- 修复BMAD启动环境：本进程临时目录使用工作区 work/bmad-temp，并在授权环境访问项目；未修改全局权限。

- 首轮真实迁移发现MySQL禁止CHECK引用AUTO_INCREMENT列；删除该冗余约束，保留BIGINT自增及服务入口正ID校验，其他字段CHECK保留。失败仅发生在新建隔离实例，无开发库迁移被修改。

- 最终验证覆盖12项活动MySQL、67项C纯判断、3项MVC、1项时钟；另独立库9项账号MySQL及打包初始化重复/互斥回归通过。不同运行的跳过明确保留，不混算成同轮全部执行。

## Review Triage Log

- false：原复核认为外国事务默认非自动提交可能绕过守卫；核对Spring JDBC 6.2.19实现及支持用法后撤回。Spring注入代理的MANDATORY按本数据源ConnectionHolder.isTransactionActive拒绝未参与事务的同步连接；手工new绕过代理不是支持入口。
- medium / patch：隔离脚本仅按端口就绪可能连到其他实例。变更账号前校验@@datadir；只有确认归属后才允许端口shutdown，否则仅清理本脚本启动的进程句柄。二次复核发现的错误目标清理分支也已修复。
- medium / patch：正常shutdown失败可能遗留测试实例及丢失随机凭据。新增仅针对本脚本Process对象的退出兜底，保留本次数据和日志，不管理其他进程。
- low / patch：原迁移测试不足以证明已有账号保留。V2预置真实BCrypt账号，V3升级及重跑核对ID/摘要/角色/状态/UTC时间全部相同。
- medium / patch：原锁测试分别证明阻塞和新事务可见，但缺成功等待后最新快照。新增等待者成功取得锁后读取更新容量。
- medium / patch：原时钟与锁测试分离。新增可控时钟在等锁期间跨截止，锁后取得截断时间并调用C纯判断拒绝；不冒充真实身份或报名持久化测试。
- low / patch：时区覆盖缺非UTC数据库会话。现已覆盖UTC、+08和-05会话与不同JVM时区组合，返回相同Instant。

- 最后一轮真实MySQL复测通过，独立实例正常退出；已核对主分支仍为上述基线且无V3冲突。此done只代表本次活动锁技术增量，不替代成员C批准或完整业务验收。
