---
title: 'R03/R04容量与取消竞争定向补证'
type: 'chore'
created: '2026-11-14'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
---

<frozen-after-approval>

## Intent

补齐PR45和C复核明确指出的R03/R04覆盖缺口：真实容量/取消服务在独立READ_COMMITTED事务中竞争同一活动PRIMARY记录，记录精确锁依赖，逐条验证状态、版本、完整历史、原请求关联及非零队列。容量先提交时验证PROMOTE之后被EVENT_CANCEL且历史版本连续；取消先提交时验证容量因生命周期拒绝且全业务表相对取消完成后的快照零变化。

只增加独立测试、隔离执行器及新证据，不改生产代码、V1–V9、既有PR45历史证据或完整Story2.8状态。复用C测试夹具，样本含非初始轮次/版本、学生主动取消和已失效记录。文件直接UTF-8采集，不用控制台解码推断中文原因。只执行R03/R04，结果与C复核签认分开；本次不自动推送或创建PR。

</frozen-after-approval>

## Implementation Notes

- 无未决业务选择，无不可逆操作。所有数据位于新随机端口隔离实例，结束验证进程退出和环境恢复。
- 新增backend/src/test/java/cn/edu/club/event/EventCancellationCapacityRaceMySqlTest.java，复用同包C配置/夹具与锁观测，明确仅运行新增两项，不继承原测试。
- 新增scripts/Test-EventCancellationCapacityRace.ps1，沿用C隔离实例及-gs/-s配置，采集两个结构化UTF-8场景文件、源文件清单、摘要和清理证据。
- 新增docs/verification/B-story28-r03-r04/，记录新轮次及待C复核状态；旧PARTIAL证据保留不改。

## Verification

- 2026-11-14，基线889d2a3106130657631090c0d4d5689ea9c6921c，最终隔离轮次c80ec4fa4b99：新增专项2/2通过，0失败、错误、跳过。早先调试轮次不累加计数。
- 真实写服务直接竞争活动锁；逐条版本、完整历史、请求与非零队列保持，以及R04七表零写入均断言通过。UTF-8结构化文件无替换字符。
- 测试前后源文件SHA256一致；实例停止、环境恢复及独立进程残留0检查通过。生产代码和V1–V9未修改。
- 证据目录docs/verification/B-story28-r03-r04/；执行PASS、正式C复核PENDING_C；完整Story2.8继续in-progress。

## Review Triage Log

- medium / patch / fixed：独立盲审指出手工预锁及R03先读后写掩盖真实写服务的取锁路径。已删除预锁，使等待方直接调用写服务；R03 token由持锁事务提供，明确白盒边界。复核确认关闭，最终2项重新执行通过。无延期或未解决项。
