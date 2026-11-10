---
title: 'PR20 精确锁等待证据'
type: 'bugfix'
created: '2026-11-10'
status: 'done'
route: 'oneshot'
baseline_commit: 'f47ec583059a6a2d991bf33d1494d0762757b236'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

我按C对PR20的反馈补强三个活动创建并发用例：精确匹配本次等待连接、持锁连接及表/PRIMARY主键，确认WAITING依赖后才提交持锁事务，并保存可复核观测。沿用隔离MySQL，不改活动业务、迁移或Story2.2，不推送或发评论。

</frozen-after-approval>

## Implementation Notes

复用PR9已通过复核的performance_schema三表及threads关联方式，独立只读观测数据源；同一外层事务在业务调用前记录等待连接ID。三个场景分别为停用先提交（club）、调离先提交（app_user）、创建先提交（club）。不再以表级COUNT或线程启动信号证明阻塞；异常不能冒充成功等待。脚本验证三条结构化记录后保存summary及原始日志。


## Verification

隔离MySQL17/17通过，三个真实主键等待及反向连接/其他键排除均确认；脚本三记录校验通过。环境恢复26/26。原始输出和结构化观测见docs/verification/event-creation-checks.md及JSON追加记录。业务/迁移/前端不变，不重复全量验证；Story2.1仍review，C复核待办。

## Review Triage Log

独立只读复核已完成，四项建议逐项判定：

- 真实第三方等待负向对照：low/reject。本轮SQL同时约束两端连接，已验证反向连接拒绝；未证明其会误认其他连接。另建多方阻塞夹具会扩大本次证据修复，不按凑数量增加测试。
- 同表其他键的活跃等待对照：low/reject。两侧LOCK_DATA均与指定主键比较，key+1查询为空；实际三行证据精确匹配，未发现错误证据能通过。不另造测试来逐条镜像SQL。
- schema/table/index逐条件负向对照：low/reject。查询双侧均约束schema/table，双侧PRIMARY/RECORD，原始实际行已保存；建议属额外突变覆盖，本轮没有缺陷依据。
- 锁模式未作为谓词：maybe-false/low，reject。当前READ_COMMITTED完整主键查找的三个实际观测均为REC_NOT_GAP，未找到纯GAP误报的可达路径；记录模式但不为未来未证实路径增加门禁。

本规格done仅表示局部修复和内审完成，不代表C批准、PR合并或完整NFR通过。Story2.2方案保留未跟踪，未混入本次提交；未推送、未发评论。
