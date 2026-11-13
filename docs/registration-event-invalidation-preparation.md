# C｜Story 2.8／3.4｜活动取消失效生产接入

基线：`3d442982f16c193555355ae80223a29916b04282`，任务分支`feat/C-event-cancellation-integration`。协议依据为PR42固定提交[a7ec8f33bf9f2ce29b0da44124c78b816de9e580](https://github.com/83985151/BMAD-Project/commit/a7ec8f33bf9f2ce29b0da44124c78b816de9e580)，不合入其文档分支。主线Git祖先已包含容量提交b8c1240及V9；核对时GitHub API仍显示PR40/42未合并，该状态与Git祖先事实分开记录。

唯一完整EventCancellationRegistrationPort生产实现加入B的同数据源、同物理连接、非只读READ_COMMITTED事务；活动先锁，再按报名ID逐主键加锁。真实EFFECTIVE/PROMOTED/WAITLISTED转为EVENT_INVALIDATED，version+1且恰追加一条EVENT_CANCEL历史；保留ID、round、wait_seq、原REGISTER关联与队列高水位。历史记录真实管理员、B传入的同一次UTC毫秒时间和公开原因。executor_type/trigger_source均NULL，不套用PROMOTE。学生主动取消、已失效及旧历史保留，无递补。启动前只读检查旧CANCELLED参与残留，存在则拒绝启用，不自动治理。

## 本地验证

```powershell
./scripts/Test-CEventCancellation.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4' -Offline
```

最终2026-11-14T00:23:59+08:00隔离实例c_cancellation_d76637619bba，MySQL8.4.13，实际从空库应用V1–V9。专项6项通过，0失败/错误/跳过，BUILD SUCCESS。各轮复测不累加数量。容量与取消完整适配器在测试上下文中各1。

- 混合参与逐条核对前后状态、round、新版本、管理员、同一传入UTC毫秒时间、公开原因与两结构化字段NULL；学生取消原历史及完整请求关联不变。
- 非零queue.last_seq=77样本成功失效后保持77；四阶段失败快照包含队列及registration_request所有字段（request_id采用HEX精确比较）。
- 部分当前更新、报名历史、B取消审计及最终结果读取故障整体回滚；空报名、合法重复原原因零重复写入、旧取消无审计保留、残留预检拒绝。
- 真实首次报名服务与取消双向精确活动主键锁等待；A公开详情查询仓储隐藏。

证据：[原始日志](verification/C-event-cancellation-production/maven-output.txt)、[摘要](verification/C-event-cancellation-production/summary.json)、[手册状态](verification/C-event-cancellation-production/acceptance-results.json)。哈希为验证结束后源码快照，不声称运行前后比较。隔离实例停止、环境恢复、清理检查通过；不使用日常数据库。独立复核未发现代码阻断，锁顺序问题已修正回看；本轮按用户转述的独立复核意见补强逐行历史、完整请求和非零队列断言。

## 未验证边界

测试直接执行Flyway并装配Spring事务服务，未验证真实Boot自动扫描/迁移启动、缺表启动失败、真实管理员Session/CSRF成功HTTP、浏览器恢复或完整公开列表/搜索HTTP。本人结果HTTP仍依赖PR33；容量与取消完整竞争未运行。手册整项按NOT_RUN/BLOCKED记录，内部5项证据不冒充27项端到端通过。此前6项准备验证仅历史记录，不计入本轮生产通过数。

V1–V9未修改，不新增迁移。不扩展学生取消、重报、完整名单或导出，不将完整Story2.8或3.4标done。

PR44 A/B复核增量：成功路径逐条比较current与EVENT_CANCEL的wait_seq；完整registration_request所有字段采用HEX精确比较；新增round3/version7合法REAPPLY样本，验证round3/version8及旧FIRST/新REAPPLY关联不变。脚本源码枚举、哈希和Git基线均基于repoRoot，实际从F:/目录用绝对路径调用通过，6项不与历史轮次累加。acceptance元数据已改为适配器已实现、内部专项部分通过，27项端到端状态保持不变。
