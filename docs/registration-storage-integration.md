# C 报名 V4 存储结构接入与验证记录

本次仅建立故事 3.1 的存储结构，不实现报名服务、登录、HTTP、页面或完整业务状态机；不修改故事和冲刺状态。实施基线为 `7d7d866242bafa72ef13f9ef0c46b4588cda13fc`，分支为 `docs/C-registration-storage`。

## 确认来源与本次物理选择

- B 在 `docs/event-lock-integration.md` 的“报名迁移与删除约定”及用户本次指令确认：V4 分配给 C，V1→V2→V3→V4 执行，活动引用真实 `club_event.event_id`，采用 `ON DELETE RESTRICT`。V4 不创建替代用户、活动或社团表。
- 字段及约束来源为 `docs/design/registration-storage-draft.sql`、报名契约 §4/5、已有内部判断类型，以及 BR-05/06/07。原草稿保留作为审查历史，不覆盖其当时的待定描述。
- V4 的五类状态、动作/意图编码、requestId 的 `VARBINARY(128)`、历史字段/索引、用户和操作人删除 RESTRICT 是 C 按草稿实施的物理选择，仍待 A 代码评审，不写成团队已确认的新业务规则。128 是字节上限，不是已确认的前端字符数；最终 API 必须对齐并拒绝超长，不得静默截断。
- `registration_current` 的学生+活动唯一及正数轮次/version，`registration_request` 的请求范围唯一、每轮成功创建唯一、复合外键身份一致性，均对照契约建立。关联不外键引用当前轮次，允许保留多轮；每轮至少一份关联、历史仅追加及请求长期保留仍由后续服务/授权实现，DDL 不单独保证。
- 候补持久序号允许空洞；当前同活动非空序号唯一，转正/取消可保留旧号，重报满额使用新号。游标只检查非负，跨历史不复用和锁内分配须后续业务事务验证，当前不实现分配器。
- UTC `DATETIME(3)` 不自动携带时区。测试示例先将 Instant 截断到毫秒，显式转 UTC LocalDateTime 后 JDBC 写入，反向也显式按 UTC 转回；不依赖 JVM 默认时区或数据库默认舍入。

本次没有决定账号/社团停用效果、未知活动生命周期如何放行、管理员越截止权限、复合错误优先级、最终公共 DTO/错误码、轮次/version 起始与递增协议。后续确需改动已执行结构时必须新增迁移，不回写已执行 V4。

## 隔离验证方式

```powershell
./scripts/Test-RegistrationStorage.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4'
```

脚本在 `.local/registration-storage-tests/` 下生成新数据目录，随机本机端口及 `c_registration_storage_` 随机库；变更账号前核验服务端数据目录，仅授予该库权限。无需现有开发库连接/凭据，不停止或迁移已有实例。正常或失败均关闭本脚本实例并恢复环境变量，原始数据和诊断留在忽略目录。密码不输出、不提交。

Maven 使用项目设置同时指定 `-gs/-s`，定向执行 `RegistrationStorageMySqlTest`。无显式隔离环境时测试跳过，不当作通过。测试输出和阶段摘要先留在本次隔离目录；仅测试成功且无跳过、实例停止、环境恢复和清理检查全部成功后，原始 Maven 输出与最终摘要才发布至 `docs/verification/C-registration-storage/`。

## 实际结果

2026-11-09，在本人电脑使用既有 MySQL **8.4.13** 程序、新数据目录及随机端口执行。修复证据发布顺序前的隔离库为 `c_registration_storage_a5dd86d40d20`，端口 `43091`；服务端目录经脚本确认属于本次运行，现已停止。原始隔离目录为 `.local/registration-storage-tests/a5dd86d40d20/`。

命令：`./scripts/Test-RegistrationStorage.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4' -Offline`。内部 Maven 同时指定项目 `-gs/-s`，定向 `-Dtest=RegistrationStorageMySqlTest test`。

**最终结果：11 项测试通过，Failures/Errors/Skipped 均为 0，BUILD SUCCESS，完整脚本退出 0。** 摘要额外核验 `isolatedInstanceStopped=true`、`environmentRestored=true`，并记录迁移文件、测试源码及脚本 SHA-256；执行期间源码变化会使脚本拒绝生成成功证据。

| 实际验证项 | 结果及边界 |
| --- | --- |
| V1→V2→V3→V4 | 四次真实逐版升级；升级前后的用户、活动探针完整字段一致，Flyway validate 通过 |
| 迁移重跑 | 执行零项；已有当前、历史、请求和游标四表完整快照不变 |
| 当前记录 | 学生活动唯一、同活动非空序号唯一、缺失引用、正数与非空检查通过；不同活动同号及多个NULL允许 |
| 历史 | 追加结构、来源外键、状态/动作及非空/正数检查通过；取消/转正/重报夹具保留三轮真实轮次与7条历史 |
| 成功请求 | 同请求范围及每轮唯一、串用户/活动/记录拒绝、FIRST/REAPPLY组合及重报来源正数/早于成功轮检查通过；三轮关联保留 |
| 请求字节 | 大小写/尾空格精确区分，128字节允许、129字节拒绝；这是当前物理选择的验证，不是最终API要求 |
| 候补游标 | 默认0、活动主键唯一、负数拒绝、活动外键及删除RESTRICT通过；没有实现或证明分配器跨历史不复用 |
| 取消失效结构 | 三类参与状态可存为失效并保留序号/历史，未调用或验证真实活动取消业务服务 |
| UTC毫秒 | 在不同JVM/会话时区下，当前、历史、请求三类时间经显式UTC JDBC写读保持截断后的毫秒值 |
| 失败回滚 | 同连接手动事务夹具对四表写入后触发检查失败并回滚，四表均无部分记录；不是生产业务事务证明 |

当前正式证据已由下述发布顺序修复后的定向验证更新；上一轮原始记录仍保留在上述隔离目录。证据：[最终摘要](verification/C-registration-storage/summary.json)、[原始Maven输出](verification/C-registration-storage/maven-output.txt)。日志保留了既有 Flyway 对 MySQL8.4 新于其验证支持范围的提示；本次实际迁移通过不扩大为全部版本兼容或NFR通过。

此前执行记录也保留：首次沙箱内运行在 Maven 创建 `C:\.m2\repository` 时失败，数据库测试未执行；使用获准的沙箱外运行后首轮7项通过。补强至8项后，数据库测试通过但脚本环境恢复校验退出非0：普通 `$null` 传入 .NET 字符串参数变为空字符串，已用最小探针确认并改为 `[NullString]::Value`，随后新实例8项及完整清理通过。独立评审补齐验证缺口后再得到本轮11项最终结果；不把先前脚本失败记成整轮成功。各轮原始日志保留于 `.local/registration-storage-tests/`。

## 证据发布顺序修复及本次定向验证

2026-11-09 修复 `Test-RegistrationStorage.ps1`：正式证据写入移至测试及 `finally` 清理全部结束，并检查实例停止、环境恢复后。运行失败保留本次 `maven.log`、服务端日志及无凭据异常正文的 `failure.json`，返回失败，不发布本次证据。发布前在隔离目录备份旧的两份正式证据；发布复制失败时恢复旧文件。此保护针对脚本可处理的异常，不承诺进程被强制终止或文件系统不可写时的跨文件原子替换。

再次执行上述带 `-Offline` 的 V4 定向命令，新隔离库 `c_registration_storage_4cd53a24d4cb`、端口 `45571`，MySQL 8.4.13；11 项通过、0 失败/错误/跳过，完整脚本退出 0。本次诊断目录为 `.local/registration-storage-tests/4cd53a24d4cb/`，其中 `previous-evidence/` 保留发布前的成功证据副本。最终摘要明确记录 `isolatedInstanceStopped=true`、`environmentRestored=true`、`cleanupChecksPassed=true`；正式证据仅在这些检查通过后更新。未另行注入文件发布或环境恢复故障，本轮不将这些失败路径写成已动态验证。

本次没有修改表结构、测试源码或活动锁测试，没有重复执行无关回归。**V4 报名存储与真实活动锁服务共同使用仍未验证**；不代表真实报名事务、完整 NFR 或故事 3.1 已完成。

## 既有 V3 测试的兼容修复与回归

新增V4使原 `EventLockMySqlTest` 的“迁到最新”与“当前版本必须是3”断言冲突。本次仅将其两处 Flyway 目标固定为3，维持原V2→V3套件边界；不改V3迁移或活动生产实现。

执行 `./scripts/Test-EventLock.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4' -Offline`，使用另一个全新实例/库 `b_event_lock_57b28bcaa79d`，结果 **109项中89项执行通过、20项跳过、0失败/错误**；活动MySQL12项通过，跳过的是账号9项和本轮未启用的报名存储11项。该轮不能替代上面的V4定向执行，也不累计重复回归数量为新验收范围。

证据：[回归摘要](verification/C-registration-storage/event-regression-summary.json)、[回归原始输出](verification/C-registration-storage/event-regression-maven-output.txt)。原B证据文件未覆盖。静态独立评审已复核上述测试目标固定符合最小范围，仍不等于A正式代码评审通过。

## 验证边界

SQL 夹具检验数据库允许合法取消/转正/重报和多轮保留；同连接故障回滚夹具不等于真实报名服务已实现。同样不证明真实登录、活动取消集成、候补公平性、全部并发路径或完整 NFR。C 已独立复现 PR #8 的 `9b8f168`，9 项数据库及 3 项 MVC 通过，该旧证据仍仅覆盖数据库准备，不充当 V4 本轮证据。
