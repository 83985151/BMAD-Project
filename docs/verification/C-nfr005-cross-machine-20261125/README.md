# NFR-005 最终版 README 跨机独立复现记录

状态：排错后通过，README 待修订复验。记录人：C。目的：验证另一台电脑能按固定交付版本的 README 完成安装、初始化、启动、账号准备和测试。

## 基线与环境

| 字段 | 实际记录 |
| --- | --- |
| B 确认的本次复现提交／README 固定链接 | `c73d1ce57b3b43a7f4f622a384070ae91d7b29b9`（PR #85 合并提交），[该提交的 README](https://github.com/83985151/BMAD-Project/blob/c73d1ce57b3b43a7f4f622a384070ae91d7b29b9/README.md) |
| 设备与计划时段 | B 已落实另一台电脑。按 C 更新的计划，复现时段改为 2026-11-25 15:00–18:00（北京时间）。机器代号及实际开始、结束时间在执行时填写。 |
| 机器代号／操作系统版本／执行人／日期与时区 | 另一台电脑，机器代号待补。Windows 10 x64，C 执行，2026-11-25 北京时间。 |
| PowerShell／JDK／Maven／Node／npm／MySQL 实际版本 | PowerShell 7.6.10，Oracle JDK 17，Maven 3.9.9，Node 24.18.0，npm 11.16.0，MySQL 8.4.13。 |
| 新工作目录／项目独立实例／占用端口检查 | F:\BMAD-NFR005。启动日志报告 MySQL 3307、API 8080、前端 5173 就绪。 |
| 日志目录／人工协助或文档外操作 | npm 缓存及日志在 F:\BMAD-NFR005-npm-cache。克隆及依赖安装按下表记录代理排错。 |

## 执行表

下列命令摘自准备时核对的 README。正式执行时以固定交付提交上的 README 为准，填写实际命令、退出码、结果和证据。如果需要口头指导才能继续，记录原卡点及后续辅助步骤。

| 步骤 | README 命令或动作 | 预期结果 | 实际结果／退出码／证据 |
| --- | --- | --- | --- |
| 1. 固定版本及确认环境 | 克隆并检出指定提交，用 `git rev-parse HEAD` 和 `git status --short` 核对。 | HEAD 匹配，工作树干净。 | PASS。首次克隆报 HTTP/2 framing error。经 Clash 7890 和 HTTP/1.1 重试成功。仓库复制到 F 盘后再次确认完整 SHA 匹配、工作树干净。 |
| 2. 前端依赖 | 在 `frontend` 运行 `npm.cmd ci`，缓存设在 F 盘。 | 安装成功。 | 首次退出 1，镜像 CDN 报 EIDLETIMEOUT。使用同一缓存，追加 `--prefer-offline --https-proxy http://127.0.0.1:7890 --no-progress` 后退出 0，7 秒安装 165 个包。保留 esbuild postinstall 警告。 |
| 3. 数据库初始化和应用启动 | `./scripts/Start-Dev.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4'`。 | 独立 MySQL 和前后端就绪。 | PASS。MySQL 8.4.13 在 3307 就绪，后端打包 BUILD SUCCESS，启动日志报告 API 8080、前端 5173 就绪。打包于 15:48:20 完成，测试跳过。Flyway 具体迁移结果待从日志或运行态检查补录。 |
| 4. 准备账号与登录 | `./scripts/Initialize-DevAccounts.ps1`，随后依次登录三类角色。 | 三类账号均登录并进入对应角色页面。 | PASS。初始化输出确认三类账号准备成功。C 手工确认 `dev_student`、`dev_manager`、`dev_admin` 均登录成功并进入对应角色页面。 |
| 5. 构建及测试 | `./scripts/verify.ps1`。 | 构建和测试结果可追溯。 | 首次失败。环境恢复专项报告 54 项通过，并出现清理或恢复失败警告，具体原因待查。开发环境运行期间，脚本内部 `npm ci` 删除 Rolldown 原生模块时返回 EPERM，脚本在第 15 行抛出 `npm ci failed`。文件占用是待核实的可能原因。前端测试、构建和后端测试均未到达。npm 日志：D:\npm-cache\_logs\2026-11-25T07_54_34_607Z-debug-0.log。 |
| 6. 运行态检查 | `./scripts/Start-Dev.ps1 -SkipBuild` 重启后执行 `./scripts/Test-LocalDev.ps1`。 | 数据库、HTTP 和前端代理检查结果可追溯。 | PASS，8 项。确认真实 MySQL 版本与回环绑定、Flyway V1 成功记录、项目账号可连接且不能读系统账号表、后端数据库健康、前端文档、前端代理到真实后端和数据库、匿名业务请求经代理被拒绝。证据由脚本保存至异机 `F:\BMAD-NFR005\docs\verification\local-runtime-checks.json`，共享副本见 [运行态 JSON](local-runtime-checks.json)。 |
| 7. 停止本次环境 | `./scripts/Stop-Dev.ps1`，查询 3307、8080、5173 的监听。 | 本次启动进程退出，项目数据和本机凭据保留。 | 首次停止通过，作为 EPERM 后的排错步骤。脚本确认前端、后端及独立 MySQL 已停止，保留数据和凭据。监听查询无输出。运行态检查后再次停止。脚本确认前端、后端和 MySQL 正常停止，3307、8080、5173 均无监听，数据和凭据保留。 |

只在本项目独立目录和数据库上执行。普通运行态检查与 README 的可选停库恢复检查分别记账。共享报告及日志须脱敏，排除账号密码、数据库连接凭据、Cookie、Session、CSRF 和令牌原值。

## README 卡点与复验

| 步骤／小节 | 原命令与脱敏报错 | 是否需要文档外操作 | 交给 B 的修订建议 | 修订提交／复验结果 |
| --- | --- | --- | --- | --- |
| 待填写 | | | | |

## 结论与归档

- 验证重试：停止前端、后端和独立 MySQL 后，在子 PowerShell 中为 npm 指定 F 盘缓存、优先离线、Clash HTTPS 代理和关闭进度显示，再运行 `./scripts/verify.ps1`。2026-11-25 15:57:18（北京时间）结束，退出码 0。环境恢复检查 54 项通过，npm 安装 165 个包，前端 33 个文件共 403 项通过，前端构建成功。后端报告 546 项，其中 248 项执行通过、298 项跳过，0 失败、0 错误，BUILD SUCCESS。保留首次 EPERM 记录。
- 复现结论：排错后通过，README 待修订复验。已完成版本检出、依赖安装、启动及三类登录，构建与测试重试通过，重启后的 8 项运行态检查通过。最终停机和端口释放已核实。首次克隆、npm 下载及服务运行期间执行 verify.ps1 遇到卡点，需辅助排错后完成。
- 原始证据入口：C 提供的异机终端输出和三类角色登录确认。运行态 JSON 已生成于异机，已随本报告归档。基础探针、自动化测试及三类登录分别记录。
- 回填 NFR 总表：填写复现报告链接、固定提交、结果及仍待解决的卡点。
