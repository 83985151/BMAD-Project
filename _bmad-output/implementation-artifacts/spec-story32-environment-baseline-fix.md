---
title: 'Story3.2 隔离环境工具适配固定集成基线'
type: 'bugfix'
created: '2026-11-19'
status: 'done'
route: 'oneshot'
baseline_commit: '39ca09ce9f0c06556448b2ed8131853837504c51'
---

<frozen-after-approval>

## Intent

用户授权 B 在独立分支集中修复环境工具，使 Prepare/Verify/Reset 支持指定集成提交与其真实迁移、OPEN/FULL 数据基线。逐项定位不匹配，不硬改迁移总数、不删断言；保留迁移成功和校验和、源码/JAR、实例归属及夹具检查。适配取消 receipt 的外键清理顺序，失败时留下不含凭据的具名诊断。

仅在 B 新建的独立 MySQL 实例验证原始失败及完整 Prepare、Verify、Start、Stop→Reset→Verify→Stop。保护 C 的 F 盘失败现场和所有历史证据、账号与凭据，不访问日常库，不修改既有迁移或业务规则，不申请迁移编号。提交本地固定工具版本和证据，PR、评论、推送及合并由用户手动操作。D1/D2/名单浏览器复验及 Q-14 均不在本次验收范围，保持 NOT_RUN。

</frozen-after-approval>

## Implementation Notes

- 基线由 Git 读取并确认包含认证修复 33f6f57c85559e1465fdcf55b3f593651dcc99f1。
- 修改脚本 Story32-Environment.ps1、Test-Story32Environment.ps1，必要的任务专用迁移核验 CLI，以及集中交付记录。源码来自 -Revision 固定归档，工具版本另行记录，二者不混为同一 SHA。
- 无业务决策缺口，无产品状态变更；仅重置本次拥有的隔离夹具。正式评审保持 B→C。
- 已复现原始失败并逐项核对 12 条断言：只有迁移数 9/10 不符。V1–V10 Prepare 与 18 项工具自检通过；V1–V9 Prepare→Verify→Start→Stop→Reset→Verify→Stop 兼容链通过。全部本次实例已停止，源码清单及 JAR 保留。
- 迁移校验和负向测试实际拒绝 Verify，恢复原元数据后再次通过。取消回执采用合成 FK 夹具验证备份与 Reset，不冒充学生取消业务验收。首轮离线构建缺依赖及首轮自检连接失败均单列保留。
- 状态 done 仅表示本工具修复开发与本地验证完成，不改变任何产品 Story/Sprint 状态，正式 B→C 评审待用户发布。

## Review Triage Log

| 问题 | 判定与处理 |
| --- | --- |
| 自检在 Reset/Verify 已停止数据库后再次 SQL 查询 | medium，已修正：读取当次 Verify 实际保存的具名 receipt 断言；首轮失败记录保留，18 项完整重跑通过，独立静态复核无新增实际问题。 |
