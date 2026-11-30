---
title: 实验A正式执行人记录修正
type: bugfix
created: 2026-11-27
status: done
route: oneshot
baseline_commit: 550373362e5dbfb3b70c4221d26db1174c5cec9b
---
<frozen-after-approval>
## Intent
按PR99的C评审统一采用B执行正式X/Y、C复核证据并纳入复盘；更新交接、分工、模板和CLI记录校验。使用与历史准备记录明确区分的正式记录契约，保留会话/哈希绑定及完整最高PENDING_JOINT_REVIEW。核实团队宿主决定，未找到批准不得补造，保持BLOCKED并给决定入口。不运行正式实验、不改任务评分和产品。
</frozen-after-approval>
## Implementation Notes
小范围记录契约及文档修正，无产品/运行环境变更。已核对远端main 03e3a39及PR99评审：C明确要求新分工，PR99未见A/C批准Linux方法的正式决定；用户已选择CLI是执行授权，不等同团队方法签核。历史证据不改写。

定向4/4通过；模板实际exit2且BLOCKED；WSL安装校验器及六类模板哈希匹配，未改生命周期/产品/评分。

## Review Triage Log

- medium/patch：附属JSON缺契约，补capabilities/profile/check/review模板和填表哈希顺序。
- medium/patch：负向断言可被PROFILE_BINDING掩盖，重绑后断言目标issues；补附属旧scope和合法operator重绑对照。
- medium/patch：宿主方法决定缺适用版本，增加approvedRevision完整SHA并绑定profile，人工核对实际范围。
- medium/patch：C复核落地不清，指定按runId归档review、B原记录路径+SHA和复盘引用及异议字段。
