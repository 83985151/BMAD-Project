# 项目复盘

2026-12-01。C 汇总复盘并复核实验 A 的归档证据，B 执行实验。



## 项目整体度量（2026-12-09 结项补充）

**统计口径：** 文档与交付状态以主线固定快照 `6fbe956f3a71849a67ef3a719094a59cdf6078fe` 为准；测试数字引用各次实际执行的原始报告，保留各自产品版本、测试环境与限制。本节是结项汇总，不是一次新的系统测试或团队工时调查。项目范围为社团活动报名与名额管理系统首版。

### 1. 计划、交付与决策度量

| 维度 | 指标 | 计划或课程要求 | 实际结果 | 证据与说明 |
| --- | --- | --- | --- | --- |
| 需求 | 功能需求组数 | 按 PRD 编号 | 9 组（FR-001～009） | [PRD](_bmad-output/planning-artifacts/club-event-registration/prd.md)，按编号计数，不把组内子条款重复累计 |
| 需求 | 非功能需求数 | 至少 2 项可测 NFR | 6 项（NFR-001～006） | [PRD](_bmad-output/planning-artifacts/club-event-registration/prd.md)，数量达标不等于全部项目级验收通过 |
| 交付 | Epic 完成数 | 4 | 4/4，100% | [Sprint 状态](_bmad-output/implementation-artifacts/sprint-status.yaml)，按 done 计数 |
| 交付 | Story 完成数 | 项目计划 21，课程至少 12 | 21/21，100% | [Story 文件](_bmad-output/planning-artifacts/club-event-registration/stories)及[Sprint 状态](_bmad-output/implementation-artifacts/sprint-status.yaml)，不计 optional 的 Epic 回顾项 |
| 架构 | ADR 数量 | 至少 5 条 | 7 条 | [架构决策](_bmad-output/planning-artifacts/club-event-registration/architecture.md)，含候选方案、否决理由、最终选择及验证方式 |
| 规范 | 编号业务与技术约束 | 至少 8 条 | 17 条 | [项目上下文](project-context.md)第 4 节 |
| 决策 | 关键决策日志 | 至少 15 条 | 18 条（D-01～D-18） | [决策日志](decision-log.md) |
| AI 治理 | 独立重点修订/否决案例 | 至少 5 条实质修改或否决 AI 输出 | 5 个案例；其中 4 项有可支持的 AI 来源/修订材料，1 项为回顾性架构候选 | [AI-R01～R05](decision-log.md#重点案例速查独立的-ai-输出修订与否决)；严格原始证据口径不宣称 5 条全部核实 |
| 团队协作 | 成员与评审关系 | 三人交叉评审 | A、B、C 各负责 7 个 Story；A→B、B→C、C→A | [分工台账](docs/verification/B-final-acceptance-audit-20261125/q05-workload-ledger.md)、[Git 协作约定](GIT_WORKFLOW.md)；故事数量相等不代表实际工时相等 |
| 过程管理 | 冲刺状态与变更追踪 | Git 中多次更新 | 已版本化，4 个 Epic 均完成登记 | [Sprint 文件历史](https://github.com/83985151/BMAD-Project/commits/main/_bmad-output/implementation-artifacts/sprint-status.yaml) |
| 交付运行 | 独立电脑按 README 复现 | 可启动、可验证 | NFR-005 定向复验 PASS | [复验登记](docs/verification/B-nfr005-recheck-registration.json)，仅限固定版本和指定范围 |

#### Epic 交付分布

| Epic | 计划 Story | done | 完成率 |
| --- | ---: | ---: | ---: |
| Epic 1 用户、角色及社团基础 | 4 | 4 | 100% |
| Epic 2 活动生命周期与查询 | 8 | 8 | 100% |
| Epic 3 报名、候补与名单 | 6 | 6 | 100% |
| Epic 4 管理员查询、审计与异常处置 | 3 | 3 | 100% |
| 合计 | 21 | 21 | 100% |

完成率 = done Story 数 / 计划 Story 数。21 个 Story 的功能签收不等于全部 NFR、全部浏览器场景、压力场景或历史 NOT_RUN/PARTIAL 项已执行。

### 2. 质量与用户体验度量

| 指标 | 实际结果 | 判定与证据 |
| --- | --- | --- |
| 前端交付回归 | 34 个测试文件，415 项通过，生产构建成功 | [2026-12-04 V12 回归报告](docs/verification/B-final-v12-regression-20261204.md) |
| 普通后端交付回归 | 552 项登记；251 项通过、301 项条件跳过、0 失败、0 错误 | 同上；已执行项通过率 251/251 = 100%，登记项执行率 251/552 = 45.47%，不把跳过计为通过 |
| 活动创建专项 | 32 项通过，0 跳过 | 同上；独立 MySQL 实际迁移至 V12 |
| 报名 HTTP 专项 | 43 项通过，0 跳过 | 同上；真实 HTTP、MySQL、Session、CSRF，含报名开始时间边界 |
| 列表查询 P95 | 16.0402 ms（100 次，0 失败） | [NFR-002 原性能报告](docs/verification/C-query-performance/report.md)，阈值 2000 ms |
| 搜索查询 P95 | 12.2726 ms（100 次，0 失败） | 同上，约 1000 条活动数据 |
| 空报名详情 P95 | 5.8480 ms（100 次，0 失败） | 同上，空报名场景 |
| 非空报名详情 P95 | 5.1591 ms（100 次，0 失败） | [非空详情补证](docs/verification/B-query-stories-closeout/story25-nonempty/README.md)，单独运行，不与旧样本合并计算 P95 |
| 真人学生操作 | 6 名非作者学生，12/12 轮 PASS，25.48～57.91 秒 | [NFR-003/Q-14 真人证据](docs/verification/C-story32-q14-formal-20261121/README.md)，逐轮满足 180 秒阈值并按冻结判据识别报名结果 |
| 跨机 README 定向复验 | PASS；8 项运行检查通过 | [NFR-005 登记](docs/verification/B-nfr005-recheck-registration.json)，固定独立 Windows 电脑；保留排错及 298 项历史条件跳过 |

不同测试批次可能覆盖相同断言，不求和为独立测试总数，不以测试条目数代替代码覆盖率。查询性能为本机 loopback 串行请求，不能外推到公网或并发负载；真人样本规模有限，不能推断所有学生均可在相同时间内完成。

### 3. 工时、效率与过程缺口

| 指标 | 当前记录 | 处理方式 |
| --- | --- | --- |
| 项目实际总工时、成员工时及可用容量 | 未形成完整可审计记录 | Q-05 保持 open；不得由 Git 时间戳、PR 数或故事数反推 |
| 历史需求、架构及故事规划投入 | 未完整登记 | 不计算历史规划成本与 ROI |
| 实验 A 正式完成耗时 | X/Y 均未登记 | 首次交付、达到全部验收通过的观察耗时独立记录，详见后文 |
| 项目级缺陷总数、返工总工时 | 未形成统一去重台账 | 实验 A 的首轮缺陷和返工次数按其独立口径使用，不外推为全项目缺陷率 |
| AI Token、费用、代码生成比例、节省工时 | 未形成完整可核验记录 | 不以估计值充当实际度量 |
| 代码覆盖率 | 本次未取得统一覆盖率报告 | 不用测试通过数代替覆盖率 |

来源：[Q-05 台账](docs/verification/B-final-acceptance-audit-20261125/q05-workload-ledger.md)、[Sprint 状态](_bmad-output/implementation-artifacts/sprint-status.yaml)、[AI 使用证据](docs/ai/decision-session-evidence.md)及后文实验 A 复盘。

### 4. 度量结论与后续改进

| 复盘维度 | 观察到的效果与不足 | 下一次行动建议 |
| --- | --- | --- |
| 交付与协作 | 4/4 Epic、21/21 Story 完成；交叉评审与版本化状态提供可追溯交付入口。三人各 7 个故事只能说明数量分配，无法证明负载均衡。 | 建议 B 在每个 Story 领取、开始、评审和关闭时维护估算、实际工时及容量；A/C 核对各自记录。 |
| 质量管理 | 并发一致性、权限、时间边界等已有真实专项证据；最新普通后端回归仍有 301 项条件跳过。 | 建议 C 按需求编号维护证据矩阵，分别登记 PASS、FAIL、NOT_RUN、PARTIAL、条件跳过和被测 SHA；有必要时才补定向测试。 |
| 规划效果 | ADR、接口契约和项目规则帮助确定模块责任与验收边界；实验 A 的首次交付和全部验收通过耗时方向相反。 | 建议下次在相同环境预检后进行多组匹配切片实验，记录实际规划投入与正式签认时间，避免把单次观察解释为确定因果。 |
| AI 辅助治理 | 18 条决策和 5 个重点案例形成索引，仍有一项原始 AI 输出未恢复；已有返工说明表明 AI 自述完成不能替代外部验收。 | 建议 A/B/C 在关键否决发生时即时保存脱敏 AI 输出、人工理由、修订 diff 和实际验证结果；不事后虚构。 |
| 用户体验与复现 | 12/12 真人轮次达到三分钟目标，独立 Windows 复验通过；样本、版本与环境适用范围有限。 | 建议 C 保留同样的计时和判定标准，新增场景时报告独立批次；B 维护 README 与依赖排障步骤。 |

**课程实验 B 的处理：** 仓库[实验 A 方案](docs/testing/C-experiment-A-plan.md)记录“实验B按用户说明已课堂取消，不再纳入”。本复盘据该项目记录不新增实验 B 的虚构数据或结论；若课程最终口径变化，应以教师要求为准。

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
