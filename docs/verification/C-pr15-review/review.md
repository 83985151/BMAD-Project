# C 对 PR15 社团管理的独立复核与复现

日期：2026-11-10。只使用已获取的本地 origin/pr/15，完整提交 6aee9849ecb431628c15fa611381dca4c12d15ae；未fetch，不声称GitHub此刻最新，也未读取GitHub讨论。本次报告不是Approve或合并意见。

## 目录、隔离与材料来源

独立detached worktree为 C:/Users/卢怡庭/.codex/worktrees/review-pr15-clubs/BMAD-Project。F:/BMAD-PR15-review 是指向该目录的ASCII junction，不是原项目；原 F:/BMAD-Project 分支 feat/C-registration-write 及其全部未跟踪报名源码/证据保持原状，PR16审查目录证据保留。

先完整阅读README、Test-ClubManagement.ps1、Test-ClubManagementHttp.ps1及公共原生命令辅助函数；两脚本使用随机端口、新数据目录、datadir归属核验、独立库/凭据组，只停止本脚本进程。V5拒绝有旧活动的数据库是README明确限制；不得把测试repair/清空夹具用于开发或生产旧活动库。原有V1～V4对07b615d052ae2e2827b97ed3e0471bcb913af011的Git差异为空，仅新增V5。

B证据仍为该提交自带的docs/verification/club-management-storage-checks.json、club-management-http-checks.json，本次未覆盖。C实际输出全放在本目录，不能把B结果冒充本次执行。

## 本次实际结果

- 按README执行Test-ClubManagement.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4' -Offline。首次中文目录MySQL初始化失败，测试未执行，日志storage-console.txt保留；原生命令诊断为无法创建datadir及打开mysql.log。换ASCII别名后成功，MySQL8.4.13隔离实例cef8fae0cdfa：141项中109项通过、32项跳过，失败/错误0。社团MySQL15、社团MVC5；跳过的是账号9、活动锁12、报名存储11，不能作为这三套本次复现通过。详见storage-summary.json、storage-maven-output.txt及storage-console-ascii.txt。
- 后端以项目-gs/-s及-o -DskipTests package打包，退出0，package-output.txt保留，不把跳过打包算额外测试。
- Test-ClubManagementHttp.ps1使用另一独立实例ea3afbbe2b1542ba94ef9f252a3fd3c5及真实登录Session/CSRF，28项全部通过，脚本退出0。见http-console.txt、http-summary.json。数据库凭据及账号加密文件仅留忽略目录，不导出Cookie/token/密码。
- 前端首次npm ci --offline因缺少xmlchars缓存失败；正常npm ci成功，但Vitest从junction解析回中文路径后模块加载失败，0项执行，不记成产品测试失败或通过。日志全部保留。随后git archive同一HEAD的frontend原样导出至实际ASCII目录 F:/C-pr15-frontend-6aee984，离线npm ci、npm test、npm run build：3文件20项测试通过，构建退出0。见frontend-ascii-test-output.txt、frontend-ascii-build-output.txt；既有失败日志不删除。
- 复现后检查审查路径下的mysqld/java进程残留为0，见independent-summary.json。该摘要记录提交、实际数量及源码哈希；不是B脚本原有证据。脚本环境变量恢复不能记作完全成功，见下述发现。

## 逐项代码结论

1. 管理员权限：ClubAdminController.java:24起各入口均调用A的AccessAuthorizer.requireRole(ADMIN)，Session写操作保留CSRF。ClubAdminMvcTest覆盖学生/负责人对创建、编辑、停用和分配的拒绝并verifyNoInteractions；HTTP复现登录三角色、匿名401/非管理员403及缺CSRF不写入。内部ClubService不是公开入口，不重复实现身份解析。
2. 名称唯一：ClubService.java:88起Unicode首尾空白规范化、长度限制；V5:13及19全局大小写不敏感唯一键，停用记录仍占名。并发大小写名称一个成功；停用后不能改名释放，重复名称HTTP409。名称/简介Unicode长度测试实际通过。
3. 每负责人最多一个社团：V5的club_organizer以user_id为主键；ClubService.assign锁稳定用户记录、验证正式CLUB_MANAGER角色及目标存在后upsert/解除。并发分配后恰一归属、错误目标保留原归属均通过。没有新增ORGANIZER角色或回写V2。
4. 软停用：ClubService.disable只更新club状态，ClubRepository.disable不删除成员/活动/报名。MySQL测试保留归属和活动、区分停用后读/写；HTTP夹具进一步核对账号启用、活动PUBLISHED、有效报名及历史保留。没有声称报名/递补真实集成已完成。
5. 归属下一请求生效：findMembership每次查询数据库，不放入Session。ClubManagementMySqlTest.samePrincipalUsesLatestDatabaseMembershipWithUnifiedAuthorization在同一Authentication下结合真实归属及A授权器验证旧范围失效、新范围可访问、解除后拒绝。HTTP脚本102行只验证管理员读取及DB新归属，不是负责人业务端点权限端到端证明，见验证边界。
6. 事务回滚：ClubManagementMySqlTest.java:197起在外层事务中改名称、改归属后插入非法外键，断言真实MySQL1452并核对原名称/归属恢复；不是仅模拟异常或仅检查行数。共享社团锁阻止停用、用户锁阻止改归属由NOWAIT3572验证；未夸大为所有活动/报名跨模块并发已验收。

## 发现、影响与建议

### 1. 环境变量缺失状态未精确恢复（脚本问题，建议修复）

位置：scripts/Test-ClubManagement.ps1:147，scripts/Test-ClubManagementHttp.ps1:126。两处将原本为null的值直接传入.NET string参数；当前PowerShell环境的最小无秘密探针确认，原本不存在的变量变为存在的空字符串。脚本后续未比较原状态，不能声称环境完全恢复。直接在同一PowerShell会话运行时影响后续按变量存在性判断的逻辑；本次由独立子进程运行，不会修改用户全局环境或原工作区。

建议：对原null显式使用[NullString]::Value，finally后逐项按区分null/空串比较恢复结果，检查失败应返回失败。此处不修改B源码。

### 2. 归属即时生效的HTTP证据范围需保持准确（非已发现业务缺陷）

位置：scripts/Test-ClubManagementHttp.ps1:99～102。本用例move之后仍由管理员查询负责人列表；没有使用manager原Session访问一个按社团鉴权的业务HTTP资源。不能仅以这项名称中的without-relogin认定负责人旧权限已在真实HTTP请求失效。上述真实DB+同Principal统一授权器测试提供内部验证，但完整负责人业务端点尚未在该脚本覆盖。

建议：当前报告明确分层证据；相应业务端点具备后补原Session访问旧社团被拒/新社团允许/解除后拒绝，不为此虚构活动或报名接口。

### 环境适配记录

中文路径MySQL初始化及Vitest模块加载失败已记录，ASCII独立路径复现通过；本次不能据此断言其他机器存在相同问题。建议README补充已复现的Windows路径限制或提供可配置隔离运行根目录。未作为社团业务阻断缺陷。

## 最终边界

所查范围未发现阻断性业务缺陷。V5对既有活动库的迁移仍需评审真实归属方案；当前通过仅新隔离库。没有执行长期开发库迁移、完整报名/活动状态集成、NFR或浏览器人工交互验收。工作区仅新增C独立复核证据，不改业务代码或B证据；未提交、推送、Approve、合并或更新故事状态。

## 2026-11-10 环境恢复问题修复复核跟进

**当前状态：修复代码已只读核对；20项测试结果依据此前提供的执行结论，未附专项原始日志，本证据包无法独立核验该次执行。** 修复提交 `55a1d7d3f6cb0724f675201b2d87848b90417887`。保留上方对原提交6aee9849ecb431628c15fa611381dca4c12d15ae的缺陷及全部历史测试记录；其“建议修复”是发现时状态，当前结论以本段证据边界为准。

本次只读核对修订：Local-Dev.Common.ps1新增Restore-ProcessEnvironmentSnapshot，显式保留null并区分null/空串校验；两份社团验证脚本调用该辅助函数，清理异常路径仍进入环境恢复，秘密变量在内层finally清除。

环境恢复专项已独立执行 **20项通过**，结果来源为用户本轮明确提供的实际执行结论；本次整理没有重新运行脚本。对应专项脚本为该提交的scripts/Test-ProcessEnvironmentRestore.ps1，范围是环境恢复及两份真实finally的清理异常路径，**不是重跑全部社团业务测试、HTTP28项、前端20项或先前后端109项**。本轮未提供新的专项原始日志，不补造日志、失败数或执行命令。结构化跟进见[专项复核记录](environment-restoration-recheck.json)。此前业务测试结果、失败记录及其他验证边界保持原结论。
