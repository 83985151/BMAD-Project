# 社团活动报名与名额管理系统 · 基础工程

本地工作分支为 `feat/B-project-foundation`，尚未提交或推送。包含 Vue 工程检查页、Spring Boot 健康接口与安全边界、真实 MySQL/Flyway 联调、21个故事和实现规则。登录、活动和报名业务尚未实现，故事1.1尚未完成。

## 环境

Windows 本地脚本使用 PowerShell 7、Java 17、Maven≥3.6.3、Node ^20.19.0 或≥22.12.0、MySQL 8.4。实际验证版本为 Java17.0.18、Maven3.9.2、Node24.18.0、MySQL8.4.13。前端与后端依赖以 manifest 和锁文件为准。

## 本机一键启动（项目独立数据库）

在项目根目录的 PowerShell 7 中执行：

```powershell
# 首次安装前端依赖
Push-Location frontend
npm.cmd ci
Pop-Location
# 首次：从 MySQL 官方下载并解压 8.4 Windows ZIP，然后传解压目录
./scripts/Start-Dev.ps1 -MySqlHome '你的MySQL解压目录'
# 此后：脚本读取本机配置并打包后端
./scripts/Start-Dev.ps1
# 后端代码未变且已有 JAR 时可跳过打包
./scripts/Start-Dev.ps1 -SkipBuild
# 完整停止本项目进程，保留数据和凭据
./scripts/Stop-Dev.ps1
```

打开 http://127.0.0.1:5173 。API 在127.0.0.1:8080；独立数据库在127.0.0.1:3307。仅绑定本机，不注册系统服务，不操作原有 MySQL 数据目录。脚本遇到其他程序占用端口会退出，不会强行结束对方进程。启动前修改后端代码时应先停止再重新打包启动，避免沿用旧进程。

MySQL ZIP 取自 [MySQL 官方下载页](https://dev.mysql.com/downloads/mysql/8.4.html)。本机当前解压位置见 `docs/database-integration-report.md`；不要移动仍被本地配置引用的运行目录。其他组员各自下载解压，不需要复制本机路径。

`.local/` 已被 Git 忽略，存放项目数据、日志、PID与本机配置。首次生成随机数据库口令，以 Windows 当前用户加密保存；启动时只传入子进程环境，真实口令不写入仓库。加密凭据不能跨用户/电脑复用，组员应各自初始化独立实例。不要删除 `.local/mysql/data` 或自行重置已有数据；脚本遇到已有数据但缺少凭据会停止。

脚本直接使用实际 JDK 下的 java.exe，准确记录后端PID；为该 Java 进程单独设置项目临时目录，兼容本机 Windows 临时路径问题。不会更改全局 Java 设置。

## 已有 MySQL 的手动启动方式

可另用 `database/bootstrap.example.sql` 创建数据库与开发账号。只在本机替换示例密码，不上传真实密码。在后端终端设置：

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/club_events?serverTimezone=Asia/Shanghai'
$env:DB_USERNAME = 'club_dev'
$localDbSecret = Read-Host '输入本机开发数据库密码' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $localDbSecret).Password
cd backend
mvn.cmd -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml spring-boot:run
```

另开前端终端运行 `npm.cmd ci`、`npm.cmd run dev`。手动方式默认3306，与项目脚本的独立3307实例分开。Spring不会自动读取 `.env`。遇到本机 Java 临时路径错误时优先使用上方已验证的脚本方式。

Flyway 启动时执行迁移；当前 V1 仅检查连接，不提前创建领域表。已执行的迁移不得回写。当前实际数据库只含 Flyway 历史表，用户/活动/报名表按对应故事新增。

## 检查与证据

```powershell
# 构建与3项MVC测试：使用项目Maven配置，不修改全局镜像
./scripts/verify.ps1
# 已启动环境的真实数据库、HTTP及前端代理检查
./scripts/Test-LocalDev.ps1
# 加测数据库停止时503、重启恢复200、迁移记录保持唯一
# 会暂时停止并恢复本项目独立数据库；请避开正在操作数据的开发时段
./scripts/Test-LocalDev.ps1 -ExerciseDatabaseOutage
```

已通过前端生产构建、3项MVC测试、真实MySQL/Flyway/前端代理11项检查，以及完整停启复测。MVC测试中的数据库健康服务为模拟；真实运行证据独立保存在 `docs/verification/local-runtime-checks.json`。这些检查不替代登录、事务、并发、候补或NFR验收，三台组员电脑也尚未独立复现。详情见 `docs/database-integration-report.md`。

本机全局阿里云镜像超时，Maven命令同时指定 `-gs` 与 `-s` 为项目 `tools/maven-central-settings.xml`。不更改全局设置；个人带凭据的配置不得提交。启动脚本可传 `-MavenRepository` 指定本机缓存目录。

## 接续工作

A 接续故事1.1/1.2的账号、登录、CSRF令牌和会话；B 维护故事依赖及冲刺状态并评审A的代码；C 独立复现工程并评审B的修改。当前没有演示登录账号。Excel库、剩余业务口径及NFR测试条件按规划文件继续落实，不将草稿或未测试的故事标完成。

规划位于 `_bmad-output/planning-artifacts/club-event-registration/`；实现约定见 `project-context.md`；代理规则见 `AGENTS.md`；协作约定见 `GIT_WORKFLOW.md`。保留仓库既有BMAD安装及三份需求原文。按任务分支与交叉评审流程提交，明确选择文件，不使用 `git add .`。

AI使用：本轮由Codex协助规划、工程及运行检查；三位成员的实际工具、模型和用途由各人如实补充。
