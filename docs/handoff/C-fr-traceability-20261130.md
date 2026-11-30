# C｜两条功能需求追溯链

供课程抽查和演示使用。测试结果沿用各自原始运行版本，本次整理新增测试执行 0 次。

| 抽查范围 | 需求、架构与故事 | 测试及正式签收 |
| --- | --- | --- |
| 报名防重复与并发防超额 | [FR-005 报名](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/_bmad-output/planning-artifacts/club-event-registration/prd.md#L128) → [ADR-003 事务与行级锁](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/_bmad-output/planning-artifacts/club-event-registration/architecture.md#L132) → [Story 3.1 报名与候补](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/_bmad-output/planning-artifacts/club-event-registration/stories/3-1-register-and-waitlist.md) | [首次报名 HTTP/MySQL 记录](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/docs/verification/C-registration-http-first/summary.json) · [重报与幂等证据](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/docs/story31-registration-local-results.md) · [PR #81 正式签收](https://github.com/83985151/BMAD-Project/pull/81#pullrequestreview-6035756794) |
| 完整 Excel 名单导出 | [FR-008 名单管理与导出](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/_bmad-output/planning-artifacts/club-event-registration/prd.md#L150) → [ADR-007 后端生成 Excel](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/_bmad-output/planning-artifacts/club-event-registration/architecture.md#L328) → [Story 3.6 完整名单导出](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/_bmad-output/planning-artifacts/club-event-registration/stories/3-6-export-excel-roster.md) | [导出验收与 WPS 版本边界](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/docs/verification/C-story36-export/story36-final-delivery-summary.md) · [PR #81 正式签收](https://github.com/83985151/BMAD-Project/pull/81#pullrequestreview-6035756794) |

- 报名抽查可从竞争最后一个名额和同一学生重复提交切入。并发防超额也对应 NFR-001。
- 导出抽查可核对负责人授权、完整数据及 Excel 解析结果。FR-008 的名单查看由 Story 3.5 承接，本链聚焦导出。WPS 证据保留四份原始 JSON 与第五份作者文字补充的区别。
