---
story_id: '4.3'
epic: 4
title: 管理员按明确规则处置异常报名并留痕
status: done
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
updated: 2026-11-24
---
# Story4.3 管理员处置异常报名

S43-D2和docs/design/admin-registration-remediation-contract.md为确定实现依据，A/B固定回复链接见该契约。原条件AC由下列确定验收替代。PR79实现已合并，A在PR80正式签收七条AC，B据此登记done；Q-05独立未决。C实现、A正式评审、B工程协调。

1. Given ADMIN人工核实MANUAL_POLICY_VIOLATION，When以唯一ADMIN_CANCEL和规范化1–1000码点原因提交，Then服务端Principal取actor，严格校验角色、CSRF、活动归属及当前EFFECTIVE/PROMOTED/WAITLISTED，其他类型动作拒绝。
2. Given PUBLISHED且必要锁后now<deadline，When开放活动有效/转正取消，Then ADMIN_CANCELLED释放一额最多FIFO递补一人；候补取消只退出。手动关闭可取消但不递补；社团停用不得阻止合法处置或递补。截止/取消/其他生命周期拒绝新写。
3. Given成功管理员取消，When学生再次自助报名或请求恢复，Then拒绝；学生主动CANCELLED重报规则不变。本人/负责人/Excel仅管理员取消状态时间，不泄内部reason/type/actor；活动公开取消原因规则保持。
4. Given操作者+精确requestId已有成功回执，When同规范化参数重试，Then先确认成功而不受后来生命周期变化影响，无重复副作用；异参409，新key旧round/version409。
5. Given真实MySQL并发及逐阶段失败注入，When以活动锁优先+报名稳定主键锁RC写事务执行，Then状态/队列/转正/历史/审计receipt/首次投影同事务，任一失败整体回滚；确认旧成功必须写事务结束释放锁后独立只读RR读。
6. Given真实处置，When4.2查询REGISTRATION，Then recordId=REGISTRATION:<id>、objectId报名ID另eventId，ADMIN_CANCEL完整内部原因仅管理员可见；新v2游标rank2/1/0稳定降序，旧无版本400明确拒绝并有页面刷新入口，EVENT语义保持。
7. Given新私有GET/POST和身份变化，When响应过期/上下文不匹配/网络未知，Then按精确认证scope和代际保护丢弃旧响应、清旧数据或明确UNKNOWN，不无条件重放写、不扩角色权限。

数据仅追加B分配V11，V4新状态/动作/前后态、V9来源结构约束及应用白名单同步扩展；ADMIN_CANCEL历史真实管理员executor/trigger NULL，PROMOTE SYSTEM/ADMIN_CANCEL/真实触发管理员。一表兼追加审计和成功回执，不将学生历史冒用管理审计。上述为已签收的实现及验收依据，实际证据与执行身份以签收矩阵为准，不将全部描述扩展为本轮重新执行。

## 正式签收与状态登记

- 实现PR79最终提交：`560bb6163c46e3a3974bdc05309b724712bf9576`；合并提交：`678666cff59f194b88e0cc7aa24a06d95d92e270`。
- [A对最终实现的批准](https://github.com/83985151/BMAD-Project/pull/79#pullrequestreview-6021629793)与[A在PR80的整故事正式签收](https://github.com/83985151/BMAD-Project/pull/80#pullrequestreview-6023002297)分开记录。PR80已合并，B于2026-11-24按签收结论登记状态，未运行新增测试。
- [七条AC签收矩阵](../../../../docs/verification/C-story43-signoff-20261123/signoff-matrix.md)及[B状态登记索引](../../../../docs/verification/B-story43-status-registration.json)保留作者执行、A独立执行及历史引用的不同范围。
- 最终pending修复的真实浏览器导航/刷新恢复、结构完整旧游标页面及跨页、本批下载HTTP状态码/响应头、物理断网、压力与未覆盖的全部成对并发仍为NOT_RUN。旧浏览器/WPS材料只绑定旧实现，不证明最终pending浏览器复验。
- A明确上述限制不作为本次签收前置阻断；done不代表全部NFR、Q-05、其他故事或整个项目完成，也不要求为此全量重跑。
