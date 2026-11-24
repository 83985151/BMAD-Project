---
title: 实验A可审计技术准备包
type: chore
created: 2026-11-24
status: done
route: dispatch
baseline_commit: 85fac488b710a544881bf7b76443c776ea35bf4a
context:
  - docs/testing/C-experiment-A-plan.md
  - project-context.md
---

<frozen-after-approval reason="用户已明确授权补齐冻结方案的B准备工作">
## Intent

补齐B负责的实验A技术交接，避免C盲目重试。复用冻结34文件双包，交付可核验的隔离运行、30条夹具、十项外部评估、输入映射和运行记录模板；不能证明的Y隔离及模型设置保留阻断，不启动X/Y实验。

## Boundaries & Constraints

固定源码基线b468371b810d51adca5665023e19b035185a9738，双包SHA256为5d9ab2a5d1753efe5d08611cfadea1ee6039f56ff880f423214cdb19cd34ffaa；校验全部34文件及精确清单。基础包不得改动、混入产品查询、答案或候选测试。评估器及夹具仅供B，不能注入Y；Y只拿共同基础和冻结完整业务口述，X可拿冻结上游材料及BMAD。

只操作新建随机隔离MySQL目录/端口；不连接日常库、不改旧迁移，不输出凭据，凭据只保留执行进程内或本用户DPAPI。清理仅停止本次持有的进程、删除经所有权核验的本次数据库，不递归删现有目录。两组工具权限一致，保持认证/CSRF/审批/审计，不改全局配置或ACL。无正式Y隔离证据、模型实际值、共同窗口即BLOCKED；原定日期已过，不补填实验日期。

## I/O & Edge-Case Matrix

|场景|输入|预期|失败|
|---|---|---|---|
|双包有效|固定包及manifest|精确34文件、哈希相符|损坏或路径越界拒绝启动|
|环境冒烟|同字节基础包|构建、V1–V9迁移、健康与三角色认证、每任务30数据、停止及端口释放留证|保存失败、finally清理自有进程|
|候选评估|完成实现的隔离HTTP端口及本机凭据|每组恰好10项，未执行不通过，分页/字段/只读校验|无证据不通过，不拆分计分|
|开跑核验|隔离证据、实际模型/设置、时间窗口|齐备才READY|缺项明确BLOCKED，准备不冒称实验执行|
</frozen-after-approval>

## Code Map

- `.local/pr48-verification/shared-base-X.zip`、Y包、manifest：复用现有封存材料，不修改。
- `scripts/Local-Dev.Common.ps1`：可复用私有native调用、随机密码、SQL及环境恢复；不修改共享脚本。
- 基础包V2/V3/V5/V6/V7：账号、社团、活动、审核历史字段和约束，夹具只能依据这些结构。
- `docs/testing/C-experiment-A-plan.md`：冻结十项验收、Y提示、120分钟与两轮返工、先Y后X；不改原决定。

## Tasks & Acceptance

- [x] `scripts/experiment-a/`：实现包核验、隔离运行冒烟、B私有夹具/评估器及定向工具测试；不生成候选查询实现。
- [x] `docs/testing/experiment-a/`：交接说明、十项输入映射、X切片卡与Y原文单独文件、模型/时间/事件/缺陷模板、正式隔离检查单及哈希清单。标明各目录分发边界，X上游按旧SHA提取。
- [x] `docs/verification/B-experiment-a-readiness/`：归档脱敏实际结果和源码哈希；失败与未核验如实保留。

验收：Given封存包，When核验并在新MySQL运行，Then保留构建、9迁移、30条夹具计数、健康、认证及清理证据；不调用候选接口冒充实验。

Given工具异常或包被篡改，When运行，Then拒绝危险操作、保存失败并恢复环境。Given无正式Y会话证明，When生成准备报告，Then仍BLOCKED且experimentExecuted=false。

## Implementation Notes

2026-11-24：uv默认沙箱临时目录不可写，改用仓库.local临时目录并经正式审批在本机上下文启动渲染器成功；未改ACL。用户已授权冻结范围内准备工作，无新增业务选择。

## Spec Change Log

## Review Triage Log

|来源|判定|证据及处理|
|---|---|---|
|blind-1|high|优化模式移除运行时assert，edge亦复现10/10；改显式检查并覆盖-O。|
|blind-2|medium|新克隆没有.local旧包；C已收到历史交接但README没有明确PackageDirectory，补入口，不重复改封存包。|
|blind-3|high|外层/嵌套snapshot不在原字段检查中；递归检查，保留脱敏证据。|
|blind-4|medium|非负整数游标文本/小数无覆盖；补第9项子断言。未冻结long上界，不新增该判分条件。|
|blind-5|medium|1–30不能证实大整数精确性，补合法BIGINT而不增加30条数量。|
|blind-6|medium|review/event相等且actor恒1会掩盖映射错，改可区分夹具并与数据库核对。|
|blind-7|medium|候选模式原-DskipTests无测试证据，补候选测试实际记录，不扩大10项分母。|
|blind-8|medium|只核9版本不证明迁移字节未改；候选输入与封存迁移比对。|
|blind-9|medium|正确CSRF登录不能证明拒绝缺失/错误值，补真实负例。|
|blind-10|medium|整响应hash无法定位具体错误，补已知预期与实际值哈希差异，不保存未知敏感值。|
|edge-1|high|同blind-3，独立外层/嵌套泄漏复现成立，合并根因修复。|
|edge-2|high|同blind-1，优化模式满分已复现，合并根因修复。|
|edge-3|medium|同步Maven无超时不能进入finally；自持进程树+限时清理。|
|verify-1|medium|SQL夹具只count、模拟服务用oracle自产期望，无法抓真实数据偏差；加入实际MySQL字段投影对比。|
|verify-2|medium|真实snapshot从未执行，常量mock不证checksum；基础隔离库实测稳定及不可见列改变后的hash差异，恢复夹具。|

## Verification

运行脚本解析/篡改拒绝/隔离生命周期测试；实际Boot/MySQL冒烟。评估器用独立测试服务器验证计分逻辑，不交付候选实现、不把模拟通过当实验结果。

2026-11-24实测：基础完整冒烟成功；AfterFixture故障注入预期失败而清理成功；B主机初始注入/canary机制通过。正式C配置、精确模型、X技能运行和新共同窗口仍BLOCKED，详见readiness.json。

审查修正闭环：15条发现均已落实到工具或交接说明；最终8项评分器检查通过，最终真实fixture/snapshot/CSRF完整冒烟与Maven超时清理均通过。实际候选及C正式配置继续NOT_RUN/NOT_VERIFIED，见readiness.json，不当作未实施实验通过。
