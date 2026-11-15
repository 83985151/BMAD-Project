---
title: 'Story2.7 AC2 本人取消资格判断补缺'
type: 'feature'
created: '2026-11-15'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
baseline_commit: '0adbba4e67d4c22f2d1ac3de7a8d0bb5caf4c64f'
context: []
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

集中补齐 C 在 PR52 指出的 Story2.7 AC2：实现可实际调用的本人取消资格判断，并用真实 MySQL 证明手动关闭后截止前仍允许本人 EFFECTIVE/PROMOTED/WAITLISTED 取消资格，且与新增报名门禁区分。资格身份只取可信学生上下文，在同一活动锁保护下重读当前记录和服务端 UTC 毫秒时间；到达截止、活动取消/非已发布、无本人记录或已取消/失效均不能取得资格。社团停用不得被套用为取消拒绝条件。

本次只读判断及证据，不实现取消写入、HTTP、释放名额、递补或幂等协议，不新增迁移、不修改 V1–V9。集中验证、文档及独立复核后统一提交；2.7 送 C 正式评审前不能标 done，不改变3.3/3.4或完整NFR状态。

</frozen-after-approval>

## Implementation Notes

- 无意图缺口或不可逆变更；小型内部服务、隔离MySQL专项、运行器和集中证据。新分支从PR52文档增量0adbba4开始，当前不向PR52加入生产代码。
- 复用 JdbcEventRegistrationAccess 的真实活动FOR UPDATE及非只读READ_COMMITTED守卫、JdbcRegistrationRepository.current 的本人绑定查询、AccessAuthorizer/CurrentUserProvider、BusinessTime。报名表仅查询，不改已有仓储写方法。
- 新内部服务 StudentCancellationEligibilityService.evaluate(eventId)，仅从可信上下文获得studentId，不接受客户端身份/报名ID/时间。返回资格、内部原因和取值时间，结果是即时快照，未来3.3必须在其同一取消事务内重新调用，不得缓存作许可。
- 用真实关闭服务及现有RegistrationWriteService对照新增拒绝；验证三种参与状态、本人隔离、到点/过点/纳秒截断、非发布/取消、停用社团、只读七表保留，及真实活动锁等待后跨截止/活动取消的最新结果。旧120条贯通与已签认锁/回滚证据复用，不重复计数。
- 测试使用独立随机数据库/端口，实际V1–V9、可信SecurityContext（不冒充Session HTTP）；本次不增加对外端点。
- 初次运行 e14f7b6e8217：9项发现、8通过、1失败；失败为证据快照导出缺JavaTime模块，保留failure.json并清理实例/恢复环境，未导出为成功。已补注册时间模块。
- 独立盲审后集中补强为11项：增加本人状态等待后重读、调用方事务持锁到提交、非UTC时区及毫秒截止、非可信身份边界；运行器验证结构化结果完整性与4条等待后的实际决策，并移除无用HTTP/浏览器脚手架。

## Review Triage Log

- medium / patch：原锁等待只改活动/时间，未覆盖本人当前报名被改变；新增current-before-eligibility精确活动锁等待及提交CANCELLED后拒绝断言。
- medium / patch：原未证明加入并保持外层事务；新增evaluate返回后外层仍持锁、另一连接精确等待至外层提交的实证。
- medium / patch：原截止为整秒且仅UTC默认时区；改用.987毫秒截止并在America/Los_Angeles默认时区下验证纳秒边界和UTC结果，finally恢复时区。
- medium / patch：原鉴权缺未认证token和已认证非可信principal；补真实CurrentUserProvider依赖链拒绝这两类上下文及七表不变。
- medium / patch：原结构化结果未校验完整性；现要求非空结果、全部拒绝原因、三种关闭后参与状态及四条等待到结果的活动ID绑定。
- medium / patch：原等待场景未导出最终决策；现输出scenario/eventId/可信学生/当前状态/资格/评估时间，分别与精确等待证据关联。
- low / patch：上下文缓存保留原AC2缺实现描述；最终记录改为候选实现及验证状态，不提前声称C已正式签认。
- low / patch：运行器复制了未用HTTP/浏览器/账号初始化及额外schema；已删无用函数、API端口、后端/浏览器清理和club_events库，只验证本轮MySQL和构建进程。

## 最终验证（2026-11-15）

成功运行3cde7ac6c86e：11项真实MySQL测试，0失败/错误/跳过；4条精确活动PRIMARY锁等待。关闭后EFFECTIVE/PROMOTED/WAITLISTED资格、UTC毫秒/非UTC时区、可信身份/本人隔离、外层事务和七表零业务写入均已覆盖。成功摘要仅在进程清理、精确环境恢复与残留0后发布。独立盲审8项逐一处理，无延后项。

实现及本地验证完成后，Story2.7已送C评审；C在[PR54](https://github.com/83985151/BMAD-Project/pull/54#issuecomment-6888493879)复核7eb4aa0并确认done条件，现按要求统一同步故事、sprint及当前说明为done，仅文字增量待C核对批准，无需补测。PR52已合并（eb50edb），此前基线和原始执行记录保持不变。完整学生取消/HTTP/递补及3.3/3.4保持原状态，V1–V9不变。证据目录docs/verification/B-story27-cancellation-eligibility。
