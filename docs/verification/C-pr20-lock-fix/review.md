# C 对 PR #20 锁等待证据修订的独立复核

日期：2026-11-10。本轮通过Clash7890/HTTP1.1成功fetch PR20 head，最新提交与B所述3ecc88a一致，完整编号 **3ecc88a4faab7419b1b00b0e6ac05eed79bea9f8**。此前被测提交为f47ec583059a6a2d991bf33d1494d0762757b236。旧C报告/原始日志仍保留在review-pr20-events目录，未覆盖、未纳入PR17。

## 增量及结论

两版本差异仅6文件：EventCreationMySqlTest.java、Test-EventCreation.ps1、该子任务规格及B的三份验证记录。业务src/main、frontend及全部迁移无差异，本轮无需重跑HTTP、前端或无关全量套件。

**此前“等待观测未绑定双方连接及目标行”的问题本轮已修正并经独立执行复核。** 未发现本次修订的阻断问题。这不是批准PR，也不是全业务重新验收。

## 静态复核依据

EventCreationMySqlTest.java:148/164/176将场景名、持锁连接、待完成的等待连接Future、表名和真实夹具主键传给confirmLockWait。submitWaiting:186在工作线程真实READ_COMMITTED事务中取得CONNECTION_ID再调用业务；业务加入已有事务，因此不是临时自动提交连接编号。

confirmLockWait:200先要求两连接不同；lockWaitRows:236通过data_lock_waits及threads匹配请求/阻塞连接，按同引擎关联requested/held锁，双侧限制同schema、目标表、PRIMARY、RECORD及准确LOCK_DATA，过滤WAITING/GRANTED。不只按schema计数。观测必须恰一条；Future未结束后，再校验反向连接与key+1查询为空。观测和输出都在持锁tx回调返回之前，回调退出后才提交放锁，不以固定sleep证明等待。

脚本Test-EventCreation.ps1:132起要求恰3条、场景唯一，逐一核对表、PRIMARY、主键、连接、状态及三个确认布尔值。观测账号独立且仅performance_schema三表SELECT；业务账号移除全局元数据读取权限。轮询10秒、查询2秒、Future10秒；线程shutdownNow并awaitTermination10秒。异常经事务回滚及finally清理，不扩大现有开发库权限。

## 本次实际三条观测

隔离库b_club_management_91776ccf279c，MySQL8.4.13。

| 场景 / 对应测试 | 等待连接 | 持锁连接 | 表 / PRIMARY主键 | 状态及顺序 |
| --- | ---: | ---: | --- | --- |
| disable-before-create / disableBeforeSubmissionCommitsMakesWaitingCreateReject | 78 | 77 | club / 6 | WAITING / GRANTED；提交前等待Future未结束；停用提交后创建返回CLUB_DISABLED且无活动行 |
| create-before-disable / creationBeforeDisableCommitsKeepsPendingHistory | 90 | 89 | club / 7 | WAITING / GRANTED；创建提交前停用Future未结束；提交后停用完成，原待审核活动保留，后续创建拒绝 |
| reassign-before-create / reassignmentBeforeSubmissionCommitsUsesNewClub | 104 | 103 | app_user / 6 | WAITING / GRANTED；调离提交前创建Future未结束；提交后新活动归属新社团 |

三条记录均有confirmed_before_owner_commit=true、waiter_incomplete_when_observed=true、mismatched_connection_and_key_rejected=true。实际JSON记录见[脚本摘要](mysql-summary.json)及[Maven原始日志](maven-output.txt)，不能拿B提交中的连接编号当作本轮数据。

## 独立执行

在新detached worktree review-pr20-lock-fix，经ASCII别名F:/BMAD-PR20-lock-fix运行：

```powershell
./scripts/Test-EventCreation.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4' -Offline
./scripts/Test-ProcessEnvironmentRestore.ps1
```

活动创建专项 **17项通过，失败/错误/跳过均0，BUILD SUCCESS，完整脚本退出0**：MySQL9、MVC5、输入3。环境恢复专项 **26项检查通过，退出0**，含四份脚本真实finally的清理异常路径。没有重跑HTTP47项、前端39项或全后端回归；它们仍仅属于此前f47ec58的历史证据，不自动移作新提交结果。

[独立摘要](independent-summary.json)、[专项脚本输出](mysql-console.txt)、[环境恢复原始输出](environment-output.txt)分别保存本轮提交、源码哈希、三条观测和实际范围。MySQL/后端本次进程残留0，诊断目录.local/event-creation-tests/91776ccf279c保留。未导出数据目录、凭据、Session/Cookie/CSRF token或Surefire系统属性XML。B自带验证文件没有被覆盖，旧审查目录和报名开发工作区均未操作。

本轮仅新增C-pr20-lock-fix证据，不修改业务/测试源码，不提交、推送、批准或合并PR，不更新故事状态。
