# C容量协作内部服务本地接入

## 当前状态（2026-11-13）

正式基线80250f6ff0142410b867e45baa0ab6902af1fce0，已包含PR37、PR38、PR39。B的V9分配实际回复：[PR38协作确认](https://github.com/83985151/BMAD-Project/pull/38#issuecomment-6850183607)。本地新增V9及完整容量适配器，V1–V8与基线一致。

实际完成：真实occupied（EFFECTIVE＋PROMOTED）；当前WAITLISTED按持久序号锁取；原记录保持ID/round/REGISTER关联，version+1并在同事务追加一条SYSTEM/CAPACITY_INCREASE/真实负责人PROMOTE历史。锁后重新读取服务器时间，跨截止异常传播令外层容量事务整体回滚。缺失或多个完整适配器的原有拒绝保护不变。没有新增活动取消失效适配器。

隔离MySQL8.4专项最终4项、0失败/错误/跳过，BUILD SUCCESS。实际覆盖混合占额与容量下限、FIFO及序号空洞、候补不足、原REGISTER关联与round保持、版本历史审计、V9部分NULL约束拒绝、关闭不递补、截止拒绝、历史写入故障的容量/报名回滚、精确报名主键锁等待后跨截止整体回滚，以及A详情查询capacity/occupied一致性。证据见[原始日志](verification/C-capacity-production/maven-output.txt)与[摘要](verification/C-capacity-production/summary.json)。另在最新代码执行5项纯计划测试全部通过；两类结果分开记录，不合称真实HTTP或CI。

MySQL不能使用本Unicode工作区初始化目录，改用本任务独立ASCII系统临时目录；初始化失败和首轮夹具容量错误的失败记录保留，未当成功证据发布。最终实例停止、环境恢复及清理检查通过。日常数据库未使用，未停止其他任务进程。

剩余边界：PR33未进入共同主线，不混入其HTTP与本人查询代码；首次报名竞争及本人HTTP查询一致性未在本轮执行。没有学生取消、重报或活动失效生产服务。本次仅容量技术切片，不将完整Story2.6、3.1或3.4标done。V9旧历史双NULL兼容空间不代表允许生产新PROMOTE遗漏审计。启动预检发现CANCELLED残留参与时拒绝启用并要求独立治理，不能冒充活动失效能力。

独立复核：用户已告知独立复核未发现阻断问题；本地blind复核亦回看V9约束修复。两轮各4项是同一专项的复测，最终结果仍为4项，不累计为8项。测试直接执行Flyway并装配Spring事务服务，未验证真实Boot自动迁移启动链路。摘要源码哈希为验证后快照，不声称运行前后比较。
