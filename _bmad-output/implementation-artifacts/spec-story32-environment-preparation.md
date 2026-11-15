---
title: 'Story3.2 B侧隔离环境准备'
type: 'chore'
created: '2026-11-15'
status: 'done'
route: 'oneshot'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

落实用户已授权的B侧环境准备：独立本机MySQL/Boot、12个独立凭据的计时账号、OPEN/FULL受控数据，以及可重复的启停、核验和重置入口。仅操作本工具创建的隔离目录，不使用日常3307，不新增生产接口或迁移，不修改C负责的认证、查询、请求封装及页面。环境工具自检不替代C的ID-D1功能测试，不登录计时账号，不执行真实学生测量，Q-14仍NOT_RUN。

</frozen-after-approval>

## Implementation Notes

- 单一环境工具及独立账号CLI，无生产调用方或公共协议变化；隔离数据可重建，不修改故事状态。读取既有交接、S32故事、业务规则和project-context；复用Local-Dev.Common的DPAPI及环境恢复，不调用绑定日常库的Start-Dev。
- 基线25a34da041bf7386f58dece5ec2ff2b835c829bf。固定Git源码快照重新构建，真实MySQL执行现有迁移；环境证明单独记录，不声称最终C集成版本已经就绪。
- 新增环境入口、独立Java账号CLI及工具自检入口；更新交接与机器清单并保存脱敏准备证据。计时账号各有随机密码、BCrypt及本机DPAPI副本，没有HTTP登录。
- 最终环境q14-ready-03从零Prepare成功，V1–V9、Boot健康及13项环境工具检查通过，已停止。最初q14-ready-01继承长TEMP导致Boot失败，保留原始日志；改短临时目录后恢复，未将初次失败写为通过。
- 源码/JAR/证据SHA256已记录；12轮保持NOT_RUN，round级fixtureResetVerified仍false，不能以环境重置自检冒充未来每轮执行。

## Review Triage Log

- high / patch：初始化未建立owner表时清理会失败；改为对本次启动、PID/创建时间/命令行一致的进程执行受控停止，正常环境仍先校验归属后SHUTDOWN。
- high / patch：拒绝重复Start/运行中Reset或Verify时会停止原有环境；记录操作入口的进程，失败清理仅处理本次启动者。实际检查确认原有健康服务保留。
- medium / patch：原核验缺社团与截止资格；增加ACTIVE/未来截止/活动时间检查，Reset恢复相应字段，损坏夹具拒绝检查通过。
- medium / patch：重置前无执行数据备份；先保存七表UTF-8带时间快照，再事务重置，备份检查通过。
- medium / patch：原记录无条件声称账号从未登录；改为仅声明本工具未执行HTTP登录，历史状态NOT_OBSERVED。
- 独立检查者复核以上五项均已修复，未发现剩余阻断；不承担C代码的额外正式评审。
