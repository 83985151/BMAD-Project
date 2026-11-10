---
title: 'PR15 验证脚本环境恢复与主分支同步'
type: 'bugfix'
created: '2026-11-10'
status: 'done'
route: 'oneshot'
baseline_commit: '6aee9849ecb431628c15fa611381dca4c12d15ae'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

我按C对PR15的评审修复两份验证脚本：精确保留原本不存在、空字符串和已有值三种进程环境状态，恢复后校验；兼容成功和异常退出。同步最新main并解决四份文档冲突，保留双方成果和真实证据范围。Story2.1留在原本地分支，不混入、不推送。

</frozen-after-approval>

## Implementation Notes

C复核对象为6aee9849ecb431628c15fa611381dca4c12d15ae。已在当前PowerShell复现null转空字符串；显式NullString可以删除变量。合入main的b2bfbde43f389a2cdc1c91c3e4688323dac12c1b后保留PR14/PR16内容，Story1.2为done、Story1.3为review、Q12为closed且Story1.4为backlog。本轮不改变社团业务、数据库迁移、身份或报名功能。按当前用户请求只处理PR15，不自动评论、推送或合并远程PR。


## 实施与验证

我增加共享恢复函数，使用NullString精确删除原不存在变量，保留空串/已有值并逐项校验，不输出秘密值。两份调用脚本在清理异常后仍恢复环境。修正HTTP工具保留X-CSRF-TOKEN导致缺头检查失真的问题，未改业务。

专项20项通过；真实原脚本成功/受控失败四条路径全部精确恢复，另覆盖清理进程失败。同步main后隔离后端141通过/32跳过，真实Session HTTP28通过。已执行当前源码clean package，清除Story2.1的旧生成物；日常数据库不改。五份脚本语法解析通过。证据追加至原JSON，不覆盖C报告和原始B结果。

## Review Triage Log

| 来源 | 判定 | 核实及处理 |
| --- | --- | --- |
| blind-1 运行时空串能力 | low / patch | 新三状态回归确依赖7.5以上能力；只给该专项加requires并在README说明，verify旧版本明确跳过，不改变已有业务脚本整体要求；本机7.6.9执行通过 |
| blind-2 调用脚本清理失败 | medium / patch | 原快速测试只测helper不足；现直接执行两份原脚本的真实finally并注入Kill异常，6个状态断言通过；另实际原脚本四条成功/失败路径的28个变量断言通过 |
| blind-3 日常未接回归 | low / patch | 原未文档化和接入；已提供README命令并纳入verify，同版本实际执行快速20项通过 |

归属HTTP仍只证明管理员读取更新，负责人旧/新范围由数据库和授权器测试证明。Story1.3保持review，C复核待办。Story2.1分支231edae4d7f0d0fb2c381e3257601a331a28bc29保持原样，不推送。
