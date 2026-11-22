---
story_id: '4.3'
epic: 4
title: 管理员按明确规则处置异常报名并留痕
status: draft
structure_approved: true
structure_approved_by: user
structure_approved_date: 2026-10-28
owner: C
owner_confirmed: false
reviewer: A
priority: P1
priority_confirmed: false
depends_on: ['3.3', '3.4', '3.5', '4.1', '4.2']
requirements: ['FR-009', 'NFR-001', 'NFR-004', 'NFR-005', 'NFR-006']
architecture: ['ADR-002', 'ADR-003', 'ADR-004', 'ADR-005']
open_questions: ['Q-05']
resolved_questions: ['Q-01', 'Q-03', 'Q-09']
business_rules: '../confirmed-business-rules.md'
updated: 2026-11-22
---
# Story4.3 管理员处置异常报名

S43-D2和docs/design/admin-registration-remediation-contract.md为确定实现依据，A/B固定回复链接见该契约。原条件AC由下列确定验收替代；状态不标完成，Q-05独立未决。C实现、A正式评审、B工程协调。

1. Given ADMIN人工核实MANUAL_POLICY_VIOLATION，When以唯一ADMIN_CANCEL和规范化1–1000码点原因提交，Then服务端Principal取actor，严格校验角色、CSRF、活动归属及当前EFFECTIVE/PROMOTED/WAITLISTED，其他类型动作拒绝。
2. Given PUBLISHED且必要锁后now<deadline，When开放活动有效/转正取消，Then ADMIN_CANCELLED释放一额最多FIFO递补一人；候补取消只退出。手动关闭可取消但不递补；社团停用不得阻止合法处置或递补。截止/取消/其他生命周期拒绝新写。
3. Given成功管理员取消，When学生再次自助报名或请求恢复，Then拒绝；学生主动CANCELLED重报规则不变。本人/负责人/Excel仅管理员取消状态时间，不泄内部reason/type/actor；活动公开取消原因规则保持。
4. Given操作者+精确requestId已有成功回执，When同规范化参数重试，Then先确认成功而不受后来生命周期变化影响，无重复副作用；异参409，新key旧round/version409。
5. Given真实MySQL并发及逐阶段失败注入，When以活动锁优先+报名稳定主键锁RC写事务执行，Then状态/队列/转正/历史/审计receipt/首次投影同事务，任一失败整体回滚；确认旧成功必须写事务结束释放锁后独立只读RR读。
6. Given真实处置，When4.2查询REGISTRATION，Then recordId=REGISTRATION:<id>、objectId报名ID另eventId，ADMIN_CANCEL完整内部原因仅管理员可见；新v2游标rank2/1/0稳定降序，旧无版本400明确拒绝并有页面刷新入口，EVENT语义保持。
7. Given新私有GET/POST和身份变化，When响应过期/上下文不匹配/网络未知，Then按精确认证scope和代际保护丢弃旧响应、清旧数据或明确UNKNOWN，不无条件重放写、不扩角色权限。

数据仅追加B分配V11，V4新状态/动作/前后态、V9来源结构约束及应用白名单同步扩展；ADMIN_CANCEL历史真实管理员executor/trigger NULL，PROMOTE SYSTEM/ADMIN_CANCEL/真实触发管理员。一表兼追加审计和成功回执，不将学生历史冒用管理审计。此处为待实现验收，不预填PASS。
