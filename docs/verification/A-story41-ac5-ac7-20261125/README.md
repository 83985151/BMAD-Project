# Story 4.1 AC5 / AC7 最小补证

执行日期：2026-11-25

执行基线：`800f3eba728c4ad9f82141df9a530bbf4ad3c103` 加本 PR 中的定向测试与脚本增量

状态：作者定向验证通过，等待 B 复核；Story 4.1 仍保持 `in-progress`

## 结论

唯一缺失的同批链路已实际执行并通过：真实管理员经 Session/CSRF 调用既有下架接口，随后使用同一身份查询管理员全局活动列表和活动详情，并与下架事务提交后的数据库状态核对。两次 GET 前后的七张相关业务表快照逐行相同，证明查询没有写入。

本轮只运行 `EventCancellationCloseoutMySqlTest#story41Ac5Ac7ReadOnlyChain`：1 项通过，0 失败、0 错误、0 跳过，`BUILD SUCCESS`。没有重跑筛选、分页或无关全量回归。

## 同批断言

- `POST /api/admin/event-cancellations/{eventId}/cancel` 返回 200；数据库 `club_event.lifecycle=CANCELLED`，公开取消原因及 `event_cancellation_history` 与响应一致。
- `GET /api/admin/events?lifecycle=CANCELLED` 返回 200 且包含目标活动；ID、生命周期、标题、容量与已提交数据库行一致。
- `GET /api/admin/events/{eventId}` 返回 200；生命周期、正文、公开取消原因与已提交数据库行一致。
- 两次 GET 前后完整比较 `club_event`、`event_review_history`、`event_cancellation_history`、`registration_current`、`registration_history`、`registration_request`、`registration_queue`，结果完全相同。

## 运行环境与证据

- MySQL 8.4.13 随机隔离实例，空库执行 Flyway V1–V11。
- 真实 Spring Boot 随机端口、管理员登录、Session、CSRF 和生产下架/查询接线。
- 脚本确认测试前后源码哈希未变化、临时 MySQL/Java 进程无残留、进程环境已恢复。
- [结构化同批证据](STORY41-AC5-AC7.json)
- [脱敏执行摘要](summary.json)
- [Maven 原始输出](maven-output.txt)

复现命令：

```powershell
pwsh -NoProfile -File scripts/Test-EventCancellationCloseout.ps1 `
  -MySqlHome '<MySQL 8.4 程序目录>' `
  -Story41EvidenceOnly
```

本证据只补 Story 4.1 的 AC5/AC7 缺口，不代表 Q-05、真人浏览器或项目级 NFR 已完成。B 复核通过后再统一登记 Story 4.1 / 4.2 状态，本 PR 不自行合并。
