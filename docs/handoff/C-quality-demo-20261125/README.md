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
- NFR-005：固定产品版本 `c73d1ce57b3b43a7f4f622a384070ae91d7b29b9` 按 [PR #91](https://github.com/83985151/BMAD-Project/pull/91) 修订后的 README（`93d5ce1355554fdf41f253680f5c63ea165371b9`）定向复验通过，获 [PR #96](https://github.com/83985151/BMAD-Project/pull/96#pullrequestreview-6060532390) 签收。[固定复验证据](https://github.com/83985151/BMAD-Project/blob/4229ff7f30131c69866b227ee57c88d4181c7586/docs/verification/C-nfr005-cross-machine-20261125/readme-recheck.md)。首次克隆、下载和 EPERM 排错及环境恢复警告保留；前端 403 项通过，后端 248 项通过、298 项条件跳过（不计通过），运行态 8 项通过。范围为原独立 Windows 电脑、固定产品和修订步骤，不代表最新 main 或全部 NFR；可选停库恢复 NOT_RUN。
- 实验 A 已由 B 正式执行，C 核对了 [PR #103](https://github.com/83985151/BMAD-Project/pull/103) 交接 ZIP 中的五份评分文件（逐一 SHA-256 与分数核对）：X 为 9/10 → 9/10 → 10/10，Y 为 9/10 → 10/10。两组首轮均 9/10，返工后均达到 10/10；C 是静态核对，不是独立执行或复现，各轮候选归档本体未独立核验。[PR #100 正式结果](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/experiment-a-results-for-c-20261130.json) · [#103 固定评分交接](https://github.com/83985151/BMAD-Project/blob/89b9819e33fe40fe645461231c1abc21cd148be2/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/final-review-handoff-20261201/experiment-a-c-handoff-20261201.zip)。
- 按各组自身开始时刻计算：Y 首次交付 674.263 秒、X 995.533 秒，Y 较短；达到 10/10 为 X 1466.073948 秒、Y 1591.294091 秒，X 较短，比 Y 少 125.220143 秒。这里比较耗时，不是绝对墙钟先后。正式完成耗时仍未登记，不用首次交付或达到 10/10 耗时替填。
- 实验限制：任务切片不同，固定 Y→X 顺序；Y 有执行器审批可见性及 Maven 网络拒绝等环境干预，X 有 uv PATH 恢复，均保留原记录。单次对照不能证明规划一定更快；无可审计规划投入，不计算 ROI。

## 获批复盘的改进口述

依据 A 已批准并通过 [PR #105](https://github.com/83985151/BMAD-Project/pull/105) 合并的[固定复盘](https://github.com/83985151/BMAD-Project/blob/6aa19ef82d894ccdefceb050f0d28dc2c8c34610/retrospective.md)，可直接口述：

1. “实验中出现过工具路径和网络审批问题，下一次我们会在正式计时前，用最终的同一套配置跑通完整工具链，提前发现环境问题。”
2. “每轮交付时，我们会同步保存候选版本索引和评分文件，把版本、结果与时间点对应起来，减少事后补证和追溯成本。”

这两句是获批复盘中的下次改进安排，不宣称已经完成新一轮实验或量化提效。实验 A 仍为 B 执行、C 静态复核；不同任务切片、Y→X 顺序、实际环境干预及候选归档本体未独立核验的范围保持，正式完成耗时仍未登记。
