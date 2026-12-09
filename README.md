# 社团活动报名与名额管理系统

系统支持学生浏览活动、报名、候补和取消，支持社团负责人管理活动、名额和报名名单，也支持管理员审核活动、处置异常报名并查询审计记录。项目使用 Vue、Spring Boot、MySQL 和 Flyway。按[本机一键启动](#本机一键启动项目独立数据库)运行，按[本机开发账号](#本机开发账号)准备演示账号。

## 课程交付与评阅入口

| 核对事项 | 证据 |
| --- | --- |
| 启动与演示 | [本机一键启动](#本机一键启动项目独立数据库) · [本机开发账号](#本机开发账号) · [演示录屏](docs/demo/club-system-2026-12-02.mp4) |
| 需求追溯与进度 | [FR → ADR → Story → 测试](docs/handoff/C-fr-traceability-20261130.md)（并发报名、完整 Excel 导出） · [Sprint 状态](_bmad-output/implementation-artifacts/sprint-status.yaml) |
| 测试与版本范围 | [六项 NFR 证据入口](docs/verification/B-final-acceptance-audit-20261125/remaining-work.md#六项nfr的已有入口与边界) · [交付版 V12 回归](docs/verification/B-final-v12-regression-20261204.md) |
| 人机决策与协作 | [决策案例速查](decision-log.md#重点案例速查独立的-ai-输出修订与否决) · [AI 使用说明](#ai-使用说明) · [原始会话和评审证据](docs/ai/decision-session-evidence.md) |
| 实验 A 与项目复盘 | [项目整体度量](retrospective.md#项目整体度量2026-12-09-结项补充) · [实验 A 对课件三问的回答](retrospective.md#实验-a-对课件三问的回答) |

## 演示录屏与本次界面更新

- [观看系统操作录屏](docs/demo/club-system-2026-12-09.mp4)（2026-12-09，同一录屏的压缩 MP4，使用 Git LFS 保存；克隆后运行 `git lfs pull` 获取视频）。录屏展示的是录制时的本机数据与页面，不替代自动化测试结果。
- 学生“浏览活动”“我的报名”、社团负责人“我的活动”及管理员活动审核改为列表入口，按“查看”等按钮进入详情或操作页面；报名状态、活动名称与社团名称直接显示，时间统一为 `YYYY/MM/DD HH:mm`。
- 活动创建新增报名开始时间，报名在开始前不可提交，到达截止时间后关闭；管理员可从全局活动列表进入下架表单，公开原因和取消影响在提交前展示。

## 交付状态（2026-12-01）

- **功能验收**。21 个 Story 已在[冲刺状态](_bmad-output/implementation-artifacts/sprint-status.yaml)登记为 `done`。已验收功能的需求对应关系见[功能追踪交接](docs/handoff/C-fr-traceability-20261130.md)。按冲刺文件定义，Epic 1、3、4 已满足各自全部 Story 完成的条件（4/4、6/6、3/3），A、C 已确认同步为 `done`（2026-12-01，由 B 转录）。各项验收范围及 `NOT_RUN`、`PARTIAL` 验证记录继续保留。
- **运行验证**。C 已在固定版本上完成独立 Windows 跨机复现。NFR-005 的 README 修订步骤定向复验已登记 `PASS`，版本和验证范围见[复验登记](docs/verification/B-nfr005-recheck-registration.json)。原有 `NOT_RUN`、`PARTIAL` 和条件跳过按各自证据保留。#109 合并后的前后端回归、V12 迁移和报名时间边界见[交付版回归记录](docs/verification/B-final-v12-regression-20261204.md)。
- **实验 A**。X/Y 两组均完成执行，首次验收均为 9/10，最终均为 10/10。X/Y 分别有 2/1 轮返工和 3/2 次人工干预。两组正式完成耗时均为「未登记」。评分原件、候选绑定、干预和观察计时的核对材料见[实验汇总 #100](https://github.com/83985151/BMAD-Project/pull/100)及[定稿核对包 #103](https://github.com/83985151/BMAD-Project/pull/103)。
- **交付材料**。[项目复盘](retrospective.md)和[决策记录](decision-log.md)均已入库。A 已录制演示，入口见上方「演示录屏与本次界面更新」。B 已提供[演示交接](docs/handoff/B-technical-closeout-20261125/demo-handoff.md)。
- **Q-05 工时与容量**。现有台账记录了故事归属和评审关系，实际工时和成员可用容量仍缺可追溯记录。A、C 已确认 Q-05 保持 `open`，待补充证据后用于工时核算与容量复盘。本次交付和结项可以继续（2026-12-01，由 B 转录），见[工作量台账](docs/verification/B-final-acceptance-audit-20261125/q05-workload-ledger.md)。

## 从这里找文件

| 你想查看什么 | 唯一维护位置 |
| --- | --- |
| 产品简报、需求与架构 | [_bmad-output/planning-artifacts/club-event-registration/](_bmad-output/planning-artifacts/club-event-registration/) 下的product-brief.md、prd.md、architecture.md |
| 史诗 | [epics.md](_bmad-output/planning-artifacts/club-event-registration/epics.md) |
| 21个故事 | [stories/](_bmad-output/planning-artifacts/club-event-registration/stories/) |
| 项目实现规则 | [project-context.md](project-context.md) |
| 两个冲刺安排及阻塞项处理 | [sprint-plan.md](_bmad-output/planning-artifacts/club-event-registration/sprint-plan.md) |
| 当前故事进度 | [sprint-status.yaml](_bmad-output/implementation-artifacts/sprint-status.yaml) |
| 已确认业务规则 | [confirmed-business-rules.md](_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md) |
| 准备情况及尚未解决的问题 | [implementation-readiness.md](_bmad-output/planning-artifacts/club-event-registration/implementation-readiness.md) |
| Git提交、PR与评审约定 | [GIT_WORKFLOW.md](GIT_WORKFLOW.md) |
| 测试证据、历史报告与上传范围 | [docs/README.md](docs/README.md) |
| 团队分工 | [分工说明](_bmad-output/planning-artifacts/club-event-registration/分工.md) |
| 项目关键决策与 AI 辅助方案审查 | [decision-log.md](decision-log.md) |
| AI 使用声明、关键会话与决策证据 | [AI 使用说明](#ai-使用说明)、[过程证据](docs/ai/decision-session-evidence.md) |
| 项目复盘、实验 A 结论及改进事项 | [retrospective.md](retrospective.md) |

```text
BMAD-Project/
├─ README.md                 项目入口、启动与文档导航
├─ decision-log.md           课程决策日志：关键取舍、AI建议审查与证据索引
├─ retrospective.md         项目复盘、实验 A 结论及改进事项
├─ project-context.md        课程要求的实现规则
├─ GIT_WORKFLOW.md           团队协作约定
├─ AGENTS.md                 AI使用的精简项目规则
├─ _bmad-output/             项目规划和进度，不是可以全部忽略的临时文件
│  ├─ planning-artifacts/club-event-registration/
│  │  ├─ product-brief.md、prd.md、architecture.md
│  │  ├─ epics.md、stories/
│  │  ├─ confirmed-business-rules.md、分工.md
│  │  └─ sprint-plan.md、implementation-readiness.md、epics-validation.md
│  └─ implementation-artifacts/sprint-status.yaml
├─ frontend/                 Vue源码与依赖声明
├─ backend/                  Java源码、测试与Flyway迁移
├─ database/                 建库/开发账号初始化示例
├─ scripts/                  启动、停止和验证脚本
├─ tools/                    项目级Maven配置
├─ docs/                     reviews审阅、verification证据、archive历史归档
├─ _bmad/、.agents/          仓库已有BMAD配置与技能，日常无需逐个阅读
└─ .local/                   仅本机数据/凭据/日志，Git已忽略
```

课程核心文件、运行工程和辅助报告的上传范围见 [文档分类](docs/README.md#哪些是必需哪些只是辅助)；历史准备/接入报告已集中到 `docs/archive/`，日常无需阅读。

根目录中的课程入口文件与BMAD生成目录各保留一份，不再复制第二套史诗、故事或冲刺状态到根目录。`decision-log.md` 已作为课程决策日志建立，整理了18条项目关键决策，覆盖架构、业务规则、接口、测试和团队协作，并链接到对应ADR、Story、PR及验证材料。AI参与过程依据现有ADR作回顾性概括，不是逐字对话；正式提交时应将真实AI对话记录与对应决策编号关联，不能用回顾性文字替代原始证据。复盘依据实际执行和验收记录，见 [retrospective.md](retrospective.md)。

## 环境

Windows 本地脚本使用 PowerShell 7、Java 17、Maven≥3.6.3、Node ^20.19.0 或≥22.12.0、MySQL 8.4。实际验证版本为 Java17.0.18、Maven3.9.2、Node24.18.0、MySQL8.4.13。前端与后端依赖以 manifest 和锁文件为准。

## Git 与 npm 下载排错（按需使用）

仅在遇到 HTTP/2 framing error、连接重置或 npm `EIDLETIMEOUT` 时使用。先确认本机已获授权的代理确实运行，并输入该机实际地址；不照抄其他电脑端口、不在地址中放凭据，不关闭 TLS 校验，不修改全局 Git/npm 配置。

```powershell
# 从目标父目录执行；选择全新且未占用的克隆目录，失败目录保留排查，不覆盖
$cloneTarget = Read-Host '输入未占用的克隆目录名或绝对路径'
if (Test-Path -LiteralPath $cloneTarget) { throw '目标已存在，请选择其他目录；不要覆盖失败现场' }
$taskProxy = Read-Host '输入本机已获授权的代理地址（如 http://127.0.0.1:实际端口）'
git -c http.version=HTTP/1.1 -c "http.proxy=$taskProxy" clone https://github.com/83985151/BMAD-Project.git $cloneTarget
if ($LASTEXITCODE -ne 0) { throw '克隆失败，保留错误记录，不继续后续步骤' }
Set-Location -LiteralPath $cloneTarget
# 跨机复现仍须检出交接指定的完整 SHA，并核对 HEAD 与工作树
```

npm 下载超时后，可在仓库根目录使用同一个缓存重试。已有缓存时输入原缓存绝对路径；首次可用 `.local/npm-cache` 的绝对路径。保留锁文件，不切换 registry、不删除缓存来掩盖原错误：

```powershell
# 开发服务器正在运行时先按“检查与证据”停止它，再安装依赖
$taskProxy = Read-Host '输入本机已获授权的代理地址'
$taskNpmCache = Read-Host '输入本机 npm 缓存绝对路径（重试沿用原缓存）'
if (-not [System.IO.Path]::IsPathFullyQualified($taskNpmCache)) { throw '缓存需要绝对路径' }
Push-Location frontend
try {
  npm.cmd ci --cache $taskNpmCache --prefer-offline --https-proxy $taskProxy --no-progress
  if ($LASTEXITCODE -ne 0) { throw 'npm ci 失败，请保留脱敏错误和退出码' }
} finally { Pop-Location }
```

`--prefer-offline` 优先使用缓存，缺少的包仍需网络。参数只作用于该次命令，保持 npm 的锁文件完整性检查与 TLS 校验。配置依据：[Git 命令级配置](https://git-scm.com/docs/git)、[npm 配置](https://docs.npmjs.com/cli/v11/using-npm/config/)。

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
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/club_events?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
$env:DB_USERNAME = 'club_dev'
$localDbSecret = Read-Host '输入本机开发数据库密码' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $localDbSecret).Password
cd backend
mvn.cmd -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml spring-boot:run
```

另开前端终端运行 `npm.cmd ci`、`npm.cmd run dev`。手动方式默认3306，与项目脚本的独立3307实例分开。Spring不会自动读取 `.env`。遇到本机 Java 临时路径错误时优先使用上方已验证的脚本方式。

Flyway 启动时执行迁移。V1 保持原连接基线不变；V2 新建 app_role、app_user 并插入三个角色，不插默认用户或密码。已有开发库在运行本分支应用/初始化工具时才升级，不能把隔离测试执行结果当作每台电脑都已迁移。活动、社团和报名结构仍按后续故事增加，已执行的迁移不得回写。

## 本机开发账号

先按上方说明准备并启动项目独立 MySQL，再在项目根目录执行：

```powershell
# 默认隐藏输入三类开发密码；已有本机加密凭据则复用
./scripts/Initialize-DevAccounts.ps1
# 或生成随机密码，仅存本机 Windows 用户加密副本，不打印密码
./scripts/Initialize-DevAccounts.ps1 -GeneratePasswords
```

工具打包后端，通过独立 CLI 执行迁移并准备 dev_student（STUDENT）、dev_manager（CLUB_MANAGER）、dev_admin（ADMIN）。账号表只保存 BCrypt 摘要；本机凭据位于 Git 忽略的 `.local/credentials/dev-accounts/default/`，不要复制到其他电脑或提交。开发用户名是公开说明，密码没有统一默认值；密码读取/测试注入方法见 [接入说明](docs/login-database-contract.md)。

重复执行不会改已有ID、摘要、角色或状态；发现密码/角色冲突或账号停用就失败，不自动重置。已有MySQL的手动方式须成套提供 DB_URL、DB_USERNAME、DB_PASSWORD；不会从仓库读取明文密码。

## Story 1.1 登录接口

统一登录入口使用以下接口，身份和角色均由数据库认证结果决定，前端提交的角色字段不会生效：

| 接口 | 功能 |
| --- | --- |
| `GET /api/auth/csrf` | 获取 CSRF Token |
| `POST /api/auth/login` | JSON 登录，建立服务端 Session |
| `GET /api/auth/me` | 获取当前登录身份和数据库角色 |
| `POST /api/auth/logout` | 失效当前 Session |

Session Cookie 保持 HttpOnly；写操作要求 `X-CSRF-TOKEN`。登录页位于 `frontend/src/App.vue`，认证实现位于 `backend/src/main/java/cn/edu/club/security/`。

## Story 1.2 身份与权限基础设施

- 数据库认证 Principal 保留 `userId`、用户名、正式角色和账号状态；`GET /api/auth/me` 的 `userId` 以字符串输出且不包含密码摘要。
- 正式角色仅为 `STUDENT`、`CLUB_MANAGER`、`ADMIN`，后端通过统一授权组件执行单角色、多角色、本人资源和社团资源归属检查。
- 未登录返回 `401/AUTH_REQUIRED`，角色不足返回 `403/ACCESS_DENIED`，对象不存在或不属于当前身份返回 `404/RESOURCE_NOT_FOUND`。
- Story 1.3 已提供社团归属表及按userId实时查询；统一范围校验消费服务端数据库查询，不能信任客户端传入的身份或 currentClubId。


## Story 1.4 管理员账号状态管理（PR #18，已合并）

Story 1.4 的实现已通过 [PR #18](https://github.com/83985151/BMAD-Project/pull/18) 合并到 main（2026-11-10，merge commit `d5cef34433deb34f61e0c7a88986976c1a495355`）。源分支为 `feat/A-story-1.4-account-status`；B 已完成最终 APPROVED 评审。该 PR 包含：

- `GET /api/admin/accounts`：仅 ADMIN 可查询三类账号，返回 userId、username、role 和 accountStatus，不返回密码或密码摘要。
- `PATCH /api/admin/accounts/{userId}/status`：仅允许将账号状态设置为 `ACTIVE` 或 `DISABLED`；相同状态按幂等 no-op 处理。
- 管理员保护：禁止管理员停用自己或停用最后一名 ACTIVE ADMIN。
- 会话撤销：停用事务提交后，通过进程内 Spring Security `SessionRegistry` 使目标账号已登记 Session 过期；重新启用不恢复旧 Session。
- 前端：ADMIN 可查看和维护账号状态；STUDENT、CLUB_MANAGER 不显示管理操作。

PR #18 已完成 B 的 APPROVED 评审、必要修复和合并；Story 1.4 已在 `sprint-status.yaml` 标记为 done。以上内容记录本故事已交付的实现范围，不代表整个项目的 NFR 验收已经完成。

```powershell
# 在全新隔离库验证 V1→V2、账号约束、BCrypt、幂等/回滚以及打包CLI
./scripts/Test-AccountDatabase.ps1 -MySqlHome '你的MySQL8.4程序目录'
```

## 检查与证据

`verify.ps1` 会执行 `npm ci`（重新安装前端依赖）、前端测试/构建和后端测试。Windows 上正在运行的 Vite 或其他本项目进程可能占用 Rolldown 原生模块，导致 `EPERM`。先停止本项目开发环境；手动启动的本项目进程应在原终端正常退出。不要强杀其他项目进程，也不要删除 `.local` 数据、凭据或证据。

```powershell
# 先停止本项目的前端、后端、独立 MySQL，保留数据和凭据
./scripts/Stop-Dev.ps1
if (-not $?) { throw '停止失败，请先核实本项目进程，不继续安装依赖' }
# 前端测试/构建与后端测试：使用项目Maven配置，不修改全局镜像
./scripts/verify.ps1
if (-not $?) { throw 'verify失败，保留日志并处理后再继续' }
# verify成功后重新启动；该步骤打包后端，避免沿用旧JAR
./scripts/Start-Dev.ps1
# 环境就绪后检查真实数据库、HTTP及前端代理
./scripts/Test-LocalDev.ps1
# 检查结束停止本次环境，保留日志、数据及凭据
./scripts/Stop-Dev.ps1
```

可选：仅在明确需要验证数据库中断恢复、且没有其他人操作本项目独立实例时，单独执行下面的代码块。它会临时停止并恢复数据库，不属于上面的默认运行态检查，也不是NFR-005复验的默认步骤。默认流程已停止环境，因此此处先重新启动，检查后再停止；结果单独记录。

```powershell
./scripts/Start-Dev.ps1
if (-not $?) { throw '启动失败，不执行停库恢复检查' }
try {
  # 验证停库时503、重启恢复200及迁移记录保持唯一
  ./scripts/Test-LocalDev.ps1 -ExerciseDatabaseOutage
} finally {
  ./scripts/Stop-Dev.ps1
}
```

如果 `verify.ps1` 内部的 `npm ci` 仍需要代理/原缓存，可在仓库根目录启动一次独立 PowerShell 执行下列命令。配置仅存在于该子进程，结束后不影响父终端或全局设置；先完成上面的停止步骤：

```powershell
pwsh -NoProfile -Command {
  $ErrorActionPreference = 'Stop'
  $env:npm_config_https_proxy = Read-Host '输入本机已获授权的代理地址'
  $env:npm_config_cache = Read-Host '输入本机 npm 原缓存绝对路径'
  if (-not [System.IO.Path]::IsPathFullyQualified($env:npm_config_cache)) { throw '缓存需要绝对路径' }
  $env:npm_config_prefer_offline = 'true'
  $env:npm_config_progress = 'false'
  ./scripts/verify.ps1
}
if ($LASTEXITCODE -ne 0) { throw 'verify失败，请归档脱敏输出，不登记通过' }
```

若停止后仍有 `EPERM`，保留日志并核实具体文件及所属进程，不据此断言一定是 Vite 占用。环境恢复/清理警告与通过数量分别记录；后端条件跳过不算 MySQL 专项通过。

Story 1.1 已在本机完成 84 个后端测试（含 9 个真实 MySQL 隔离测试），全部通过；前端生产构建成功，真实环境已验证 MySQL 8.4.13、后端 8080、前端 5173、CSRF、登录、Session 和退出。原始测试结果与运行环境记录见 `docs/verification/A-login-test-results.md`。这些检查不替代后续权限故事、报名并发或NFR验收，三台组员电脑也尚未独立复现。详情见 `docs/database-integration-report.md`。

本机全局阿里云镜像超时，Maven命令同时指定 `-gs` 与 `-s` 为项目 `tools/maven-central-settings.xml`。不更改全局设置；个人带凭据的配置不得提交。启动脚本可传 `-MavenRepository` 指定本机缓存目录。

## Story 3.4 功能签收与跨机复现

A 已在 [#85](https://github.com/83985151/BMAD-Project/pull/85) 签收 AC1–AC6。Story 3.4 已随 [#102](https://github.com/83985151/BMAD-Project/pull/102) 在签收范围内关闭，AC3 沿用 #82，SHRINK 限于锁内占额下限拒绝。原有浏览器、压力等 `NOT_RUN`、`PARTIAL` 范围见[功能验收记录](docs/verification/B-story34-functional-signoff.json)。

C 在 [#90](https://github.com/83985151/BMAD-Project/pull/90) 对固定版本 `c73d1ce57b3b43a7f4f622a384070ae91d7b29b9` 独立跨机复现，排错后完成启动、三类账号登录、验证脚本和 8 项运行态检查。随后 README 修订步骤的定向复验随 [#96](https://github.com/83985151/BMAD-Project/pull/96) 登记为 `PASS`。两次记录保留原始失败、环境恢复警告、后端 298 项条件跳过和可选数据库中断恢复 `NOT_RUN`。版本范围与证据清单见[复验登记](docs/verification/B-nfr005-recheck-registration.json)。

## AI 使用说明

本项目使用 OpenAI Codex 辅助需求分析、工程开发、代码审查、测试与文档维护。AI 是辅助工具，A、B、C 对各自负责的业务决策、代码质量、测试结果及正式验收承担责任。

| 成员/场景 | 工具及主要用途 | 模型与推理设置 |
| --- | --- | --- |
| A | Codex：需求与架构、开发、PR 差异审查、Story/AC 与测试证据追溯、README、技术文档和复盘 | 日常历史模型版本、推理模式及参数待核实 |
| B | Codex：规划、工程实现、数据库及运行检查、文档维护；实验 A 正式操作 | 日常历史模型版本待核实 |
| C | Codex 桌面代理：证据追溯、定向测试脚本与结果分析、验收材料及 PR 复核 | 日常历史模型版本及推理设置待核实；[本人确认](https://github.com/83985151/BMAD-Project/pull/104#pullrequestreview-6125131818) |
| 实验 A（X/Y） | Codex CLI 0.163.0：候选实现及定向返工 | 两组均为 `gpt-6.1-terra`，推理设置 `low`；[正式预检原件](docs/verification/B-experiment-a-readiness/experiment-a-20261130-b-002/formal-preflight/record.json) |
| 2026-12-04 结项文档整理 | ChatGPT：读取仓库、汇编声明及证据、辅助提交文档 | GPT-6.2；不代表历史 Codex 会话版本 |

### AI 使用过程及证据

- [A、B、C 关键会话与决策过程](docs/ai/decision-session-evidence.md)：按成员整理需求裁剪、AI 候选纠偏、环境约束及独立验收等案例；区分可核实的 AI 会话原文、PR 评审原件和回顾性摘要。
- [项目决策记录](decision-log.md)：18 条关键决策、ADR 方案比较与团队取舍。案例区分原始会话、PR 评审和回顾性记录。另附 C 的 [#98 实验交付范围修订](docs/ai/pr98-experiment-scope-excerpts.md)与 [#107 交接时机调整](docs/ai/pr107-handoff-decision-excerpts.md)。
- [实验 A 正式记录 #100](https://github.com/83985151/BMAD-Project/pull/100) 与 [定稿复核 #103](https://github.com/83985151/BMAD-Project/pull/103)：保留实际干预、反馈、评分原件索引与候选版本绑定；完整会话按归档说明保存在 B 的隔离环境。X/Y 首轮均 9/10，最终均 10/10，返工 2/1 轮，人工干预 3/2 次；正式完成耗时均未登记。

团队依据需求、真实运行证据及正式评审决定采纳、修改或否决 AI 建议。未执行的验证、未知的历史模型配置和缺失的会话原件如实登记，不用 AI 生成文字替代原始过程证据。

## 历史开发与验证记录

以下各节保留执行当时的版本、证据和边界。当前验收和交付进度见[交付状态](#交付状态2026-12-01)及冲刺状态。

## 冲刺计划与状态维护

项目规则见 [project-context.md](project-context.md)，两个冲刺草案见 [sprint-plan.md](_bmad-output/planning-artifacts/club-event-registration/sprint-plan.md)，实际状态唯一来源见 [sprint-status.yaml](_bmad-output/implementation-artifacts/sprint-status.yaml)，准备检查见 [implementation-readiness.md](_bmad-output/planning-artifacts/club-event-registration/implementation-readiness.md)。本轮初始状态全部backlog，未将规划文件或基础工程计为登录功能完成；B随A/C的真实开发、测试、评审和修复维护证据与状态。

## B 活动锁基础接口

PR #6/#7/#8合并后，B接续提供 `EventRegistrationAccess.lockForRegistration(Long)`、UTC毫秒时钟及V3最小 `club_event` 表；V1/V2保持原样。调用方必须先鉴权，并在同一数据源的非只读 READ_COMMITTED 外层事务中调用，锁持有到提交或回滚。接入、字段、异常和未完成边界见 [活动锁接入说明](docs/event-lock-integration.md)。

```powershell
./scripts/Test-EventLock.ps1 -MySqlHome '本机MySQL8.4程序目录'
```

此命令使用全新隔离数据库验证真实迁移/行锁/回滚，并回归C的判断策略；不重置开发库。普通构建没有显式测试环境时会跳过MySQL测试，不能算数据库通过。正式开发库需运行本分支后端/初始化工具才执行V3；Story 2.1 活动创建功能已通过 PR #20 合并，长期开发库是否已应用 V6 仍需按本机迁移状态核对；完整社团归属、真实报名和完整NFR仍未完成。


## Story 1.3：社团管理（B）

管理员登录后可维护社团、停用社团，按负责人userId分配或解除归属。列表从数据库刷新，BIGINT ID统一以字符串收发。接口为GET/POST `/api/admin/clubs`、PUT `/api/admin/clubs/{clubId}`、POST `/api/admin/clubs/{clubId}/disable`、GET `/api/admin/club-managers`、PUT `/api/admin/club-managers/{userId}/membership`；分配请求为 `{"clubId":"目标ID"}`，解除传 `{"clubId":null}`。写操作沿用Session及CSRF；服务端调用A的统一角色授权，学生和负责人不得维护。

正式角色保持 `STUDENT`、`CLUB_MANAGER`、`ADMIN`，不新增或迁移ORGANIZER。V1–V4不改；C的V4已进入main，本分支V5已核对编号并进入默认迁移链。A的身份/授权提交360531abb85a2d987c065b02ff1a6779b527e512已通过PR13合入main；本分支现已同步包含PR11与PR13的main提交90f3f735f7eca5538bc3bc08650853902b90c003。

V5先拒绝存在旧活动的数据库，防止旧club_id被新社团误领；已有活动库必须先评审真实归属迁移方案，不可删除数据绕过检查。本轮只运行全新隔离测试库，不升级长期开发数据库。普通启动现在会扫描V5，启动前务必确认目标数据库符合迁移条件。失败后MySQL可能保留guard和Flyway失败记录，需核实后处理；测试中的repair仅对新建隔离库使用。

社团名称去除首尾Unicode空白，1–100字符且大小写不敏感全局唯一；简介最多1000字符。停用保留名称、负责人关联、活动与报名，不提供恢复或物理删除。管理员可保持停用名称更新简介。后续业务通过ClubService实时查询归属及事务锁，结合A的范围校验；停用保留负责人读权限，阻止其业务写入及新业务，不代写活动/报名状态。

```powershell
./scripts/Test-ClubManagement.ps1 -MySqlHome '本机MySQL8.4程序目录' -Offline
```

脚本使用随机端口和新目录，关闭本次实例，不操作日常3307数据库；包含V1–V5、名称/归属并发、事务回滚、统一范围授权、迁移后ID/hash/status及正式角色不变的检查。MVC测试验证管理员接口授权、CSRF及字符串ID，不能代替真实登录HTTP证据。验证记录见docs/verification/club-management-storage-checks.json及故事记录。PR15最终55a1d7d已获C正式批准并合并，Story1.3为done；负责人业务HTTP全链路的验证边界继续保留。


真实登录HTTP验证（先按README打包后端，再运行；使用随机端口和独立数据库/凭据组，不改日常数据库）：

```powershell
./scripts/Test-ClubManagementHttp.ps1 -MySqlHome '本机MySQL8.4程序目录'
```

本轮28项HTTP检查通过，包含社团停用后账号、活动、报名及历史保留；证据见 `docs/verification/club-management-http-checks.json`。前端20项交互/身份测试全部通过，生产构建通过。完整活动、报名功能及NFR不在本故事验收范围，C正式评审仍待。


## 负责人创建活动（Story 2.1，已合并）

我（B）增加负责人创建入口及 `POST /api/manager/events`、`GET /api/manager/events` 和
`GET /api/manager/events/{eventId}`。身份沿用真实 Session，写入须带 CSRF；当前社团每次从数据库读取，
未分配返回隐藏资源404，停用社团拒绝创建409但保留读取。管理员仍使用原有社团管理入口。
新活动固定为 `PENDING_REVIEW`、未关闭、无公开取消原因；创建不等于发布。

原版创建请求只接受 `title`、`content`、`location`、`capacity`、`deadline`、`startsAt`。
标题/地点去首尾Unicode空白后为1–100/1–200字符，内容为非空白纯文本1–5000字符；
长度按Unicode码点计数。容量为1–2147483647的JSON整数，不接受数字字符串或小数。
时间须带时区偏移的ISO-8601，保存UTC毫秒；取得负责人/归属/社团锁后读取服务器时间，
统一截断毫秒后要求 `now < deadline < startsAt`。对外ID均为字符串；非法字段400带 `fieldErrors`。
请求夹带身份、社团、目标状态或额外字段会明确拒绝。

页面保留校验失败的输入。网络中断或服务端5xx时提示提交结果未知，禁止自动重放；先检查本社团创建结果，
必要时请管理员核实，勿重复提交同一活动。刷新后可从本社团列表重新取得活动ID并授权读取。
界面只把内容作为文本显示，不执行其中的HTML。

V6仅追加当前故事字段，已有最小活动行的未知字段保留NULL，不补造历史或自动发布。
V1–V5保持不变；PR #15 已先行合并，Story 2.1 随 PR #20 合并到 main。PR #20 未升级长期日常开发数据库，成员本机需按实际迁移状态确认是否已应用 V6。

当前版本通过 V12 为活动增加可空的 `registration_starts_at`，不改动已有活动；旧记录的 NULL 表示沿用发布后即可报名。创建页面新增必填的报名开始时间（北京时间），提交字段为 `registrationStartsAt`（带时区偏移的 ISO-8601）。服务器要求 `registrationStartsAt < deadline < startsAt`，在开始时间前拒绝新增报名，到达开始时间后按原有名额、关闭及截止规则处理。待审核编辑和驳回重提也可修改该字段；旧客户端省略字段时维持旧活动的报名开始设置。学生列表和详情展示报名开始时间与“报名未开始”状态，时间判定以服务器为准。

隔离验证（PowerShell；MySQLHome指向已有MySQL 8.4二进制目录）：

```powershell
./scripts/Test-EventCreation.ps1 -MySqlHome '本机MySQL8.4目录'
mvn.cmd --batch-mode --no-transfer-progress -gs tools/maven-central-settings.xml -s tools/maven-central-settings.xml -f backend/pom.xml package
./scripts/Test-EventCreationHttp.ps1 -MySqlHome '本机MySQL8.4目录'
```

第一个脚本新建独立数据目录/随机凭据测试V1–V6、回滚、实际InnoDB锁等待、归属和停用并发，
只执行活动创建测试组；第二个脚本先按项目Maven配置打包当前源码，再使用新隔离库检查真实Session HTTP，并记录源码、JAR哈希及Git修订。
两者仅停止本脚本创建的进程，脱敏结果在各自忽略目录的summary JSON中。
前端在依赖齐全时运行 `npm test` 和 `npm run build`；锁文件不需改变。
实际结果与已修复的验证问题见 [活动创建验证记录](docs/verification/event-creation-checks.md)。
C 已于 2026-11-10 对最终提交 3ecc88a 提交 APPROVED，PR #20 随后合并到 main。C 最终复核活动创建专项 17/17、环境恢复 26/26 通过；HTTP、前端和完整后端回归未在该次最终复核中重跑，不据此宣称项目级 NFR 全部完成。


### 活动创建评审修复接续

活动表单按北京时间（Asia/Shanghai，UTC+08:00）解释输入和显示结果，与设备时区无关，后端仍保存UTC毫秒。
提交前仅按当前用户在sessionStorage写入pending/unknown标记，不保存表单或任何凭据；刷新或重新进入后，
先重新检查创建结果，绝不重放POST。等待提交超过15秒会中止客户端等待并提示结果未知，不能据此认定服务端未保存。
较早返回的列表/详情不覆盖新选择，归属读取失败清除旧结果；字段错误关联输入并聚焦首个错误。
修复后的针对性验证及与首轮记录的差别见验证文档末尾；完整回归由后续复核单独执行。

## 活动状态与报名接入补充

四个最小状态代码及报名门禁见 [生命周期接入说明](docs/design/event-lifecycle-contract.md)。仅已发布和活动取消可进入现有报名事实识别，其他状态明确拒绝；已发布仍须独立校验关闭、截止、社团状态和前置条件，合法同轮重试沿用既有规则。本补充不代表活动写入口或真实报名集成已实现，不改变数据库。


## PR15 评审修订与验证范围（2026-11-10）

我按C反馈修复两份社团验证脚本：原本不存在的环境变量使用显式NullString删除，原空字符串/已有值分别保留；恢复后逐项比较，失败报错但不输出变量值。清理后端或MySQL发生异常时仍执行恢复。

快速回归不启动数据库：

```powershell
./scripts/Test-ProcessEnvironmentRestore.ps1
```

该三状态专项使用PowerShell7.5及以上（本机7.6.9），覆盖20项，包含两份原脚本真实finally中的进程清理异常。已接入scripts/verify.ps1；旧运行时会明确跳过该专项，不算通过。空字符串环境变量的版本差异见[微软说明](https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.core/about/about_environment_variables?view=powershell-7.5)。

另在同一测试PowerShell进程实际执行两份原脚本的正常和受控失败路径，四条路径分别恢复10/10/4/4个变量，区分null、空串和非空值。隔离MySQL回归141通过、32跳过（已合并PR16带来32项新增通过）；真实Session/CSRF HTTP28项通过。原109通过/32跳过和C独立复现记录不覆盖，新证据追加在docs/verification/club-management-storage-checks.json的pr15ReviewFollowUp。

**证据边界：** 归属变更HTTP用例仅证明管理员在原Session中查询到新归属；负责人原身份对旧/新范围的授权由真实数据库结合A统一授权器测试覆盖。本轮不声称已有负责人活动/报名业务HTTP端到端验证，不为此补造业务接口。

C报告曾在其Windows中文路径遇到MySQL初始化和Vitest加载问题，使用实际ASCII独立副本后通过。若遇相同错误，可在不覆盖原项目的前提下使用ASCII路径独立副本复现；不据此断言所有电脑均有该问题，不删除原数据库或凭据。C独立材料见[PR17](https://github.com/83985151/BMAD-Project/pull/17)，不覆盖B的历史报告。

历史记录（2026-11-10）：当时PR15分支已同步包含PR14/PR16后的main，保留BR-09和社团/活动状态约定；Story1.3仍待C复核。Story2.1活动创建随后通过PR20合并，当前状态以本节最终合并记录及sprint-status.yaml为准。


### Story 2.1 最终评审与合并（2026-11-11同步）

PR15修复55a1d7d及其main同步内容已进入main。Story2.1最终由PR20合并；C在最终提交3ecc88a上提交APPROVED，独立复核活动创建专项17/17和环境恢复26/26通过。PR20合并提交为e87aa68d974adb3c25a679ce277376adcf45eaa0。
PR #20 已于 2026-11-10 合并到 main，Story 2.1 当前状态为 done。C 的最终评审明确接受精确锁等待证据；合并前未重跑的 HTTP、前端和完整后端回归不被描述为本轮新执行。

### Story 2.2：修改本社团待审核活动

负责人登录后在活动结果中选择待审核活动，点击“编辑待审核活动”。保存时仍需社团启用且活动尚为待审核；过期活动须先将截止/开始改为合法未来时间。网络结果未知或内容已被他人更新时先核实最新活动，不自动重复保存。

接口PUT `/api/manager/events/{eventId}`：请求体沿用创建字段（原版六字段，当前可含 `registrationStartsAt`）；If-Match原样带回详情的editToken，缺失或过期返回409。JSON ID使用字符串，CSRF开启。Story 2.2 当时未新增数据库迁移，历史归属和创建时间不变；不提供已发布编辑或驳回重提。

验证复用 `scripts/Test-EventCreation.ps1`（含编辑专项）和 `scripts/Test-EventCreationHttp.ps1 -MySqlHome <MySQLHome> -PendingEdit`。范围、结果与复现见[待审核活动编辑验证](docs/verification/pending-event-edit-checks.md)。PR23最终79a12ec已获C正式批准并合并，Story2.2为done；C最终复核未重跑真实HTTP，完整NFR仍未据此视为通过。


### Story 2.3：管理员审核与负责人驳回重提

管理员登录后进入“活动审核”，队列按活动 ID 升序每页最多100项，查看详情后填写意见并确认通过/驳回。
通过意见可以省略或为空文本；驳回意见去 Unicode 首尾空白后必填，最多1000个 Unicode 字符。
通过要求启用社团及锁后 now < deadline < startsAt；不符合发布条件仍可驳回。
负责人选择本社团活动查看最近意见；驳回后可修改活动字段重新提交，保留原 ID、创建时间与审核历史，再次进入待审核。

审核 API：GET `/api/admin/event-reviews?afterId=0`、GET `/api/admin/event-reviews/{eventId}`，
POST `/api/admin/event-reviews/{eventId}/approve` 或 `/reject`，请求仅包含 `opinion`。
负责人 GET `/api/manager/events/{eventId}/review-result` 读取授权结果和 reviewToken，
POST `/api/manager/events/{eventId}/resubmit` 接受活动字段（原版六字段，当前可含 `registrationStartsAt`）。
上述写操作均保持 Session/CSRF 并以 If-Match 原样带回最新 reviewToken；缺失/过期返回409。
原 PUT 继续仅允许待审核编辑。超时/网络中断提示结果未知，先核实最新内容与历史，不自动重放请求。

V7 只在任务新建的隔离 MySQL 执行，未升级日常数据库；V1–V6不改。
复现（Maven 离线依赖须已缓存；临时目录按本机环境设置）：

```powershell
./scripts/Test-EventReview.ps1 -MySqlHome '<MySQL8.4程序目录>' -Offline
./scripts/Test-EventReviewHttp.ps1 -MySqlHome '<MySQL8.4程序目录>'
# frontend 或同锁文件且源码校验一致的依赖快照目录
npm.cmd test
npm.cmd run build
```

结果与限制见 [活动审核验证记录](docs/verification/event-review-checks.md)；PR26已于2026-11-11合并到main，合并提交a6365a2，Story2.3同步为done，不代表真实报名集成或完整NFR通过。

集中贯通命令：`./scripts/Test-EventCapacityClosureAcceptance.ps1 -MySqlHome '<MySQL8.4程序目录>' -Offline`；一批实际验收，原值七表快照、HTTP、哈希及清理记录统一归档。旧专项结果不重复累计；本地验收不冒充 CI 或完整 NFR。

### Story 2.6：容量调整与真实容量协作

负责人从创建结果选中已发布活动，可读取独立容量快照并调整。服务器仅允许当前本社团负责人、社团启用、已发布且锁后未截止；手动关闭后可以合法调额但不递补、不重开。核心字段保持锁定。

`GET/PATCH /api/manager/events/{eventId}/capacity`；PATCH仅接受capacity正整数及If-Match，沿用Session/CSRF。PR40 的 C 生产适配器已合并，返回真实 EFFECTIVE/PROMOTED 占额，开放期扩容在同一事务按持久 wait_seq 转正并保存 PROMOTE 审计。缺失/多个适配器仍拒绝写入，不以未知人数冒充零。

隔离验证入口：`./scripts/Test-EventCapacity.ps1 -MySqlHome <MySQL8.4Home> [-MavenRepository <cache>] [-Offline]`。脚本新建独立MySQL目录、随机凭据/端口，校验23项与8条精确锁等待，仅停止本次进程。环境准备、实际结果及已知缺口见[容量准备验证](docs/verification/event-capacity-preparation.md)和[JSON证据](docs/verification/event-capacity-preparation.json)。无新迁移、未改日常库。

PR34/37/40 均已合并。最新主线的容量、混合 FIFO、学生详情与关闭组合已真实 HTTP/MySQL 验证；[联合收尾证据](docs/verification/B-story26-27-closeout/README.md)列出十条 AC、旧签认证据和后续边界。PR52 已合并（eb50edb），Story2.6 为 done；当时2.7的AC2缺口保留于[历史评审状态记录](docs/verification/story26-27-closeout-status.json)。PR54 已补齐资格服务及专项，C 复核7eb4aa0后确认2.7具备 done 条件，本 PR 已同步 done，状态文字增量待 C 核对批准。


### Story 2.7：负责人手动关闭报名

负责人选择本社团活动，先“核实／刷新关闭结果”，再确认关闭。首次要求已发布、社团启用及服务器锁后 now < deadline；关闭后保留活动、报名、候补和历史，禁止新增及自动转正，首版不提供重新开放。合法重复关闭只读返回已关闭，截止后仍成功；取消/未知状态不能绕过资格。

GET/POST `/api/manager/events/{eventId}/registration-closure`，POST仅 `{}`，首次 If-Match 原样带回 closureToken，沿用 Session/CSRF。未知结果先核实，不自动重放。关闭更新后保留最近审核意见。

隔离验证：`./scripts/Test-EventRegistrationClosure.ps1 -MySqlHome '<MySQL8.4程序目录>' -Offline`；可用 `-MavenRepository` 指定离线缓存。Maven同时使用项目 `-gs/-s` 配置。详细实际命令、结果与边界见[关闭报名验证](docs/verification/event-registration-closure.md)及[JSON证据](docs/verification/event-registration-closure.json)。PR35 已合并且最终增量获 C 确认。最新主线已验证关闭后的公开列表/详情仍可见、真实首次报名拒绝、合法同轮重试只读、重复关闭和关闭后调额不递补。C 已接受原关闭/公开查询证据；本轮提供 `StudentCancellationEligibilityService.evaluate(eventId)`，真实活动锁下按可信学生查询本人报名及UTC毫秒时间，关闭或社团停用不套用新增门禁。11项MySQL专项及4条精确锁等待通过，C 已在 [PR54](https://github.com/83985151/BMAD-Project/pull/54#issuecomment-6888493879)确认 Story2.7 具备 done 条件，当前同步为 done；仅状态文字增量待 C 核对批准，无需补测。实现、命令和边界见[AC2集中证据](docs/verification/B-story27-cancellation-eligibility/README.md)。完整学生主动取消/HTTP及递补仍由后续3.3/3.4承接，本轮不实施。
### Story 2.5：学生查看活动详情与权威状态

学生可从活动列表进入详情并返回原搜索关键词和页码。详情接口为 `GET /api/student/events/{eventId}`，仅允许学生访问；不存在、非公开或字段不完整的活动统一返回404。页面显式按 `Asia/Shanghai` 展示时间，只展示后端返回的报名状态。

详情中的有效占额仅统计 `EFFECTIVE` 和 `PROMOTED`，剩余名额由后端按 `max(0, capacity - occupiedCount)` 计算。状态优先级为已截止、手动关闭、满额、开放。停用社团已有的公开活动仍可查看。本故事没有新增迁移，也没有修改活动或报名写服务。

复现命令（Maven 使用项目内指定配置）：

```powershell
C:\Users\lenovo\Documents\Codex\apache-maven-3.9.9\bin\mvn.cmd -gs tools\maven-central-settings.xml -s tools\maven-central-settings.xml -f backend\pom.xml test
cd frontend
npm.cmd test -- --run --maxWorkers=1
npm.cmd run build
```

隔离 MySQL 功能测试使用 `./scripts/Test-StudentEventQueryMySql.ps1`。脚本创建并最终删除本机随机命名的 `a_student_event_<12位十六进制>` 数据库，测试进程仍会校验 URL 范围，并把脱敏摘要保存到忽略目录 `.local/verification/`。脚本会精确恢复调用前四个 `STUDENT_EVENT_*` 变量及 `MYSQL_PWD`；成功和受控异常路径可用 `./scripts/Test-StudentEventQueryEnvironmentRestore.ps1` 复核。真实结果见 [Story 2.5 验证记录](docs/verification/story-2-5-student-event-detail-checks.md)。约1000条活动下列表、搜索、空报名详情各100次真实HTTP已由C执行并归档；本批另补非空详情100次，P95为5.1591ms，详见[查询故事集中验收](docs/verification/B-query-stories-closeout/README.md)。旧执行记录不改写为本轮新跑。

### Story 2.8：管理员取消活动（done，PR51状态同步待批准合并）

管理员“活动取消”入口可选择已发布活动，填写公开原因并确认永久取消及全部当前报名失效。GET `/api/admin/event-cancellations?afterId=0`、GET `/{eventId}` 和 POST `/{eventId}/cancel`（相同前缀），POST只接收 `{"reason":"公开原因"}`，须保持Session/CSRF并用If-Match原样带回详情cancellationToken。公开原因去Unicode首尾空白后1–1000码点，以纯文本展示。已取消的合法重复请求返回原结果，不覆盖原原因。

**C生产报名失效适配器及PR33本人查询入口均已进入main，PR50集中补证已获C批准并合并。** V8用于取消审计，V9用于PROMOTE结构化审计，既有迁移不改写。固定主线e2b5e22的一次真实取消、公开隐藏、本人结果/公开原因及权限隔离贯通验收通过195条内部断言，不计为195个新增用例。C已在[PR51](https://github.com/83985151/BMAD-Project/pull/51#issuecomment-6878474688)确认六条AC及主线证据充分，Story2.8已按意见统一更新done；仅状态同步增量待正式批准合并，无需补测。完整NFR及本人页面、名单、导出的后续故事边界继续保留。当前证据和边界见[最终核对](docs/verification/story28-closeout-audit.md)及[主线验收](docs/verification/B-story28-main-acceptance/README.md)。

```powershell
./scripts/Test-EventCancellation.ps1 -MySqlHome '<MySQL8.4程序目录>' -MavenRepository '<本机缓存>' -Offline
```

脚本新建随机端口隔离实例，只关闭其创建的进程；原始日志保留.local。页面网络/超时结果未知时先显式核实，不自动重放且不跨账号恢复。协作、错误和事务边界见[取消契约](docs/design/event-cancellation-contract.md)，实际测试、环境跳过及剩余边界见[取消准备验证](docs/verification/event-cancellation-preparation.md)。本轮仅本地开发，未提交、推送或发PR。

V8已由A确认分配给Story2.8，将club_event.public_cancellation_reason从旧VARCHAR(500)扩为VARCHAR(1000)，并新增只追加的取消审计；V3及其他旧迁移不改。真实MySQL的1000中文/emoji完整保存和1001拒绝是既有验证结果，本次未重跑。

2026-11-13 A明确决定：迁移前CANCELLED记录保持原状态、公开原因及既有审核/报名数据；没有V8审计时允许cancellation detail为空，不补造操作者、取消时间、原因或快照。B本机3307/club_events只读核查旧CANCELLED为0，仅代表该库。其他库的差异不阻断本次B准备PR；C生产适配器启用前须只读检查取消活动下是否残留EFFECTIVE/PROMOTED/WAITLISTED，若有则先做独立、可审计治理，V8不改报名数据、不触发递补。详见[取消契约](docs/design/event-cancellation-contract.md)；此前带日期的提案表述仅为历史。

2026-11-12接续修复完成，最新main 06c8943独立整合副本取消17/17、审核22/22、前端137/137及构建、普通后端181通过/118条件跳过、环境恢复29/29通过。实际分支已备份并快进同一main，恢复的B源码/测试与已验证副本哈希一致，修改仍未提交；不推送、不发PR，C生产接入及正式交叉评审未完成，完整故事仍in-progress。详情与当前源码摘要见取消准备验证末节。


2026-11-13接续：已同步PR34主线4791e6c，保留容量入口，未提前合入仍open的PR35。取消21/21（含容量/取消双向竞争，共5组精确活动锁等待）、容量23/23、审核22/22、前端最终168/168及构建、普通后端192通过/134条件跳过、环境恢复32/32通过。取消页补中文状态和原因Unicode码点计数，负责人已授权取消结果显示纯文本公开原因。A公开查询MVC+真实MySQL已验证，真实Session HTTP与C生产失效/本人结果仍待；完整故事in-progress，未提交/推送，详细证据见取消准备验证最新章节。


取消真实HTTP安全边界验证：`./scripts/Test-EventCancellationHttp.ps1 -MySqlHome '<MySQL8.4程序目录>' -MavenRepository '<本机缓存>' -Offline`。每轮复制并核验当前生产源码，在全新隔离构建目录打包；使用新MySQL和真实JDK进程，不操作日常库。2026-11-13最终独立120/120及清理/环境故障51/51通过，覆盖真实Session/CSRF、角色/伪造身份拒绝、C依赖未就绪409零业务写入、停用撤销及登出。成功取消/C生产失效及本人结果仍未验收，完整故事in-progress；详见取消准备验证最新HTTP章节。


2026-11-13提交评审同步：用户已授权推送并发PR，覆盖上述早期仅本地限制。已同步PR35合并后的main a4c29ce，复测取消21/21、关闭22/22、容量23/23、审核22/22、前端192/192及构建、普通后端202通过/146条件跳过、真实HTTP拒绝边界120/120、环境与清理54/54通过。仍没有C生产取消适配器；完整故事in-progress。V8以迁移提案供A/C协调，位于正常Flyway目录，本分支启动会执行至配置库；本轮仅新隔离库验证，日常库未升级。

### 首次报名 HTTP 切片

首次报名及本人当前结果查询的接口、隔离验证命令与边界见[接入说明](docs/registration-http-first-integration.md)。原切片批准不代表整故事签收；Story3.1后续已由A在PR81正式签收，见下节。

### Story3.1、3.2、3.3、3.5、3.6 正式签收（2026-11-24）

A已在[PR81正式分项签收](https://github.com/83985151/BMAD-Project/pull/81#pullrequestreview-6035756794)中接受3.1 AC1–7、3.2 AC1–5、3.3 AC1–8、3.5 AC1–5、3.6 AC1–6。B按该决定统一登记这五项为done；C仍负责实现与证据，A是正式评审/签收人，B本次只维护状态及索引，新增测试执行数0。依据见[逐AC签收材料](docs/verification/C-story31-36-signoff-20261124/signoff-matrix.md)及[B登记索引](docs/verification/B-story31-36-status-registration.json)。下列2026-11-15交接文字及旧报告保留历史时点，当前状态以本次正式签收为准。

3.2的Q-14仅覆盖已批准固定6人12轮、每轮低于180秒的loopback结果。浏览器D1/D2/C的PARTIAL/缺项、受控迟到响应、取消—关闭—刷新E2E、名单动态刷新和跨标签下载/弱网等未执行项继续保留，不扩大为全项目NFR通过。3.6早期WPS JSON仅四份，第五份complete.xlsx按后续作者文字补充采信，不补造逐文件记录或A新实测。Story3.4、4.1、4.2及Epic状态不在本次登记范围，Q-14中央条目按PR75固定批次及PR81对AC5的正式签收同步关闭，无独立未决Q-14待办；Q-05及其他全局问题记录不变。

### Story2.4 / 2.5 / 3.1 集中验收交接（2026-11-15）

PR31/32/53均已合并，原评审与既有测试直接复用。Story2.4补齐1366×900、375×812、320×740真实Edge视口检查（接口受控夹具）；Story2.5补齐真实Boot/MySQL非空详情100次采样，失败0、P95=5.1591ms、七表零写入，清理更正与原记录保留。用户转述C完成Story3.1 AC1–AC7核对，B已统一登记来源；A对PR53的批准保持切片范围，不扩大为整故事done。三条故事与sprint当前统一review，待集中最终验收，见[AC映射及证据入口](docs/verification/B-query-stories-closeout/README.md)。

PR51/52/54均已合并，Story2.6/2.7/2.8继续done；旧章节“状态增量待批准”属于合并前时点，不是当前阻断。后续学生取消/递补、本人列表/历史、名单/导出及完整NFR范围保持。

### 查询故事最终签认与下一步（2026-11-15）

PR56已合并，C已正式批准补证及索引；B按原分工最终签认Story2.4/2.5为done，Epic2的2.1–2.8均已完成。可选回顾及完整NFR不据此标完成。Story3.1保持review：C已正式说明无新增实现/补测缺口，整故事最终验收仍归A，不重复审批PR53已确认接口。当前依据见[最终签认记录](docs/verification/B-query-stories-closeout/final-signoff.json)，上方PR56交付时“统一review”保留时点意义。Story3.2的S32-D2已获A/B技术核对并允许C独立开发，B的环境交接见[准备说明](docs/testing/B-story32-environment-handoff.md)；真实学生计时仍待实际前置条件落实。

### Story3.2 本人报名查询（done，A已正式签收AC1–AC5）

学生菜单新增“我的报名”，跨活动列表及本人详情/轮次历史只读；接口为`GET /api/registrations/me`和`GET /api/registrations/me/{registrationId}`，保留既有单活动本人查询。新增专项使用隔离MySQL：`pwsh -NoProfile -File scripts/Test-MyRegistrationsHttp.ps1 -MySqlHome <MySQL8.4目录>`；Maven沿用项目双-gs/-s，不操作日常库。

结果、AC映射、源码哈希和原交付边界见[本地交付记录](docs/story32-my-registrations-local-results.md)。Q-14固定6人12轮结果及AC1–AC5已由A在PR81采信并签收；[正式真人流程证据](docs/verification/C-story32-q14-formal-20261121/README.md)不证明弱网或其他浏览器检查通过。ID-D1由C统一实现，原报告中的待评审/NOT_RUN按历史范围保留，不替代当前签收结论。

### Story3.3 学生取消与递补（done，A已正式签收AC1–AC8）

新增本人取消、持久receipt确认及至多一人FIFO递补，复用既有报名/重报、容量与本人查询。V10仅新增取消receipt表，V1–V9不改；不要以本轮验证为由升级日常数据库。结果、AC边界、真实证据与哈希见[本地交付记录](docs/story33-cancellation-local-results.md)。

隔离专项：pwsh -NoProfile -File scripts/Test-StudentCancellationHttp.ps1 -MySqlHome '<MySQL8.4程序目录>'；真实重启确认：同样调用 scripts/Test-StudentCancellationRestart.ps1。两脚本沿用项目Maven -gs/-s，仅创建并清理各自隔离实例。原作者HTTP17方法/34执行、重启1方法/1执行、组件66项及构建，与历史独立HTTP17方法34次、组件3文件45项按各自范围引用，不累计为新增独立场景；运行器基线归档未完成、清理另核实的边界保留。A在PR81确认PR61事务和PR63名单证据可组合支持AC1–AC8，真实浏览器取消—关闭—刷新全链路E2E仍为NOT_RUN。

### Story3.5 负责人报名名单（done，A已正式签收AC1–AC5）

负责人活动详情新增“查看报名名单”，只读取当前所属社团：当前有效（含已转正）、候补与逐轮历史分别分页。学生标识仅“学生账号”，不公开私密原因或内部审计；名单和总数为每次请求只读RR快照，跨页重新读取。角色与数据库归属逐请求校验，停用社团仍可读。

隔离验证：pwsh -NoProfile -File scripts/Test-ManagerRosterHttp.ps1 -MySqlHome '<MySQL8.4程序目录>'。原作者真实HTTP11方法/15执行、前端定向98项及构建，以及8项旧前端基线失败的记录按原时点保留，不写成本次重跑或全量通过。详情、AC映射、哈希、EXPLAIN与清理见[交付记录](docs/story35-manager-roster-local-results.md)。A在PR81正式接受AC1–AC5；静态截图不冒充动态联动，真实浏览器取消后刷新仍为NOT_RUN。完整导出归3.6，本次状态登记不新增迁移或升级日常库。

### Story3.6 完整 Excel 名单导出（done，A已正式签收AC1–AC6）

负责人在本社团活动的名单面板选择“下载完整Excel名单”。文件包含活动说明、有效名单、候补名单及全部报名历史，不受当前标签或页码影响；超出工作表行数上限按同组续表。学生标识为“学生账号”，时间为 UTC 毫秒文本，历史不代表当前参与。活动取消后当前有效/候补为零，保留历史失效及公开取消原因；手动关闭保留当前名单。

下载接口为 `GET /api/manager/events/{eventId}/registrations/export`，不接受查询参数或请求体。每次按当前数据库归属授权，完整数据在独立只读 RR 中提取，事务结束后生成真正 xlsx。前端核对请求身份及活动上下文后保存；失败显示提示，允许手动重试。不要把 JSON 错误响应保存为 Excel。

历史交付入口见[Story3.6最终交付摘要](docs/verification/C-story36-export/story36-final-delivery-summary.md)。隔离专项：`pwsh -NoProfile -File scripts/Test-ManagerRosterExportHttp.ps1 -MySqlHome '<MySQL8.4程序目录>'`，Maven沿用项目双`-gs/-s`，不指向日常数据库、不修改旧迁移。当前以A在PR81的AC1–AC6正式签收为准；[WPS版本说明](docs/verification/C-story31-36-signoff-20261124/WPS-version-note.md)区分四份JSON和第五份文字补充，不补造原始记录。WPS内部XML/外链审计、跨标签下载E2E及弱网仍NOT_RUN，历史PARTIAL文字不覆盖后来的正式签收，也不能把签收扩大为这些未执行项已通过。

### Story 4.1：管理员全局活动查询（功能已签收，done）

管理员登录后可在“全局活动”页跨社团查询全部活动生命周期，并按关键词、社团 ID、生命周期、报名关闭状态组合筛选。列表固定按活动 ID 升序、每页最多 100 条；详情只显示活动与当前社团摘要、正文及公开取消原因。已发布活动可进入既有“活动下架”页，继续复用 Story 2.8 的 Session、CSRF、If-Match、报名失效、事务和审计逻辑。

接口为 `GET /api/admin/events` 与 `GET /api/admin/events/{eventId}`，仅 ADMIN 可访问。真实 MySQL 专项使用 `pwsh -NoProfile -File scripts/Test-AdminGlobalEventsMySql.ps1`：脚本在项目 MySQL 8.4 中创建并最终删除随机隔离库，不操作 `club_events`。实际验证结果见 [Story 4.1 本地验证记录](docs/story41-admin-global-events-local-results.md)。PR69现已合并，B原修改意见和A修复回复已归档。2026-11-25 已补跑真实管理员下架后全局列表/详情 HTTP 与同批数据库对照，并验证两次 GET 前后七张业务表零写入；定向 1/1 通过，见 [AC5/AC7 最小补证](docs/verification/A-story41-ac5-ac7-20261125/README.md)。B已复核并正式接受AC1–AC7，本轮统一登记done，见[签收索引](docs/verification/B-story41-42-signoff-20261125/summary.json)；Q-05及项目其他问题不自动关闭。

### Story 4.2：管理员操作记录查询（功能已签收，done）

管理员登录后可在“操作记录”页统一查看审核通过、驳回和活动下架历史，按对象、动作、操作者及带时区时间范围组合筛选，并查看来源专属详情。接口为 `GET /api/admin/audit-records` 与 `GET /api/admin/audit-records/{recordId}`；固定每页 50 条，使用服务端复合游标，不返回 snapshot、凭据、编辑令牌或报名人信息。

真实 MySQL 专项使用 `pwsh -NoProfile -File scripts/Test-AdminAuditRecordsMySql.ps1`，仅创建并清理随机隔离库，不修改 V7/V8 或既有审核、下架写事务。实际结果和边界见 [Story 4.2 本地验证记录](docs/story42-admin-audit-local-results.md)。该记录对应原EVENT切片；PR79现已接入真实管理员处置的`REGISTRATION`来源及v2游标，不将学生主动报名/取消历史冒充管理员处置，详见下方Story4.3。 B已沿用PR72批准及PR79/80真实REGISTRATION/v2增量，接受PR92的AC1/AC4跨来源映射并正式签收AC1–AC5；4.1依赖同轮闭合，登记done。详见[签收索引](docs/verification/B-story41-42-signoff-20261125/summary.json)，不重跑已批准分页专项，不扩大项目级NFR范围。

### Story 4.3：管理员异常报名处置（done，A已正式签收）

管理员菜单新增“报名处置”，按活动读取有效、候补及历史；唯一处置为人工核实违规参与的管理员取消。当前有效/已转正取消后最多FIFO递补一人，候补取消只退队；手动关闭后不递补，社团停用不阻止合法处置或既有递补。截止、活动取消或非已发布活动拒绝新处置。管理员取消终态禁止学生自助重报或恢复。

管理员原因规范化后1–1000个Unicode码点，只进入真实管理员审计/回执；学生、负责人及Excel只显示管理员取消状态与历史时间，不公开内部原因、分类和操作者。报名状态、可能转正、历史和回执同RC事务；确认已有成功结果在写事务结束后独立只读RR中读取。网络未知保留同requestId，由用户手动核实，不自动生成新写入。

4.2新增真正REGISTRATION来源和独立eventId，游标升为v2；旧无版本游标返回明确版本不支持错误，页面提供首屏刷新。EVENT既有字段与筛选保持。B已分配V11，仅追加升级，V1–V10不改；日常库不要自动运行隔离脚本。

专项命令：`pwsh -NoProfile -File scripts/Test-Story43RemediationHttp.ps1 -MySqlHome '<MySQL8.4程序目录>'`。脚本创建本次独立MySQL实例/数据库、使用项目双`-gs/-s`配置并验证清理。完整作者结果、源码哈希及未执行边界以[Story4.3本地交付报告](docs/verification/C-story43-remediation/report.md)为准；不把历史README状态文字当本轮故事完成或NFR结论。

PR79最终实现`560bb61`已由A批准并合并；[PR80正式签收](https://github.com/83985151/BMAD-Project/pull/80#pullrequestreview-6023002297)已明确接受[七条AC证据及边界](docs/verification/C-story43-signoff-20261123/signoff-matrix.md)，B据此同步Story4.3为done。[状态登记索引](docs/verification/B-story43-status-registration.json)区分代码批准与整故事签收；本次仅同步文字与索引，没有重跑测试。

最终pending修复的真实浏览器导航/刷新恢复、结构完整旧游标页面及跨页、本批下载HTTP状态码/响应头、物理断网、压力及未覆盖的全部成对并发仍为NOT_RUN；旧浏览器/WPS材料不证明最终pending浏览器复验。A确认这些不追加为本次签收前置阻断。Q-05独立未决，其他故事、Epic4及项目整体完成状态不随本次登记改变。
