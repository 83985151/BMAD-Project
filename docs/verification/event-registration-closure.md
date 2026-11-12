# Story 2.7 负责人关闭报名本地验证

2026-11-11，B 在 `feat/B-close-registration` 实施；基线为已合并 PR26 的 main `a6365a21541ce660843ebf32af1b92b79225ad91`。本次未带入 2.6、未推送或创建 PR。C 正式交叉评审尚未完成，Story 2.5 与真实取消/递补链路仍缺失，故事保持 in-progress。

## 接口契约

GET/POST `/api/manager/events/{eventId}/registration-closure` 沿用真实 SecurityFilterChain 的 Session、CLUB_MANAGER 和 CSRF。POST 只接受 `{}`；首次将 GET 的 closureToken 原样放入 If-Match。响应包含 event（ID 字符串）、closureToken、eligible、code、message。closureToken 复用 PendingEventEditService.editToken，对整个活动快照作指纹。

活动锁→当前用户/归属→社团共享锁；归属检查先于停用反馈。所有动作要求社团启用。GET 返回资格/已关闭结果且不更新；首次仅 PUBLISHED 且锁后 UTC 毫秒 now < deadline，缺失/过期快照 409。合法 PUBLISHED 已关闭重复在截止后也返回 REGISTRATION_CLOSED，旧/缺失快照不阻止只读成功。待审核、驳回、取消及未知状态即使带关闭标志也拒绝 POST。只更新 registration_closed=TRUE；无重开入口，不改变生命周期、容量、内容、时间、归属、审核或报名数据。

界面先核实再确认，15 秒 GET/POST 超时可恢复。写入前按用户/社团/活动保存会话标记；网络未知或5xx保留标记，禁止自动重放。仅当前请求的权威响应可更新页面；未知提交后的GET若仍开放，继续保留标记并提示旧请求仍可能完成，再执行同一幂等关闭必须重新明确确认；GET已关闭或当前写成功可移除标记；离开、换身份/活动和迟到响应均不能改动当前结果或恢复标记。活动结果更新保留最近审核意见。

错误沿用 EVENT_CONFLICT(409)、INVALID_EVENT_INPUT(400)、AUTH_REQUIRED(401)、ACCESS_DENIED(403)、RESOURCE_NOT_FOUND(404)、CLUB_DISABLED(409)。真实 Session HTTP 轮次未运行，SecurityFilterChain MockMvc 和 App fetch 请求头回归已运行。

## 实际命令与结果

在 E 盘仓库执行命令使用外部目录授权；TEMP、TMP 和 java.io.tmpdir 指向工作区临时目录。完整机器路径如下，复现时可按本机路径替换：

```powershell
$workspace = 'C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100'
$env:TEMP = "$workspace/work/bmad-temp"
$env:TMP = $env:TEMP
$env:JAVA_TOOL_OPTIONS = "-Djava.io.tmpdir=$workspace/work/bmad-temp"
./scripts/Test-EventRegistrationClosure.ps1 -MySqlHome "$workspace/work/mysql-runtime/mysql-8.4.13-winx64" -MavenRepository "$workspace/work/m2-cache" -Offline
./scripts/Test-ProcessEnvironmentRestore.ps1
# backend 目录下，完整普通回归
mvn.cmd --batch-mode --no-transfer-progress -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml -o "-Dmaven.repo.local=$workspace/work/m2-cache" test
# 先校验 package-lock 及 frontend/src 全部文件哈希后，在同源码副本中运行
Set-Location "$workspace/work/registration-closure-frontend"
npm.cmd test -- --reporter=dot
npm.cmd run build
```

- 关闭专项：20/20（MockMvc 10、隔离 MySQL 10），无失败/错误/跳过。最终隔离实例 MySQL 8.4.13，随机端口62291，库 b_club_management_4d27568bb69d。V1–V7 仅在新实例执行，进程由本次工具启动和关闭。
- 八份精确等待记录：关闭→首次报名、首次报名→关闭、关闭→关闭、归属撤销→关闭、停用→关闭、等社团锁跨截止→关闭、取消状态→关闭、未知状态→关闭。匹配实际等待/持锁连接、隔离库、表、PRIMARY、双方同一主键及 WAITING/GRANTED；反向连接/错误主键不能被误认。轮询只用于观测，不以固定睡眠证明竞争。
- 真实首次报名调用 RegistrationWriteService；关闭先提交拒绝新增、报名先提交保留既有记录。有效与真实候补、registration_current/history/request/queue、审核历史完整保留。并发关闭用隔离测试触发器确认仅一次 UPDATE；重复关闭在禁止 UPDATE 的触发器下仍成功。外层失败整体回滚，事务守卫拒绝无事务、只读及错误隔离。
- 普通后端回归：289项总计，173通过、116环境门控跳过，0失败/错误；跳过不计通过。关闭真实 MySQL 通过证据来自上述独立轮次。
- 前端：9文件、120/120通过，生产构建通过。含关闭组件、App 的真实 If-Match/CSRF/JSON 空对象请求及401/403身份清理、审核意见保留、超时、跨身份/活动及迟到结果隔离。运行副本使用 capacity-frontend/node_modules 的同锁依赖；源码和锁文件逐一核对哈希。
- 环境恢复：29项通过，包含新关闭脚本真实 finally 在进程清理失败时仍恢复不存在/空串/已有变量的路径。原迁移与 C 报名生产源码相对基线无改动，git diff --check 通过。

最初测试配置对 JDK 事务代理按具体类注入失败，改为接口；最初 Vue 父级刷新触发数组监听器重置，改为逐字段监听并补 App 回归；会话存储写失败退出确认，最终复测均通过。详细摘要及八份原始结构化锁等待见 [JSON](event-registration-closure.json)。原始 MySQL/Maven日志保留在忽略目录 `.local/event-registration-closure-tests/4d27568bb69d`；Vue tests.log/build.log 和普通后端日志路径见 JSON，无凭据进入仓库。

## 保留的边界

未执行真实 HTTP 服务端 Session/CSRF 整轮、浏览器视觉检查及 NFR 延迟/负载测试。普通回归的116项环境跳过不等于失败或通过；Flyway 的 MySQL8.4兼容提示和既有 Maven compiler 插件提示保留，未借此升级依赖。

C 目前只有真实首次报名内部服务，尚无学生取消/自动递补执行服务。本轮通过既有活动锁快照的关闭标志及实际数据不变验证共享契约，不伪造取消或递补验收；取消竞争使用同活动锁内的已提交生命周期夹具，不能冒称 Story2.8 活动取消业务完成。公开详情/学生流程依赖2.5；关闭后截止前学生仍可取消、关闭不转正的完整端到端验收留给对应模块。C 正式评审、2.5、取消/递补集成及正式需求条款同步仍待完成。

## 内部审阅后最终复测

初轮20项/8份等待/前端120项为历史。最终版本局部严格解析关闭请求，{}后尾随JSON/垃圾返回400，不影响其他控制器；同活动新快照撤销旧确认；未知POST后的开放GET继续保留恢复标记和提示，不自动重放，用户仍可明确再次确认同一幂等关闭。新增内容/归属旧快照、服务自身UPDATE后重读失败回滚及关闭先提交后停用/调离的反向争锁断言。

根代理实际重跑：关闭22/22（MVC10+MySQL12）、10份精确等待，隔离证据`.local/event-registration-closure-tests/a3d68f931ae5`；前端127/127、9文件及构建通过；普通后端291发现、173通过、118环境跳过、0失败/错误；环境恢复29通过。公开JSON已更新为此版本代码哈希与原始等待记录，未执行真实HTTP/视觉/NFR。

内部三层审阅完成，已证实的问题已补强并复测；自动编译Epic 2上下文精简的约束叙述单列deferred-work维护，权威规则和代码仍保留，不作为业务规则变更。C正式评审及2.5、真实取消/递补集成继续保留，完整故事维持in-progress。

## 2026-11-12：PR32合并后同步与提交评审

用户授权检查并提交2.7 PR。本次在独立工作区合入main `06c89434c58ef875a94649c9952c6b20123a517e`（PR29/31/32），保留当前2.8工作区的全部暂存/未暂存修改。2.7只列2.3/2.5为依赖，不使用容量协作端口，不依赖2.6合并，未夹带2.6/2.8实现。A列表/详情代码已合入；前文未推送及2.5未实现均为历史时点。

| 本次检查 | 实际结果 |
| --- | --- |
| 关闭隔离专项 | 22/22（MVC10、真实MySQL12），0失败/错误/跳过；10组精确主键锁等待 |
| 前端全量 | 11文件133/133，通过 |
| 前端生产构建 | 通过 |
| 普通后端全量 | 总304，183通过、121环境门控跳过，0失败/错误 |
| 环境恢复 | 29/29，通过 |
| 保护范围 | 旧迁移、C生产registration、A学生查询及App与main无差异；无2.6/2.8实现 |

本次原始证据位于独立工作区`.local/`：`event-registration-closure-tests/fa1e3d8a7538/{summary.json,maven.log}`、`closure-sync.log`、`frontend-sync.log`、`frontend-build-sync.log`、`backend-sync.log`、`environment-sync.log`。脚本仅在随机端口新建测试实例并关闭自建进程，没有更新日常库。源码SHA256与新结果追加至公开JSON的`pr32Sync`，原始历史记录保留，不冒充本次重跑。

本次提交B侧关闭准备供C评审，完整Story2.7保持in-progress。首次报名与关闭的串行已用现有真实内部服务验证；学生取消/禁止递补、关闭后的A公开查询完整链路、真实Session HTTP、浏览器视觉和P95仍未验收。没有将mock或夹具计为这些链路通过。


### 2026-11-13：PR34合并后解决PR35冲突

PR34已合并至main 4791e6c。2.6与2.7基于共同旧主线并行修改活动管理页、App测试、环境恢复入口及进度文档，产生7处文本冲突，并非2.7新增对2.6的业务依赖。本次把该main合入2.7分支，保留容量与关闭两个组件/事件处理、两组App测试、两故事in-progress状态和双方文档。环境恢复同时验证容量/关闭脚本，共六份；2.8未带入。

合并后实测：关闭22/22及10组精确锁等待（75c263a51e24）；容量23/23及8组精确锁等待（9af097f661f3）；前端163/163、生产构建通过；普通后端327项中194通过/133条件跳过，失败/错误0；环境恢复32/32。日志位于本工作区.local/pr35-main-sync/{closure,capacity,backend,environment}.log和.local-pr35-{frontend,build}.log。完整Story2.7仍in-progress，真实取消/递补、公开查询、Session HTTP和NFR边界未因解决冲突而宣称完成。

C已批准旧head 2cbfd6955ce90f9890ebffa35d6f7ae7ce7c5d6d；该批准不自动覆盖此次合并增量，需C复核新head。没有改旧迁移或日常数据库，未合并PR35到main。
