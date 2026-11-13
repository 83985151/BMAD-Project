# 活动取消B侧准备契约（V8与历史数据规则已由A确认）

依据 spec-2-8-take-down-event-preparation.md。当前交付为PR38的B侧准备切片，C生产接入及完整联合验收仍待完成。下架即永久取消，保留历史及公开原因，不提供恢复。2026-11-13 A已明确决定V8正式分配及历史数据处理；以下带日期的早期提案/仅本地限制仅保留为历史。

生产失效接入的测试数据、HTTP步骤、快照、回滚和争锁矩阵见[联调手册](../verification/event-cancellation-integration-runbook.md)。A已在PR42正式确认EVENT_CANCEL规则：实际EFFECTIVE/PROMOTED/WAITLISTED转EVENT_INVALIDATED时version_no恰+1，保留registration_id、round_no、wait_seq及原请求关联，恰追加一条前后状态/新版本/真实管理员/同一传入UTC毫秒时间/公开原因正确对应的EVENT_CANCEL历史；既有CANCELLED和EVENT_INVALIDATED及无状态变化记录原样保留，不增版本或历史。与活动取消同事务整体提交或回滚，不递补、不新建轮次、不改旧历史或请求。

EVENT_CANCEL使用V4已有operator_user_id、occurred_at、reason；V9存在时executor_type、trigger_source均保持NULL，不套用PROMOTE编码。V8继续记录活动级正式取消审计。不需要V10，不新增迁移，V1–V9均不回写。F05仅验证事务提交前最终结果读取失败的整体回滚；提交后响应丢失归U01未知结果核实，不能回滚已提交事务。上述为A已确认业务规则，生产适配器与联合验收仍待完成。

## HTTP 与输入

仅可信 Session ADMIN。保留既有 CSRF；GET /api/admin/event-cancellations?afterId=0 按正主键升序返回最多100条 PUBLISHED 活动（含手动关闭/截止/停用社团）；游标为0或正BIGINT。GET /api/admin/event-cancellations/{eventId} 读取活动、原取消审计及 cancellationToken。ID全部按字符串传输。

POST /api/admin/event-cancellations/{eventId}/cancel 只收 {"reason":"公开原因"}。拒绝未知字段、非对象、非文本、非法Unicode代理字符；去Unicode White_Space首尾空白后1–1000个Unicode码点。前端插值作为纯文本展示。首次取消必须提供当前详情的精确 If-Match，不接受缺失、通配符、旧token。token摘要覆盖完整活动及最近审核摘要和取消审计。

200 返回 {event,cancellation,cancellationToken}，取消审计包含可信actorUserId、UTC毫秒cancelledAt、action=CANCEL、原公开原因和处理前快照。取消活动的合法重复请求在认证、授权、请求结构和原因格式校验后只读返回原结果；忽略其If-Match及新原因、不依赖C适配器、不写入和不追加审计。因此旧的不同原因请求不能覆盖原原因。PUBLISHED旧快照返回409。

401 AUTH_REQUIRED；403 ACCESS_DENIED（包括CSRF）；400 INVALID_EVENT_INPUT及fieldErrors；不存在或非法资源ID 404 RESOURCE_NOT_FOUND；状态/快照/锁冲突409 EVENT_CONFLICT；缺少或多于一个适配器409 EVENT_CANCELLATION_DEPENDENCY_NOT_READY（零写入）；内部数据、服务或结果读取失败500且整体回滚，不把未知结果当失败重试。

## 事务和 C 端口

EventCancellationRegistrationPort.invalidate(eventId,actorUserId,cancelledAt,publicReason) 是唯一协作端口，B不提供生产实现，不读取或修改报名表，不安装空操作成功适配器。C必须以 MANDATORY 加入同一数据源非只读 READ_COMMITTED 事务，先活动主键锁，再相关报名锁，禁止 REQUIRES_NEW、异步、吞异常和独立提交。调用前后检查实际连接与事务。端口须把EFFECTIVE/PROMOTED/WAITLISTED统一失效、追加历史、保留学生主动取消及其原因、不递补；所需报名审计也在同一事务。C应在生产接入时提供连接和失败回滚证据，不能以接口上的事务注解代替实现验证。

B在活动锁内重读当前状态及快照；只允许PUBLISHED→CANCELLED，与手动关闭、截止及社团启停无关，未知状态拒绝。状态/原因条件更新、C失效、取消审计、最终结果读取均在同一事务，任何异常整体回滚。已取消重复分支不执行写入。审计单独追加到event_cancellation_history，event_id唯一，动作只能CANCEL；不向V7审核表写CANCEL。不存在恢复入口。

取消先提交：后续报名在同一活动锁后重读CANCELLED并拒绝。报名先提交：随后取消统一失效。测试使用独立fixture表和测试适配器，明确不代表C生产报名集成。A公开查询已有PUBLISHED过滤，本次不修改A代码；本地基线尚未含A查询实现，实际查询集成留待整合验证。本人历史由C接入。

## V8正式分配与历史数据处理（A确认，2026-11-13）

A在用户转述的明确业务决定中正式将V8分配给Story2.8；PR37为文档契约，不占用迁移版本。V1–V7保持不可修改。V8仅扩展public_cancellation_reason至VARCHAR(1000)，新增只追加event_cancellation_history，记录真实管理员、服务端UTC时间、CANCEL、公开原因和取消前快照；event_id唯一，不伪造审核记录，不提供恢复。

V8之前已有CANCELLED但没有取消审计的记录，保留原活动状态、原公开原因及既有审核/报名记录。V8不虚构回填；重复读取/合法重复取消允许cancellation detail为空，不视为一次新取消。不能以当前管理员、迁移执行时间、默认原因或伪快照补造正式审计。该统一规则无需等待所有开发库均为0，也不阻断本次B侧准备PR。

B本机127.0.0.1:3307/club_events已于2026-11-13只读核查，旧CANCELLED活动0条；当时Flyway为V1–V3，无取消审计表或registration_current。本次只启动数据库核查，未启动应用、执行迁移或写业务数据，之后恢复停机并独立确认无残留。A已接受该库结果；不能外推A/C或共享库也为0。

V8不得修改报名current/history/request/queue。C生产适配器启用前，在目标库只读检查以下残留（需已有C报名表）；无残留通过，有残留先单独、可审计治理。治理不得伪造历史操作者或时间，不改写学生主动取消记录，不触发递补，不扩大本PR。仅有旧审计缺口但无报名残留，按上述历史保留规则处理，不能擅自增加A已排除的合并阻断。

```sql
SELECT e.event_id, r.state, COUNT(*) AS remaining_count
FROM club_event e JOIN registration_current r ON r.event_id=e.event_id
WHERE e.lifecycle='CANCELLED'
  AND r.state IN ('EFFECTIVE','PROMOTED','WAITLISTED')
GROUP BY e.event_id,r.state ORDER BY e.event_id,r.state;
```

缺少报名表或检查失败不得记为“无残留”；应在生产C接入所需结构就绪后完成检查。数据治理由对应模块负责，不由B直接修改C报名表。完整Story2.8保持in-progress，待C生产失效、本人结果/名单/导出与联合验收，不因A本次确认而标done。

### 历史：迁移提案与远程检查（2026-11-12，现已由上述分配决定取代）

2026-11-12 落文件前执行 git fetch origin main、git ls-remote --heads origin，远程main=0bfccab94520017c8dfafee48d3ed3bfe943545f，main迁移止于V7，广告分支中无2.6/2.7迁移分支。V8__event_cancellation_history.sql仅为本地版本提案，合入前仍须A/C重新核对所有在途迁移，不声称已获版本分配批准。V1–V7不修改，不升级日常数据库。

## 前端结果核实

账号ID隔离的sessionStorage只保存目标活动ID，不保存原因或身份。首次发送前保存恢复标记；15秒超时、网络/5xx或409后阻止继续写入，仅显式GET核实并确认后解除。不自动重放。账号切换卸载并中止请求、忽略迟到结果；新账号不恢复其他账号请求。会话存储不可用时只读并要求恢复存储后显式确认。

V8已由A确认分配给Story2.8，将club_event.public_cancellation_reason从旧VARCHAR(500)扩为VARCHAR(1000)，支持完整1000个Unicode码点；V3及其他旧迁移不改。真实MySQL的1000中文/emoji完整保存和1001拒绝为既有验证，本次仅同步说明。

## 2026-11-12 接续验证与C接入清单

本次以main 06c89434c58ef875a94649c9952c6b20123a517e建立独立副本验证B补丁，副本通过后实际分支已备份、快进并恢复相同补丁；A列表/详情现已包含在实际分支，上文“基线尚未含A查询”是早前记录。公开查询HTTP与本人结果仍未验收。最新39个远程引用未发现V8+，并不替代正式版本协调。V8位于正常Flyway迁移目录，普通应用启动时会执行到配置库；本次只运行隔离测试，不启动日常应用或升级日常库。

C接入时需提供唯一生产实现，使用当前生产状态和历史模型而不是照搬独立fixture名称。必须同数据源、同连接、MANDATORY及活动先锁；EFFECTIVE/PROMOTED/WAITLISTED统一失效，保留既有学生取消，记录操作者/UTC毫秒时间/公开原因，不递补。需以生产数据证明活动、报名失效、历史、取消审计和最终结果读取任一失败全回滚，以及报名/取消双向串行。接口注解和调用方连接检查无法证明适配器内部不曾另开事务，需单独评审C实现。

随后核对取消活动在A列表/搜索/详情隐藏，C本人历史仍能按本人权限读取原公开原因，名单/导出不能把取消历史当当前有效。上述均为待验收清单，本轮不实现C生产写逻辑、不记完成。


## 2026-11-13 主线整合状态

现已整合PR34的main 4791e6ce19d0ebb70751589c09508bfebaba2c0e，仅包含已合并2.6，PR35仍open不提前合入。取消21/21含容量/取消双向精确活动锁等待，A公开查询的standalone MVC+真实MySQL已验证，真实Session HTTP仍未验收。负责人活动结果已显示获授权公开取消原因，纯文本保留换行；不恢复学生公开详情。V8仍为待A/C协调提案，生产C失效、本人/名单/导出及正式交叉评审继续待接入。


## 2026-11-13 HTTP安全边界验证

真实Session/CSRF拒绝边界已独立验证120项：登录轮换、旧cookie/旧或跨会话CSRF拒绝、真实角色/伪造身份拒绝、缺唯一C适配器409零活动/报名/审计写入、账号停用撤销及登出。51项清理/环境故障通过，独立进程残留0。不是成功取消与C失效全链路验收；成功取消后公开隐藏HTTP、本人/名单/导出仍待接入，既有未完成边界不因此关闭。


## 2026-11-13 PR提交基线

PR35已合并，本B侧准备现基于main a4c29ced43f5be1b077064c50b3b4e32afd583a8，同时保留2.6容量与2.7关闭。用户已授权提交、推送和创建供C评审的PR，取代早前仅本地限制；业务与模块写入边界不变。V8远程41引用无冲突，但仍是待A/C确认的迁移提案；完整生产取消、本人结果、成功取消后公开隐藏HTTP及正式评审不因提交PR而完成。
