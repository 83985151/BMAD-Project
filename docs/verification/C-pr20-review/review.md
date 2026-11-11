# C 对 PR #20 的独立审查与复现

日期：2026-11-10。通过Clash7890及HTTP/1.1获取refs/pull/20/head，固定被测提交 **f47ec583059a6a2d991bf33d1494d0762757b236**，标题“更新活动创建的main同步与评审准备记录”。只审查该版本，不推断之后更新或GitHub讨论结论。

## 材料与隔离

独立detached worktree：C:/Users/卢怡庭/.codex/worktrees/review-pr20-events/BMAD-Project，ASCII别名F:/BMAD-PR20-review。沿用此前实际遇到的Windows中文路径限制预防方案，不覆盖PR15/PR16或报名工作区。前端按同一HEAD的git archive原样导出F:/C-pr20-frontend-f47ec58，源码不修改。

先阅读README及两份完整脚本：Test-EventCreation.ps1、Test-EventCreationHttp.ps1。MySQL8.4验证在新目录、随机端口及凭据上运行，变更账号前比较@@datadir；业务账号只获本次库权限，MySQL专项另授performance_schema只读查询权限，仅用于隔离测试。进程清理只针对本次Start-Process句柄；恢复环境的finally调用Restore-ProcessEnvironmentSnapshot，清理异常仍恢复，不输出秘密值。HTTP脚本每次重新打包当前源码，比较打包前后源码清单，记录提交和JAR哈希，不信任旧JAR。

范围：本次仅新增C-pr20-review目录。B已有docs/verification/event-creation-checks.json及md保留不动，不能当成C本次结果。C实际摘要为[independent-summary.json](independent-summary.json)，原始日志如下。

## 实际命令及结果

1. `./scripts/Test-EventCreation.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4' -Offline`：隔离实例6fd6f8647279，MySQL8.4.13，17项全通过、0失败/错误/跳过，脚本退出0。其中EventCreationMySqlTest 9、MvcTest 5、InputTest 3。见[脚本输出](mysql-console.txt)、[Maven原始输出](mysql-maven-output.txt)、[脚本摘要](mysql-summary.json)。V1→V5后准备旧最小活动行再执行V6，未知新增字段保持NULL，不补造历史。
2. `./scripts/Test-EventCreationHttp.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4'`：新实例d27fc65605ae4c52a5b223887940dc8b，真实Session/CSRF及数据库HTTP检查47项全部通过，脚本退出0。脚本内部以项目-gs/-s和-DskipTests package构建当前源码，构建通过不重复计作测试。见[HTTP输出](http-console.txt)、[HTTP摘要](http-summary.json)、[源码打包输出](http-build-output.txt)。摘要revision为被测提交，源文件哈希与当前审查源码全部匹配。
3. 同HEAD实际ASCII前端导出目录执行 `npm ci --offline`、`npm test`、`npm run build`：5文件39项通过，构建退出0；其中EventCreation组件16、event-app3，其余既有组件20。见[安装日志](npm-ci-output.txt)、[测试日志](frontend-test-output.txt)、[构建日志](frontend-build-output.txt)。这是组件测试和构建，不冒充人工浏览器操作。
4. `./scripts/Test-ProcessEnvironmentRestore.ps1`：26项恢复检查通过，含四份验证脚本真实finally清理异常路径，见[原始输出](environment-output.txt)。没有额外启动数据库。

执行后确认本次审查路径的mysqld/java进程残留0，环境专项及脚本正常退出。已对本次可用临时账号明文凭据进行日志字面值匹配，命中0；不导出.local数据库、密码文件、Session/Cookie/CSRF token或Surefire系统属性XML。额外SQL/JVM诊断仍在忽略目录，不上传凭据组。

## 重点核对

- 身份及归属：EventCreationService.java:25从A统一授权器要求CLUB_MANAGER，不采信请求体身份。输入白名单拒绝clubId/userId/role/lifecycle等额外字段。第28行锁真实用户/归属/社团后取实时membership，事件clubId由服务端提供。没有既有活动行时从用户→归属→社团开始，不虚构活动行锁。
- 停用/调离并发：ClubService.lockMembership复查数据库角色，锁用户、归属并共享锁社团；停用前提交则等待的创建拒绝，调离前提交则使用新社团；创建先完成而停用随后提交时保留原待审核活动。EventCreationMySqlTest.java:118验证取时前关键行已锁，129/142/154覆盖上述顺序；本轮这些测试通过。等待证据的精确性限制见下一节。
- 字段和时间：EventCreationInput.java只接受纯文本及整数，拒绝转换/溢出/非法UTF16；标题100、内容5000、地点200个Unicode码点。时间必须带偏移，转UTC截去毫秒以下部分，UTC年份1000～9999；锁后服务器now必须早于deadline，deadline早于startsAt。上述新增限制沿用本PR spec的实施依据，A/C最终限制核对状态仍以文档为准，不冒称本轮团队共同批准。真实MySQL/HTTP覆盖偏移、小数截断、Unicode上限和无写入拒绝。
- 待审核落库：EventCreationRepository.java:25固定PENDING_REVIEW、未关闭、取消原因为NULL；标题/地点规范化、正文纯文本原样，createdAt为锁后服务器时间。不能由客户端指定发布。HTTP47项验证响应及持久化字段和刷新一致。
- 跨社团读取：Repository.find/list均带当前社团限定，调离后旧活动归属不迁移，读取旧社团活动与不存在资源统一404；当前社团列表排除旧活动。真实原负责人Session的调离后读/列表/下一次创建由HTTP覆盖；停用保留读、禁止创建。
- 失败回滚：EventCreationMySqlTest.java:106在真实外层事务中创建后抛异常，外部连接核对活动行0；不是mock数据库。尚未在HTTP层注入提交失败，不将其描述为完整网络故障/数据库提交故障验收。
- 迁移：与PR15基线6aee9849ecb431628c15fa611381dca4c12d15ae以及当前main共同祖先比较，V1～V5无差异，仅新增V6。V6仅追加可空字段及索引，旧行保留未知NULL。没有对现有日常数据库执行迁移。

## 发现及建议

### 并发测试等待观测尚未绑定连接和目标行（测试证据补强，非已证明业务缺陷）

位置：backend/src/test/java/cn/edu/club/event/EventCreationMySqlTest.java:166～170的awaitLockWait。仅按当前schema及app_user/club表统计data_lock_waits，不匹配等待连接、持锁连接、具体用户/社团主键，也未输出该锁记录。当前独立库及单工作线程减少误判机会，且结果断言已通过；但若未来同库出现其他等待，此计数可能由其他事务满足，不能作为精确事务链的证据。

建议：记录两侧CONNECTION_ID，关联threads和requested/held锁，核对目标主键与WAITING/GRANTED，确认匹配后才释放持锁事务，并输出无秘密的观测记录。本轮不改测试代码。NOWAIT3572行锁验证和最终业务结果仍作为其各自证据保留，不因此宣称三个竞态已穷尽。

## 结论和边界

当前范围未发现确定的阻断性创建实现缺陷，存在上述并发证据精确性补强项。字段上限/创建时间等新增约束的最终评审仍待相应团队核对；本次不通过故事、不批准PR。

本次不是全后端回归，也未重复运行报名写入、取消、递补、审核发布或NFR负载验收；17项、47检查、39项组件及26项环境检查分别记录，不混计为一种业务测试。原报名工作区及已有证据保留，不提交、推送、合并或修改业务代码。
