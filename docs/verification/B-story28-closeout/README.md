# B｜Story2.8 集中收尾补证

本批作为一次集中补证交付，正式评审状态为 `PENDING_C`，完整 Story2.8 仍为 `in-progress`。没有修改生产代码、接口或 V1–V9 迁移，本批不执行 PR33 合并。PR33 在隔离执行时为 Draft；2026-11-14 复核时已由 C（sdrvtrh）合并，状态为 closed/merged，合并提交为 `72db280436d005403474c6f661c972a81bfedeeb`，原 HEAD 为 `6a55d547f354bfbd33f3f2639fbf00d850c1951b`。当前状态见 [PR33](https://github.com/83985151/BMAD-Project/pull/33)，以下执行版本及原始证据继续保留。

## 两个实际执行版本

| 批次 | 实际版本及运行 | 结果 |
| --- | --- | --- |
| 取消收尾 | main `b468371b810d51adca5665023e19b035185a9738` 加本批测试/运行器增量；运行 `3a167ce68a9a` | 14 个 JUnit 方法通过，0 失败、错误、跳过；全新源码副本构建；前后源码集合及 SHA256 一致 |
| 本人查询拒绝响应 | 已获准的隔离集成 `66dbb87b6a726bbf6e10141cb300a3a909236d4a`，仅运行器补充响应断言；运行 `23a700389c33` | 146 个内部断言通过；仅补既有 Q01/Q02 限定批次，不计为146个新验收用例 |

第二批仍使用原获准父提交 main `13fdbd66b071bcfb3f686648f52a9a8ed4879c7b` 与 PR33 `6a55d547f354bfbd33f3f2639fbf00d850c1951b`。经 Git 对照，main 从 13fdbd6 到 b468371 的 `backend/src/main`、`backend/pom.xml`、`frontend/src` 无变化。上述为历史执行基线；PR33 现已合并到 main，但本批隔离结果不冒充合并后新一轮实测。没有重跑 PR33 的42项专项，也不重新累计双方既有重复执行。

## 覆盖与证据入口

| 清单项 | 证据文件 | 本轮实际行为 |
| --- | --- | --- |
| R01 | [R01.json](R01.json) | 真实报名内部服务先持锁，创建候补 round1/version1/序号78并提交；真实取消 HTTP 随后将其失效为 version2；核对原有及新增历史、请求关联与队列 |
| R02 | [R02.json](R02.json) | 取消 HTTP 先持锁并提交；报名内部服务返回 `EVENT_CANCELLED` 决定，不写入七表 |
| R05 | [R05.json](R05.json) | 关闭 HTTP 先提交；并发取消使用旧 token 收到409且零写入；取得新 token 后真实取消成功，关闭标记保留 |
| R06 | [R06.json](R06.json) | 取消 HTTP 先提交；负责人关闭 HTTP 返回409 `EVENT_CONFLICT`，七表与取消后快照一致 |
| R07 | [R07A.json](R07A.json)、[R07B.json](R07B.json) | 两个不同 ACTIVE 管理员、独立真实登录 Session/CSRF，交换持锁顺序；后到请求以不同原因返回胜出原结果，七表不再变化 |
| S02 | [关闭](S02-CLOSED.json)、[过期](S02-EXPIRED.json)、[社团停用](S02-DISABLED-CLUB.json) | 各自独立的真实 HTTP 取消成功；不是把三个限制叠在一个样本上；空报名复用既有证据 |
| S04 | [S04.json](S04.json) | 真实 C 失效完成后，测试配置把取消服务可见端口数切为0；合法重复取消仍200只读，另一个未取消活动首次取消409 `EVENT_CANCELLATION_DEPENDENCY_NOT_READY` 且零写入 |
| F01 | [F01.json](F01.json) | 活动 UPDATE 已完成后抛错，七表及 token 恢复 |
| F03 | [F03.json](F03.json) | C 当前状态和历史均写完、B 审计追加前抛错，整体回滚 |
| F04 | [F04.json](F04.json) | B 审计 INSERT 已完成后抛错，整体回滚 |
| F05 | [F05.json](F05.json) | 提交前最终结果读取已读到取消审计时抛错，整体回滚；不是提交后响应丢失 |
| Q02 拒绝边界 | [HTTP原文](rejected-reads/rejected-http.json)、[读取前](rejected-reads/before.json)、[读取后](rejected-reads/after.json) | 伪造 userId/registrationId 两种400、匿名401、负责人/管理员403；逐条检查业务码、公开字段白名单、无本人结果/身份字段和七表零写入 |

F02 复用 C 已有第二条当前记录更新故障与完整回滚证据，不为凑本批数量重跑。R03/R04 复用 PR46 已签认的完整服务层竞争证据。

所有本批并发都由真实服务获得锁后，在测试专用同步点暂停；保存 `performance_schema` 的指定连接、`club_event`、`PRIMARY`、目标主键以及 WAITING/GRANTED 对照。反向连接及错误主键不能被误判为本次等待。没有靠固定 sleep 或由测试先持有活动锁冒充服务竞争。

每次实际失效均核对原记录ID、轮次、序号、注册时间、版本恰加1、唯一 EVENT_CANCEL 历史、真实管理员、同一 UTC 毫秒时间、公开原因和 NULL 结构化字段；旧取消与旧失效原样保留，无递补。原历史、请求关联和非零队列按字段对照；另有已取消/仍发布控制活动、既有审计及不同报名状态，逐字段证明未影响其他活动。正式审计 snapshot 在脱敏前与取消前真实GET完整结果比较。

## 测试边界

- R01/R02 的报名一方调用现有内部生产服务；可信学生ID由实际登录结果核对，测试线程设置服务调用者上下文。取消一方为真实 HTTP。不能据此声称首次报名 HTTP 已验收。
- R05 明确保留旧快照409与核实后重试过程，没有声称外部客户端提前拿到尚未提交的关闭后 token。
- S04 是测试配置使取消入口可见适配器数为0，并未销毁生产 Bean；不代表缺 C 的完整 Boot 启动验收。
- 暂停和故障注入只在测试源码，不向生产开放控制端点。故障响应按实际返回内容保存；500不一律假定为JSON。各故障另断言到达精确阶段及当时的事务内写入数量，避免把其他500误计为成功注入。
- Q02 新证据只覆盖已列五类拒绝；缺少的跨社团名单接口仍 BLOCKED。完整本人列表/历史页面、名单和 Excel 保持后续故事范围。U01/U02 保留 PR47 已签认的限定分支，不扩大为所有恢复场景。

## 重现与清理

取消收尾运行：`pwsh -NoProfile -File scripts/Test-EventCancellationCloseout.ps1 -MySqlHome <MySQL8.4目录> -Offline`。测试源码为 `backend/src/test/java/cn/edu/club/event/EventCancellationCloseoutMySqlTest.java`；实际逐文件哈希、14项套件结果、6条锁等待及清理结果见 [summary.json](summary.json)，原始输出见 [maven-output.txt](maven-output.txt)。

本人查询运行器的原样副本见 [runner.ps1.txt](rejected-reads/runner.ps1.txt)，其 SHA256 绑定在 [summary.json](rejected-reads/summary.json) 的 sourceFiles 中；本批仅在上述获准隔离集成的 scripts 目录执行；PR33 合并后 main 已包含该接口，但本文件不据此宣称已在合并后 main 重跑该运行器。

两个批次均在独立随机目录/端口运行，关闭本次应用及 MySQL 后核对环境恢复、源码哈希和本轮进程残留0，没有使用或重置日常开发库。本机 JDK17 的 AF_UNIX 管道连接失败，通过仅限测试 JVM 的 JDK TCP 回环回退解决；未改机器全局配置。前期启动或测试工具失败不计为通过，最终成功运行才归档。

共享证据不含密码、Cookie、CSRF或快照令牌。审计 snapshot 字段在完成原值比较后从共享副本移除或替换；本人查询两个七表原始快照已先比较完全一致，再脱敏最后一列内部 snapshot，不据脱敏后相等代替原值比较。内部审查十项修复及复核见 [internal-review.md](internal-review.md)。逐文件 SHA256 见 [manifest.json](manifest.json)；旧证据档案和旧乱码样本未重写、未追认。
