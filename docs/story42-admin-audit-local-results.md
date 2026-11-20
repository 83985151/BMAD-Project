# Story 4.2 管理员操作记录查询：本地验证记录

验证日期：2026-11-19（Asia/Shanghai）
分支：`feat/A-story42-admin-audit-history`
基线：`5a0115f06e1d89590cd6fce7cdc2bb2f17f996bb`

## 已实现范围

- `GET /api/admin/audit-records`：ADMIN 只读统一列表，固定 50 条、复合游标及冻结筛选。
- `GET /api/admin/audit-records/{recordId}`：REVIEW/CANCELLATION 详情及来源专属意见或公开原因。
- Vue“操作记录”页面：筛选、续页、同请求失败重试、详情、空态及错误反馈。
- 仅查询 V7/V8 真实历史；未新增迁移，未修改 Story 2.3/2.8 写事务。

## 实际执行结果

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| Story 4.2 MVC | Maven 3.9.9，项目 `-gs/-s`，`-Dtest=AdminAuditRecordMvcTest test` | 5 项通过，0 失败/错误 |
| Story 4.2 MySQL | `pwsh -NoProfile -File scripts/Test-AdminAuditRecordsMySql.ps1` | MySQL 8.4.13，6 项通过，0 失败/错误/跳过；随机库已删除 |
| 后端完整回归 | Maven 3.9.9，项目 `-gs/-s test` | 508 项发现；229 项执行通过，279 项条件跳过；0 失败/错误 |
| 前端专项 | `npm.cmd test -- AdminAuditRecords.test.js admin-audit-app.test.js` | 6/6 通过 |
| 前端完整回归 | `npm.cmd test` | 28 个文件、330/330 通过 |
| 前端生产构建 | `npm.cmd run build` | 通过，32 个模块转换完成 |

MySQL 专项覆盖：同一活动 55 条审核历史保留、审核与下架同毫秒时 CANCELLATION 优先、基础 50/6 连续复合分页无重无漏；另以 55 条同来源 REVIEW、同一毫秒夹具验证页边界落在并列组内时仍严格按来源记录 ID 降序且无遗漏、无重复。组合筛选明确插入一条时间恰好等于 `to` 的匹配记录并断言其被排除，同时保留 `from` 包含边界。其余覆盖包括停用操作者当前用户名、多来源详情、REGISTRATION 空结果、查询前后业务计数不变，以及直接数据库事务的提交可见、显式回滚不可见、重复下架记录受唯一约束拒绝。脱敏摘要位于忽略目录 `.local/verification/story-4-2-mysql.json`。

## 未完成与边界

- 尚未执行真人浏览器验收，也未由 B 独立复核。
- 本专项没有调用 Story 2.3/2.8 写服务来重新证明其完整竞争流程；这些写服务未被修改。它验证的是查询对已提交/已回滚数据库结果的读取，以及 V8 唯一约束拒绝重复记录后的查询一致性。
- `REGISTRATION` 当前按契约返回空记录；不把学生报名/取消历史算作管理员处置，Story 4.3 仍未实现。
- Story 与 Sprint 保持 `in-progress`，不标记 `done`，PR 不自行合并。
