# C 提供给 A 的录屏质量素材

以下口述可用于讲解。数字来自各自固定的历史批次，本次整理新增测试执行 0 次。

| 主题 | 建议口述 | 固定证据 |
| --- | --- | --- |
| 并发报名 | 在已记录的本机真实 HTTP 和 MySQL 场景中，系统在同一活动锁内重检名额，并验证了并发报名不超额、同一学生重复提交不重复占额。 | [Story 3.1 签收矩阵](https://github.com/83985151/BMAD-Project/blob/0522aa07cd4b127c42a532095d0d31f50108801a/docs/verification/C-story31-36-signoff-20261124/signoff-matrix.md) |
| 查询性能 | 在本机 loopback、1,000 条活动且无报名记录的条件下，列表、搜索和详情各执行 100 次串行 HTTP 请求。P95 分别为 16.0402、12.2726 和 5.8480 毫秒，均低于 2 秒。 | [查询性能报告](https://github.com/83985151/BMAD-Project/blob/85fac488b710a544881bf7b76443c776ea35bf4a/docs/verification/C-query-performance/report.md) |
| 三分钟可用性 | Q-14 固定批次中，6 名非作者学生在单工作站 loopback 条件下完成 12 轮，耗时 25.4839921–57.9056102 秒。12 轮均达到 180 秒内完成并识别报名结果的要求。 | [Q-14 批次](https://github.com/83985151/BMAD-Project/pull/75) · [Story 3.2 正式签收](https://github.com/83985151/BMAD-Project/pull/81) |

这些数字仅适用于证据所列版本和场景。公网压力、弱网及浏览器整页性能未由这些批次验证。

## 可选讲解素材

- Story 3.4 的 AC1–AC6 已获功能签收。SHRINK 的通过范围是目标容量低于锁内占额时正确拒绝。原 runner 查询权限报错和后续单独清理核验均保留。[AC3 专项签收](https://github.com/83985151/BMAD-Project/pull/82) · [功能签收](https://github.com/83985151/BMAD-Project/pull/85)
- NFR-005 已在另一台电脑完成固定版本复现，结论为排错后通过。README 修订及定向复验待完成。[固定跨机复现报告](https://github.com/83985151/BMAD-Project/blob/ee1037fbc0a4c841da9924410639a49fd71f396c/docs/verification/C-nfr005-cross-machine-20261125/README.md)
- 实验 A 仍为 BLOCKED，尚无正式实验成绩或可据此陈述的规划收益。
