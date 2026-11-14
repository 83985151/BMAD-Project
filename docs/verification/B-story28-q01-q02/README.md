# B：Q01/Q02 指定活动本人结果联调交接

本目录集中交付既有 Q01/Q02 隔离联调的脱敏证据，不是新一轮测试。材料随 B 当前分支发布，并在 PR33 评论中提供固定提交链接；不新建 PR，不推送集成分支或合并 PR33。完整 Story2.8 继续 in-progress。

## 固定集成版本及授权

- integration SHA：`66dbb87b6a726bbf6e10141cb300a3a909236d4a`。
- 第一父提交 main：`13fdbd66b071bcfb3f686648f52a9a8ed4879c7b`。
- 第二父提交 PR33：`6a55d547f354bfbd33f3f2639fbf00d850c1951b`。
- 集成树 SHA：`02a7de330cc03792ff71b7eff393a525eb43b8ad`。
- A 的授权链接见 [integration-metadata.json](integration-metadata.json)。该授权接受原基线修复并明确允许隔离整合及联调，不代表 PR33 获准转 Ready 或合并。

集成提交位于本地独立工作副本，C 目前不能按该 SHA 从远端直接检出。父版本均为远端已有固定提交；本目录提供固定父版本、集成树、执行器及源码清单供核验；本地集成 SHA 与线上证据提交 SHA 分开记录，不能混同。

执行器当时是未提交测试增量；[summary.json](summary.json) 的 sourceFiles 固定运行字节，包括执行器本身，不能称为集成提交中已包含的文件。执行器原样副本见 [runner.ps1.txt](runner.ps1.txt)。

## 本轮结果

2026-11-14，隔离轮次 `1e9f0b6efd40`。一次真实管理员取消，Q01 本人当前结果、Q02 本人权限隔离两个定向分支共135条内部检查通过；不是135个独立验收用例，也没有重跑或累加 C 已有42项专项。正式 C 核验仍为 PENDING_C。

新随机端口 MySQL 8.4、真实 Boot、空库 V1–V9，使用真实数据库账号登录及 Session/CSRF。活动通过实际创建/审批接口发布；报名按 C 约定构造混合夹具，不声称该夹具由首次报名 HTTP 生成。

| 学生标签 | 取消前 | 取消后 | 版本/轮次 |
| --- | --- | --- | --- |
| s28_1 | EFFECTIVE | EVENT_INVALIDATED | v1→v2，round1保留 |
| s28_2 | PROMOTED | EVENT_INVALIDATED | v1→v2，round1保留 |
| s28_3 | WAITLISTED | EVENT_INVALIDATED | v7→v8，round3保留 |
| s28_4 | 学生主动 CANCELLED | CANCELLED | v1/round1不变，旧学生取消历史不变 |
| s28_6 | 无本人记录 | 仍无本人记录 | 不返回其他学生的报名 |
| s28_7 | 既有 EVENT_INVALIDATED | EVENT_INVALIDATED | v1/round1不变，不追加失效历史 |

取消后本人返回活动公开原因“场地取消，联调公开原因😀”，候补位置为 NULL。s28_4 的 publicCancellationReason 是活动级公开原因，不是对其学生取消理由的覆盖；数据库原学生取消历史逐字保留。全部请求关联及非零队列 `last_seq=77` 保持不变；三条实际失效恰追加三条 EVENT_CANCEL，真实管理员、同一 UTC 毫秒时间、原原因及 NULL 结构化字段逐条核对。

每个学生独立 Session，auth/me 的可信 userId/角色与数据库身份匹配，详见 [identities.json](identities.json)。指定活动 /me 仅返回该身份的报名 ID、轮次、版本和状态；未从请求参数取身份。

## 文件与断言入口

- [personal-before.json](personal-before.json)、[personal-after.json](personal-after.json)：六个真实学生的指定活动 /me HTTP 状态、公开响应、no-store 及可信身份映射。
- [cancellation-result.json](cancellation-result.json)：真实取消成功的公开活动、管理员、时间和原原因；已移除 editToken。
- [before.json](before.json)、[after.json](after.json)：取消前后七表快照。格式为 MySQL batch/skip-column-names，列顺序按 V1–V9 表结构；仅审核/取消审计的嵌套 snapshot 列替换为 REDACTED 标记。
- [new-histories.json](new-histories.json)：本次三条实际失效历史。
- [reason-hex.json](reason-hex.json)：固定中文/emoji 原文、预期 UTF-8 HEX 与数据库 HEX 相等。
- [summary.json](summary.json)：135条已执行检查、源码/JAR哈希、固定集成父版本、环境恢复及残留0记录。
- [results.json](results.json)：执行与 C 签认状态分列，逐个学生前后投影及未验证范围。
- [manifest.json](manifest.json)：本目录文件字节 SHA256，不含清单自身。
- [internal-review.md](internal-review.md)：内部静态核对及证据限制，不代替 C 正式签认。

前后两组本人 GET 以及 S6 空结果、合法不存在活动、伪造选择参数、匿名、负责人和管理员拒绝分支，均对七表作零写入比较。S6 与合法不存在活动返回同样的无本人结果；选择他人 userId/registrationId 参数拒绝400；匿名401、非学生403；取消活动公开详情仍404。

拒绝分支没有另存完整原始 HTTP 响应体；原始执行器记录了实际状态和七表零写入断言。不能把这些检查描述成已保存所有拒绝响应字段。若 C 要求补充某一错误包络，只针对该缺口采集，不重新运行整组。

## 清理、采集及复核边界

标准输入输出显式 UTF-8、SQL显式utf8mb4；原因与固定原文及HEX比较。实例已停止、环境已恢复、独立进程残留0；执行前后验证源码哈希一致。原始本地目录保留不改；共享目录不包含Cookie、CSRF、密码、数据库配置、浏览器profile、JAR或含系统属性的测试XML。

B 已执行并完成证据自检；内部静态复核结果单独记录，不冒充 C 正式签认。请 C 核对指定活动本人投影、可信身份、权限与读取零写入，以及学生取消历史和活动公开原因的区别。

负责人跨社团报名/名单接口在固定版本不存在，该子项 BLOCKED；不拿其他活动管理接口冒充名单权限。本轮不覆盖完整“我的报名”列表、历史页面、本人页面、名单、导出或 Story3.1 全部要求，不因此暂停已可执行项目。

后续证据集中交付，避免按单个检查新开 PR；PR33 不转 Ready、不合并，Story2.8/3.1及完整NFR均不提前标完成。

## 在线交付与复现说明

线上证据提交仅包含本目录，不包含 PR33 的生产源码。请从 PR33 评论中的固定提交链接核对材料，评审签认仍待 C 完成。当前 B 分支若关联 PR47，推送会同步追加本目录；这是同一批收尾材料，不新增 PR。

复现时使用独立工作副本，以记录的 main 为第一父版本整合 PR33 固定提交，先核对集成树 SHA。将 runner.ps1.txt 复制为该副本的 scripts/Test-EventCancellationPersonalResults.ps1 后，从副本根目录执行下列命令。新生成提交的时间/操作者可能改变 commit SHA，应记录实际 SHA、父版本、树及源码哈希，不伪写为本轮已验证提交；未要求 C 重跑全部42项。

```powershell
pwsh -File scripts/Test-EventCancellationPersonalResults.ps1 -MySqlHome '<MySQL 8.4程序目录>' -Offline
```

本次仅整理与发布既有结果，未重跑业务测试。文件统一 UTF-8/LF；认证秘密及原始环境配置不上传。
