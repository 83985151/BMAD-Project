---
title: Story2.8 取消收尾定向补证
type: chore
created: '2026-11-14'
status: done
route: oneshot
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

补齐现有取消交付中 B 可独立完成的证据缺口：两个不同管理员以独立真实 Session/CSRF 竞争取消（交换先后顺序）、关闭/过期/社团停用的独立取消、真实 C 取消后缺少适配器的只读重复请求，以及精确写入阶段故障的整体回滚。保存七表快照、逐条状态/版本/历史/请求及队列对照和脱敏 HTTP 响应。全部使用隔离 MySQL，不改生产入口、不新增迁移，不重复计算已签认结果；完整 Story2.8 保持 in-progress。先在本地集中完成补测和必要修复，不推送、不创建 PR。

</frozen-after-approval>

## Implementation Notes

- 无新增业务决定、不可逆操作或公共接口；复用现有生产服务和隔离启动脚本。变更限测试、专用运行器及证据登记。
- 新增 `EventCancellationCloseoutMySqlTest`，使用真实 Boot HTTP 与测试专用仓储同步点，不向生产提供暂停/故障端点。生产 SQL 与适配器保持原样；测试替换仅添加同步和精确故障注入。
- 专用运行器沿用 `Test-EventCancellationCapacityRace.ps1` 的随机实例、私密账号、环境恢复、报告数量和源哈希校验；不重跑 PR33 的 42 项。

- 同批补齐R01/R02与R05/R06已有竞争的完整版本、历史、请求及队列断言；R05如实保留旧token409与核实重试过程。
- 最终14项隔离收尾测试通过，运行3a167ce68a9a；六条精确锁等待，环境恢复及残留0。新增本人查询拒绝原文在获准固定集成66dbb87上验证；146个内部断言不扩大为新增验收用例，未重跑PR33的42项。
- 此处done仅指本次测试补证工作项；完整Story2.8仍in-progress，新增材料待C正式复核。未推送或创建PR。

## Review Triage Log

内部盲审十项均判medium并修复：正式审计snapshot、跨活动控制、R01队列高水位、旧请求保留、新历史/请求完整字段、报名时活动/审计不变、S04原结果、成功响应数据库一致性、源码集合重新枚举、全新构建目录。逐项证据和修复复核见docs/verification/B-story28-closeout/internal-review.md；无延后项，复测14/14通过。
