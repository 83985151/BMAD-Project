# 项目复盘

2026-12-01。C 汇总复盘并复核实验 A 的归档证据，B 执行实验。



## 实验 A 结果与 C 的复核范围（2026-11-30增补）

证据版本：PR #100最新头 `3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f`；远端refs/pull/100/head核对一致。已合并至main，实际merge为958e05c1d7da47206698409f70977e698a3299d0（Git合并记录核实）；不是把merge当实验被测版本。以下使用该PR头的runId experiment-a-20261130-b-002，较旧BLOCKED记录已有后续正式执行，不改写原历史。

|冻结指标|X|Y|来源与C核对范围|
|---|---|---|---|
|正式完成耗时|待登记|待登记|officialCompletionElapsedSeconds均null；评审签认未决，禁止替填|
|人工干预次数|3|2|B汇总operatorInterventions；X恢复uv及两轮反馈，Y运行干预及一轮反馈；环境处理另记，不擅改计数规则|
|首轮验收通过率|9/10（90%）|9/10（90%）|汇总与各轮逐项索引一致|
|首轮有效缺陷数|1（B记录）|1（B记录）|均Case9解释错误需关联无效字段，不能把字段名+泛化码当满足；C 已核对评分文件|
|返工轮次|2|1|X首轮9/10→返工1仍9/10→返工2为10/10；Y返工1为10/10|
|附列：首次交付耗时|995.533秒|674.263秒|firstDeliveryAt−startedAt，C按ISO时间复算|
|附列：达到10/10耗时|1466.073948秒|1591.294091秒|tenChecksPassedAt−startedAt，C复算；汇总保留三位小数；不等于正式完成|

首次交付：Y比X少321.270秒；达到10/10：X比Y少125.220143秒。这里的“较早”是各组从自身开始计算的耗时，不是绝对墙钟（Y先跑）。X开始12:25:52.660Z、首次12:42:28.193Z、10/10于12:50:18.733948Z；Y开始11:57:04.370Z、首次12:08:18.633Z、10/10于12:23:35.664091Z。北京时间均加8小时，差值不受时区影响。

B实际执行：两组正式运行及外部验收，首轮各9/10，返工后各10/10；汇总状态EXECUTION_AND_ACCEPTANCE_COMPLETE_REVIEW_PENDING，review=PENDING_C。C 静态核对了汇总、五轮逐项索引和时间戳，并复算两类耗时。#103 提交 89b9819e33fe40fe645461231c1abc21cd148be2 补交的 ZIP 内五份脱敏评分原件已逐一核对 SHA-256 和分数。X 为 9/10 → 9/10 → 10/10，Y 为 9/10 → 10/10。干预对照记录 X 三次、Y 两次。索引列出了各轮候选归档和重建记录的哈希，候选归档本体尚未独立核验。正式完成耗时仍未登记。部分JSON包含build/cleanup辅助字段experimentExecuted=false，属于辅助工具结果，不能覆盖汇总正式实验事件，也不把它们当额外实验执行。

固定入口：[B汇总](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/experiment-a-results-for-c-20261130.json)、[五轮逐项索引](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/external-acceptance-case-index-20261130.json)、[X首次交付](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/x-first-delivery-20261130.json)、[Y首次交付](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/y-first-delivery-20261130.json)、[X最终复验](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/x-rework-02-verification-20261130.json)、[Y最终复验](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/y-rework-01-verification-20261130.json)。

限制：X管理员全局活动与Y审核记录为不同切片，固定Y→X顺序；X启动uv不可见，恢复PATH后原会话继续、不重启时钟；Y有执行器审批可见性、Maven网络拒绝与继续用缓存的干预。不是两个完全无环境干扰的同任务随机实验。缺少可审计规划投入，不计算ROI，不推断规划一定更快。来源：[X启动](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/formal-x-start-and-bmad-halt-20261130.json)、[uv恢复](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/x-uv-environment-recovery-20261130.json)、[Y干预](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/y-intervention-01-20261130.json)、[Y网络拒绝](https://github.com/83985151/BMAD-Project/blob/3f0007f79a5e63ff5eb27ae3a0f9705d6b6fde6f/docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/y-network-approval-denied-20261130.json)。

复核边界：正式完成耗时保留未登记。候选源码快照及其与每轮评分的绑定目前引用 B 的归档索引。达到 10/10 的耗时从各组开始时刻计算。#103 已合并至 1db4c76，计时说明已修正。[评分原件及交接](https://github.com/83985151/BMAD-Project/pull/103)

## 哪些做法有效、哪些反复耗时、下次改什么

|事实|有效做法/反复成本|下一次具体改进|固定证据|
|---|---|---|---|
|并发报名及幂等|同活动锁内重检和唯一当前记录/请求意图共同防超额重复，不能只看单元测试|新故事第一轮即保存真实HTTP请求、事务连接及数据库结果；幂等与防超额分开验收|[首次42项HTTP](https://github.com/83985151/BMAD-Project/blob/6a55d547f354bfbd33f3f2639fbf00d850c1951b/docs/verification/C-registration-http-first/summary.json)，原集成树+overlay，不是最终主线重跑|
|3.4缺证→补证→签收|旧源码绑定/预锁/连接身份问题造成再次追溯；两轮最小补证替代全套重跑|运行前固定全部输入、探针不改变首次取锁、请求连接直接映射；把runner和业务结果分开|[#82固定材料](https://github.com/83985151/BMAD-Project/blob/ffdc5763c9f82405b04c324310c2538dd79ccb5d/docs/verification/C-story34-ac3-directed-evidence-20261124/README.md)、[#85签收材料](https://github.com/83985151/BMAD-Project/blob/a06b7a38ea50efdc79b474f6e1ec0827125d3ed0/docs/verification/C-story34-signoff-20261124/README.md)|
|Q-14真人批次|6名非作者学生、12轮、25.4839921–57.9056102秒，固定loopback批次可追溯；工具准备不冒充真人结果|预先冻结计时起止/口述识别、请求/截图/DB交叉索引，并保留样本边界|[固定批次](https://github.com/83985151/BMAD-Project/blob/c8188defae084087c43507f78f0f72472647aa70/docs/verification/C-story32-q14-formal-20261121/README.md)、[#75](https://github.com/83985151/BMAD-Project/pull/75)、[#81](https://github.com/83985151/BMAD-Project/pull/81)|
|NFR-005异机|首次克隆/下载及运行中verify的EPERM需要辅助排错；停服务、配置代理缓存后验证通过，不是一次无辅助成功|B将停服务验证顺序与代理/缓存排障写入README后，按修订版做定向复验；保留首次失败及298项后端跳过|[异机原报告](https://github.com/83985151/BMAD-Project/blob/0c1507a3122ea5c0b665eb322ce3c27d22d1011c/docs/verification/C-nfr005-cross-machine-20261125/README.md)|
|实验A|预检多轮后正式执行仍遇环境干扰；Y首次较快、X达到10/10较快，不能挑一个指标宣布赢家|正式计时前在相同最终配置运行工具链；交付同时发布评分原件+候选manifest；首交/全通过/签认完成三时点分列|上述PR100固定事件与索引|

3.4保留首轮EXPAND PASS、首轮SHRINK FAIL、修正版限定PASS；本轮SHRINK仅锁内下限拒绝、runner清理查询报错与后续C另行无残留核验不抹去。#82 AC3及#85 AC1–AC6为功能签收，不把浏览器E2E、压力、其他NOT_RUN/PARTIAL升级。NFR-005旧底稿NOT_RUN仅属历史，后续排错通过，并在 #96 按修订后的 README 完成定向复验，不能倒写原批次。实验A旧BLOCKED属前期条件状态，正式评分文件已由 C 复核，不能继续宣称未开跑，也不能提前写C独立复现。

## 实验 A 对课件三问的回答

1. **五项指标。** 正式完成耗时两组均未登记。人工干预 X 3 次、Y 2 次；首轮通过率均为 90%；首轮有效缺陷均为 1；返工 X 2 轮、Y 1 轮。附列观察时间显示 Y 首次交付快 321.270 秒，X 达到 10/10 快 125.220143 秒。观察时间和正式完成耗时分别登记。
2. **差异来自哪里。** 两组都在 Case 9 缺少与无效字段关联的解释，说明给 X 的上游材料本身未保证满足该验收要求。X、Y 均受环境干预，任务切片也不同。需求材料、架构与项目规约在 X 作为一组输入交付，本次没有逐个控制变量，因此无法将差异单独归因给其中任何一项。
3. **外推到 12 个故事能否抵消规划投入。** 若机械地把本轮达到 10/10 的耗时差乘以 12，X 约少用 25 分 03 秒；用首次交付作为终点，X 则约多用 64 分 15 秒。两者都是用同一轮观察做的假设情景。现有材料缺可追溯规划投入，且任务切片、执行顺序与环境均有干扰，因此无法判断是否回本。

## 规划是否值得

现有证据支持的经验是：冻结接口/业务规则与证据入口帮助跨模块协作，原始运行绑定和早期可执行环境检查应提前；反复成本集中在环境、过时索引与证据绑定遗漏。尚无审计规划工时、AI建议完整原件、成本或收益，不作量化ROI或因果断言。实验只有不同切片、固定顺序的一次对照，结论限于观察。

Story 3.4 已在 PR #102 登记为 done，关闭范围沿用 AC1–AC6 的正式签收及 NFR-005 定向复验。浏览器、压力及其他未执行项保留原记录。[Story 3.4 关闭登记](https://github.com/83985151/BMAD-Project/pull/102)
