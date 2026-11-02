# 成员 C 基础工程独立复现报告

执行人：卢怡庭（C）；日期：2026-11-02。

复现目录：F:\BMAD-B-review。代码基线：c7533ff9b4427c9d0f8c02ca4ed40e0803a84e9d；使用独立 worktree 固定 B 分支版本，未合并到个人文档分支。

## 结论

本机前端依赖安装和生产构建完成，后端 3 项 MVC 基础测试通过；数据库初始化及前后端启动成功，8 项真实数据库、HTTP、前端代理检查全部通过。可以认定本机基础工程连接链路复现成功。

不代表真实登录、活动、报名、候补、导出等业务完成，不代表业务并发、事务、完整权限及全部 NFR 验收通过。未执行停库恢复或完整停启，不可套用 B 的 11 项结果；未完成三台电脑复现。

## 环境和辅助方式

| 项目 | 本次记录 |
| --- | --- |
| 系统 | Windows；未归档精确系统构建及硬件，不构成绩效/性能基准。 |
| PowerShell | 7.6.9，终端版本输出确认。 |
| Java / Maven | Oracle JDK 17，Maven 指向 D:\JAVA\jdk17；Maven 3.9.9。 |
| Node / npm | 24.18.0 / 11.16.0。 |
| 前端 / 后端 | 日志显示 Vite 8.3.5、Spring Boot 3.5.16。 |
| MySQL | 8.4.13，127.0.0.1:3307，来自联调 JSON 实测。 |
| 应用地址 | 前端 127.0.0.1:5173；后端 127.0.0.1:8080。 |

C 本人执行并观察，AI 辅助解释、环境准备、排错和整理报告，不应表述为无额外指导的复现。原 PowerShell 5.1 后补装 7；用户确认旧数据不需保留后卸载 MySQL 5.7、安装 8.4.13 程序，再由项目脚本创建全新实例。未核查所有旧数据目录是否被删除。

MySQL 二进制位于 C:\Program Files\MySQL\MySQL Server 8.4。项目数据和 Windows 用户加密凭据在忽略目录 .local/，不上传、不跨电脑复制。

## 实际过程

1. 创建独立目录：git worktree add --detach F:\BMAD-B-review origin/docs/B-sprint-planning。
2. 进入 F:\BMAD-B-review，执行 .\scripts\verify.ps1，并通过 Tee-Object 收集日志。实际日志在 frontend/verify-C.log 找到，后复制到 C 专属证据目录；未因查找日志重复运行测试，路径偏差根因未确定。
3. 执行 mysqld.exe --no-defaults --version；运行 .\scripts\Initialize-LocalMySql.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4'；随后运行 .\scripts\Start-Dev.ps1。
4. 终端截图显示数据库 ready、后端打包 BUILD SUCCESS 和开发环境 ready；浏览器基础页显示后端与数据库连接正常。Start-Dev 打包跳过测试，不能另计为测试通过。初始化/启动完整日志及浏览器截图没有另行收入本证据包，来源为本次会话中的 C 操作截图。
5. 执行 .\scripts\Test-LocalDev.ps1，使用 Tee-Object 保存 local-dev-C.log；没有加 -ExerciseDatabaseOutage。
6. 将三份证据归档到 docs/verification/C-foundation/；原始文件不改写。

## 构建与基础测试

证据为 verify-C.log，结束时间 2026-11-02T11:09:34+08:00。

| 检查 | 实际结果 |
| --- | --- |
| 前端依赖 | added 35 packages。 |
| 前端生产构建 | Vite 8.3.5，11 modules transformed，built in 144ms。144ms 是构建耗时，不是页面响应时间。 |
| 后端 MVC | Tests run: 3, Failures: 0, Errors: 0, Skipped: 0。明细与汇总不是六项。 |
| Maven | BUILD SUCCESS，Total time 02:19 min，非业务响应时间。 |

核对基线 SystemControllerTest.java，三项分别为模拟数据库健康 UP/DOWN、未认证路径返回 401、模拟认证用户缺少 CSRF 的写请求返回 403。数据库健康被 mock，不能替代真实连接或登录验收。日志有部分符号乱码/颜色转义，原样保留，关键结果可辨认。

## 真实联调

证据为 local-dev-C.log 与 local-runtime-checks.json。时间 2026-11-02T11:50:53+08:00；JSON 八项 passed=true，databaseOutageExercised=false。

| 检查 | 观察与结论范围 |
| --- | --- |
| real-mysql-version-and-loopback-binding | 8.4.13 / 3307 / 127.0.0.1。 |
| flyway-v1-success-record | 1，迁移基线记录符合检查。 |
| database-reachable-with-project-account | 返回 flyway_schema_history，项目账号可读迁移历史。 |
| project-account-cannot-read-system-account-table | 系统账号表读取被拒绝，不推导全部最小权限已验证。 |
| backend-database-health | HTTP 200，后端真实数据库健康检查通过。 |
| frontend-document-served | HTTP 200，前端可访问。 |
| frontend-proxy-to-real-backend-and-mysql | HTTP 200，代理链路通过。 |
| business-endpoint-rejects-unauthenticated-through-proxy | HTTP 401，未认证请求被拒绝，不证明业务或登录已实现。 |

V1 仅为连接基线，不代表用户、活动、报名表已建立。JSON 是结构化检查汇总，未包含全部底层 SQL/HTTP 明细，结论限于现有记录。

## 问题和后续

- README 复现需要先准备 PowerShell 7、MySQL 8.4；本次包含额外环境指导，宜将必要步骤反馈 B。
- 后续日志建议使用绝对路径，避免 verify-C.log 出现在 frontend 子目录；本次未确定根因或修改脚本。
- 联调脚本固定输出 docs/verification/local-runtime-checks.json，复现 worktree 中该文件被本次结果更新；C 副本已独立保存。正式提交前应单独处理原文件，不能覆盖 B 历史报告。
- 未验证停库恢复、完整停启、真实登录、全量角色/资源权限、业务表及业务流程、报名并发与回滚、候补和导出、P95、三分钟任务、实验 A。
- 报告与证据待 C 审核并交团队评审；不据此自动批准整个 PR、将故事标 done 或认定全部 NFR 通过。

## 文件完整性索引

三份文件位于项目 docs/verification/C-foundation/。下列 SHA256 在报告生成时计算，用于后续核对文件内容，不证明业务正确。

| 文件 | 字节数 | SHA256 |
| --- | --- | --- |
| verify-C.log | 367919 | 82ae99ac59c860ad32ef5c895fd85093976d0e4124f551d8fb82fdd000262aca |
| local-dev-C.log | 457 | 1decf5ec7dee722b20b479c4ce76aefa011979bd7575303705b2f901b783e137 |
| local-runtime-checks.json | 1243 | 5fb5903b737eaa5ec017475bd2074341f619adc4214154a4ee1fc622a3baad84 |

本报告由 AI 根据已保存三份证据、C 的实际操作截图和固定基线辅助整理。生成报告时未重新运行测试，未修改代码、提交、推送或合并。不替代课程最终 retrospective.md。
