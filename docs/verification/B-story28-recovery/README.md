# B：取消恢复验收集中交接（U01/U02定向分支）

我将已完成的 U01 与 U02 恢复验证集中交付，不再按每个场景拆 PR。生产基线为已合并 PR46 的 main `13fdbd66b071bcfb3f686648f52a9a8ed4879c7b`；执行时本地集成提交为 `c7b7dfd2e3574fcfde4f19058b80ecf616785f7d`，测试增量的实际字节由 summary.json 的 sourceFiles 固定。没有整合 PR33 Draft，没有修改生产代码或 V1–V9。

2026-11-14 最终隔离轮次 `efa98da0e5e2`：以下两个定向分支执行 PASS、C 正式复核 PENDING_C。U01 有18条浏览器断言，U02有11条；另有60条环境、数据与清理检查。这些是同轮内部断言，不累加为独立业务用例，不与此前调试和历史轮次重复计数。

| 分支 | 实际验证 | 边界 |
| --- | --- | --- |
| U01 已提交后丢失响应 | 真实管理员登录，实际取消返回200，独立GET确认已提交后由测试层丢弃响应；页面阻止重提，刷新保留标记，显式读取并人工确认后清理 | 不覆盖等待超时时事务仍未确定的分支，不表示可以回滚已提交事务 |
| U02 同账号退出重登及延迟旧200 | 另一独立空报名活动取消已提交，测试层暂扣响应；真实退出并以同账号重新登录，验证新Session，再释放旧200；新身份和标记不被污染，显式读取原结果后清理标记 | 保留生产AbortController；代理释放不等于旧响应一定交付客户端，不声称覆盖旧401或body解析全部组合 |

真实 Edge 加载生产 Vite/App，经真实 Session/CSRF 访问 Boot 和 C 生产失效适配器。故障仅在外部测试代理，无生产故障入口。MySQL 独立随机端口，从空库实际应用 V1–V9。U01混合报名包含有效、转正、非初始round=3/version=7候补、学生主动取消和既有失效；实际参与记录各仅失效一次并追加一次历史，其余记录和旧历史不变。完整请求关联和 queue.last_seq=77 保持原样。U02空报名活动的取消审计恰一条，不创建报名。

## 证据入口

- [U01.json](U01.json)：未知结果、刷新、显式读取及恢复标记各阶段断言，取消POST恰一次。
- [U02.json](U02.json)：真实同账号新Session、旧响应释放和权威核实断言，独立活动取消POST恰一次。
- [summary.json](summary.json)：60项检查、执行源码和配置SHA256、环境恢复及清理结果。
- [before.json](before.json)、[after.json](after.json)：七表完整前后快照（MySQL batch无列名格式，列顺序见V1–V9）。仅审核/取消审计snapshot列脱敏，原始比较在脱敏前进行。
- [new-histories.json](new-histories.json)：U01本次三条EVENT_CANCEL的状态、版本、轮次、序号、管理员、同一UTC毫秒时间、原原因和NULL结构化字段。
- [U01未知结果页面](U01-unknown.png)、[U01核实后](U01-verified.png)、[U02核实后](U02-verified.png)。
- [manifest.json](manifest.json)：发布字节SHA256，不包含清单自身。

标准输入输出显式UTF-8，SQL显式utf8mb4；两端均对固定中文/emoji原文“网络响应丢失，场地不可用😀”进行比较，结构化发布文件无U+FFFD。密码仅经子进程标准输入传递，公开材料没有Cookie、CSRF、取消token、浏览器profile或数据库配置。账号均为新隔离环境的合成样本。

实例已停止、环境已恢复、独立进程残留0，验证源码运行前后哈希一致。不覆盖日常backend/target JAR。正常和失败路径均按独立profile/创建时间回收本轮浏览器树，不操作其他浏览器进程。

复跑：

```powershell
pwsh -File scripts/Test-EventCancellationBrowser.ps1 -MySqlHome '<MySQL8.4目录>' -PlaywrightModule '<现有playwright-core绝对目录>' -EdgeExecutable '<msedge.exe绝对路径>' -Offline
```

## 统一状态及未完成范围

R03/R04服务层竞争和新样本原因补证已由C在PR46正式复核并合并，不重写旧PARTIAL文件。此前U01单独轮次保留在[历史证据](../B-story28-u01/README.md)，不重复计数，本轮以上述集中轮次为准。

PR33仍为Draft且未合并；在取得获准固定集成版本之前，本人查询Q01/Q02新集成验收保持BLOCKED。B负责取消链路、编排、汇总，C协助本人投影、权限及报名断言的分工已经确认；42项C报名HTTP专项不是B独立联合验收。完整我的报名列表、历史列表、本人页面和缺失名单/导出能力未由本PR完成。

这是一份B侧恢复验收集中PR，不代表完整U01/U02矩阵或Story2.8完成。完整Story2.8继续in-progress。请C集中复核本轮证据和新增U02测试，有修复直接更新本PR，不再为同目标普通补证新开PR。
