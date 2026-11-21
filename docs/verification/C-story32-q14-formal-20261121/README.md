# Story3.2 AC-5／Q-14正式真人流程证据

**限定结论：固定产品版本`4d72d3b2a3d0efb182dfe285b054e81d0cabe309`，6名非作者学生按冻结流程各执行OPEN/FULL两轮，共12轮全部PASS，耗时25.48–57.91秒。**本包是作者整理与自查，不是独立复核或A正式团队评审；不扩大为Story3.1–3.6全部完成，不修改故事或sprint状态。

|参与者|第1轮|秒|结果|第2轮|秒|结果|
|---|---|---:|---|---|---:|---|
|P01|OPEN|41.265293|PASS|FULL|32.1222618|PASS|
|P02|OPEN|57.9056102|PASS|FULL|27.3544763|PASS|
|P03|OPEN|31.6104014|PASS|FULL|36.4331246|PASS|
|P04|FULL|32.8626991|PASS|OPEN|32.8187387|PASS|
|P05|FULL|25.4839921|PASS|OPEN|31.2739331|PASS|
|P06|FULL|26.8714779|PASS|OPEN|47.7676288|PASS|

每轮均≤180秒；没有以均值替代逐轮判定。实际用户操作和C观察记录为主体，HTTP／数据库用于对照，不能取代真人。预检账号、计时干跑和重复GET不累计为正式轮次。

## 依据与责任

- [固定Story3.2](https://github.com/83985151/BMAD-Project/blob/4d72d3b2a3d0efb182dfe285b054e81d0cabe309/_bmad-output/planning-artifacts/club-event-registration/stories/3-2-my-registrations.md)：AC-5“三分钟完成并识别结果”，`owner:C`／`reviewer:A`，关联NFR-003。
- [固定PRD](https://github.com/83985151/BMAD-Project/blob/4d72d3b2a3d0efb182dfe285b054e81d0cabe309/_bmad-output/planning-artifacts/club-event-registration/prd.md)：NFR-003可用性。
- [S32-D2第4节](https://github.com/83985151/BMAD-Project/blob/4d72d3b2a3d0efb182dfe285b054e81d0cabe309/docs/design/story32-query-acceptance-draft.md)及[后续B正式交接](https://github.com/83985151/BMAD-Project/blob/4d72d3b2a3d0efb182dfe285b054e81d0cabe309/docs/testing/B-story32-environment-handoff.md)确定冻结方法。草案旧标题仍有“待确认”，后续交接已引用A正式批准及B允许开发，不能据旧标题重新制定规则。
- [项目分工](https://github.com/83985151/BMAD-Project/blob/4d72d3b2a3d0efb182dfe285b054e81d0cabe309/_bmad-output/planning-artifacts/club-event-registration/%E5%88%86%E5%B7%A5.md)及[GIT_WORKFLOW](https://github.com/83985151/BMAD-Project/blob/4d72d3b2a3d0efb182dfe285b054e81d0cabe309/GIT_WORKFLOW.md)：C负责证据，C→A正式评审；B协助环境，不替代A。此次按用户要求仅作者自查，不另排内部独立复核。

## 阅读顺序

1. [METHOD.md](METHOD.md)：冻结任务、计时起止、成功判据、真实执行与最小投影方法。
2. [trials.csv](trials.csv)与[observations.csv](observations.csv)：12轮计时、账号槽位、路径、口述原话及无帮助/异常报告。
3. [screenshot-index.json](screenshot-index.json)、[round-comparison.csv](round-comparison.csv)：每轮真实截图与HTTP／数据库对照入口。
4. [data/timers.json](data/timers.json)、[data/requests.json](data/requests.json)、[data/database-snapshots.json](data/database-snapshots.json)、[data/test-account-map.csv](data/test-account-map.csv)：原始计时与白名单请求，24份只读快照的必要投影和最小测试账号映射。
5. [environment.json](environment.json)、[source-binding.json](source-binding.json)、[PORTS-AND-CLEANUP.md](PORTS-AND-CLEANUP.md)：产品／工具／JAR、13次Vite启动及清理依据。
6. [LIMITATIONS.md](LIMITATIONS.md)、[author-check.json](author-check.json)、[manifest.json](manifest.json)、[SHA256SUMS.txt](SHA256SUMS.txt)：已知限制、作者自查及归档字节哈希。

## 固定绑定与清理

产品前后端：`4d72d3b2a3d0efb182dfe285b054e81d0cabe309`；工具PR73：`6f06c3a02a56ab90ed20df476899a56f213a6ebe`。JAR SHA256：`f704ae4d3ab2b4f634513134aed533ce7dcf7d63ec5992f20a28ec54ae51300d`。归档分支的HEAD是归档基线，不改写实际产品／工具版本。

MySQL59933、Boot59934。预检Vite60729，正式轮次重新启动后变化，最后一轮13864；不是把同一进程的两个端口混写。详见逐项原始启动与进程证据。结束于14:57:21核验：所属Boot/MySQL/Vite进程残留0，59933/59934/13864无监听，工具调用前后环境变量无差异。15:07:32另做归档时只读补核：所有15个记录端口无监听、所属进程0；补核不冒充执行时历史扫描。

## 原始材料与隐私

原包保留在作者F盘本地，未移动、覆盖或删除。只选12张正式最终页面原图、必要计时／请求／数据投影及清理材料；排除预检截图、产品/JAR/依赖目录、XML、HAR、密码、Cookie、Session/CSRF/认证标记原值及真实参与者资料。测试账号为合成账号，不是参与者真实身份。源文件名和SHA256在各投影及[source-provenance.json](source-provenance.json)中记录。

本轮仅本地归档，无提交、推送、PR或消息发布。原失败证据及既有D1/D2/C、竞态测试结论不改写。
