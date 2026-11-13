---
title: 'Story 2.8 管理员下架活动的本地准备'
type: 'feature'
created: '2026-11-11'
status: 'in-review'
route: 'dispatch'
review_loop_iteration: 0
baseline_commit: '06c89434c58ef875a94649c9952c6b20123a517e'
context: ['{project-root}/project-context.md', '{project-root}/_bmad-output/implementation-artifacts/epic-2-context.md']
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

为B准备管理员下架已发布活动的页面、接口和事务协作边界；仅本地开发，不推送、不发PR。下架等于取消，保留历史和公开原因。

## Boundaries & Constraints

只允许可信ADMIN，保留Session/CSRF。下架只从PUBLISHED转换到CANCELLED；不受报名手动关闭、截止或社团停用限制。活动锁内读取最新状态，活动状态、C报名失效及必要审计同一READ_COMMITTED事务提交，异常全部回滚。B不直接修改报名表。未知状态拒绝；不可恢复参与；既有学生主动取消不改写。公开查询隐藏取消活动，本人结果由C接入。

用户2026-11-11确认：先实现B侧页面、接口与测试；缺少唯一C生产适配器时首次下架409拒绝，禁止仅变更活动。公开原因去Unicode首尾空白后必填、1–1000个Unicode字符，纯文本展示。已取消活动的重复下架在认证授权后只读返回原结果，不覆盖原因、不重复审计；该只读分支不要求C适配器，仍校验请求结构和原因格式，但不以新原因覆盖原原因。

不修改V1–V7、日常数据库、A学生查询或C生产报名代码；不带入2.6/2.7本地代码，不将夹具当成生产集成，不将故事标done。

## I/O & Edge-Case Matrix

| 场景 | 行为 | 结果 |
| --- | --- | --- |
| 已发布且依赖就绪 | 管理员读取快照、填写公开原因并确认 | 取消、失效及审计原子完成 |
| 报名服务缺失或存在多个适配器 | 首次下架已发布活动 | 明确409依赖未就绪，零写入 |
| 已取消活动重复请求 | 管理员再次提交合法请求 | 返回原取消结果，无写入；缺失适配器不阻止只读返回 |
| 旧快照、并发不同处理 | 提交旧If-Match | 冲突，不能覆盖已保存原因 |
| 非管理员、非法JSON或字段 | 请求 | 401/403/400；资源不存在404 |
| 活动、失效、审计、结果读取失败 | 提交 | 全部回滚，保留原状态和历史 |
| 网络超时或身份切换 | 页面处理 | 核实权威结果；不自动重放、不跨账号恢复 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/event/EventCreationRepository.java`：活动读取/行锁；添加隔离级别、连接和写入守卫。
- 同目录`EventReviewRepository.java`、`EventReviewService.java`：复用审计模式、快照摘要；V7仅允许APPROVE/REJECT，不可直接写CANCEL。
- `backend/src/main/java/cn/edu/club/registration/`：已有首次报名存储，没有批量失效生产服务。仅新协作端口，不越权更新。
- `frontend/src/components/EventReview.vue`、`frontend/src/App.vue`：复用管理员入口、可信身份、401清理和显式核实模式。

## Tasks & Acceptance

### 2026-11-13 真实HTTP安全边界增量（当前任务）

用户授权在等待C期间补真实Session/CSRF HTTP，不实现C生产适配器、不修改生产代码或旧迁移、不提交/推送；本轮只做下列新任务，原全部功能及证据保留。现有2.8源和用户修改是已授权待续工作，不能重置或要求清理。root当前HEAD=4791e6ce19d0ebb70751589c09508bfebaba2c0e，baseline字段原值保留。

- [x] 新增`scripts/Test-EventCancellationHttp.ps1`，参考Test-EventCreationHttp.ps1的构建源码manifest/真实Java HTTP/隔离MySQL/DPAPI随机账号模式，只运行本轮安全边界用例。支持MySqlHome、MavenRepository、Offline参数，Maven同时-gs/-s项目配置，必须从当前源码重新package，不复用旧jar，并比较构建前后manifest。真实schema从V1到V8，只在新建随机端口/数据目录运行，不操作日常数据库。运行证据存.local/event-cancellation-http-tests/<随机id>，summary不含密码、token、cookie或凭据摘要。
- [x] 真实账号初始化、登录、cookie、登录后重新取得CSRF；用真实管理员创建社团、分配负责人、负责人创建活动、管理员审核通过得到PUBLISHED活动，不用伪造SecurityContext或生产C适配器。仅另一个同密码摘要的ADMIN可用SQL夹具从dev_admin复制用于账号停用测试，需明确其夹具性质，不写C报名表。
- [x] 固定活动及审核/取消审计/报名current/history/request/queue完整有序SQL快照，在每个拒绝请求后校验与基线相等，不能只比较行数。HTTP验证：匿名队列/详情401；匿名携带自己CSRF的取消401；STUDENT/CLUB_MANAGER队列/详情/合法CSRF写入403；ADMIN正常队列/详情200；缺失、错误及登录前旧CSRF写请求403；ADMIN正确CSRF+If-Match首次取消409且code=EVENT_CANCELLATION_DEPENDENCY_NOT_READY，重复409不产生业务写入，活动仍PUBLISHED并可由学生查询（这不代表成功取消后公开隐藏HTTP已验证）。
- [x] 真实会话失效：另一个ADMIN登录后调用真实账号停用接口停用dev_admin；使用独立且此前可用的管理员cookie分别验证GET及携带停用前CSRF的POST均401/AUTH_REQUIRED。留第三份尚未访问的旧会话，在重新启用账号之后首次访问仍401，确认旧会话不恢复；重新登录得到新会话，GET200、正确CSRF写409零业务写入。登出新会话返回204，后续GET401；登出后携带旧CSRF的POST只需明确拒绝（403或401均可，普通登出不能套用BR09已过期过滤器优先级），校验零写入。不能用同一已消费/失效会话冒充多个独立过期检查。
- [x] 所有网络请求有超时、服务进程验证健康后才用；进程隐藏启动，SQL/密码参数走既有private helper不打印；确认新MySQL@@datadir才初始化并核验版本。try/finally关闭本次创建Java和MySQL进程，两个清理独立确保后端清理失败仍尝试MySQL，最外finally精确恢复DB_URL/DB_USERNAME/DB_PASSWORD/MYSQL_PWD及本轮修改的TEMP/TMP/MAVEN_OPTS（如修改），保留null/空串/原值。summary记录真实mysql版本、源码manifest/jar哈希、revision和检查名/状态、精确边界；最后完成进程清理及环境恢复后才发布成功summary，失败不能留下成功摘要。
- [x] 更新`scripts/Test-ProcessEnvironmentRestore.ps1`加入新HTTP脚本真实finally故障注入，原六份保留，七份预期35项；其AST测试夹具需兼容新脚本finally变量，禁止清理其他运行。实现代理只修改新HTTP脚本与环境恢复脚本，实际跑HTTP专项及环境恢复，返回证据。主代理负责复核及README/spec/story/sprint/验证报告JSON，不能提前记录通过。

实施缓存：MySQLHome=C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64；MavenRepository=C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/m2-cache，-Offline。使用exec_command require_escalated在本机运行。适当设置本脚本独立java.io.tmpdir，避免work/下残留临时jar。仅测试拒绝边界，不声称首次成功取消、C生产失效、本人结果、并发或P95已通过。


### 2026-11-13 主线接续增量

原任务和已实现功能必须全部保留，本轮仅整合已合并main 4791e6ce19d0ebb70751589c09508bfebaba2c0e与共享活动锁验证。用户明确要求衔接已实现前序故事；冻结块“不带入2.6/2.7本地代码”仍指未合并本地切片，不排除主线已有2.6。PR35/37尚未合并，禁止混入。原baseline保留，新增integration baseline记录本轮主线。

- [x] 主代理已备份补丁、逐文件副本和stash，快进到上述main并恢复2.8，解决3处冲突，保留容量入口及取消入口、两份专项环境恢复入口。
- [x] 在EventCancellationMySqlTest新增使用真实EventCapacityService的两种串行竞争：取消先持锁提交后容量请求拒绝且零容量/递补写入；容量先提交后旧取消token冲突，刷新token后取消成功且保留新容量/失效及单份审计。复用精确锁观测，增加cancel-before-capacity及capacity-before-cancel两条证据。仅测试用RegistrationCapacitySupport适配器，真实占额读取独立cancellation_fixture，测试收集递补调用次数，不注册到生产、不改C表。创建合法负责人及club_organizer归属，活动/社团开放，时间有效；复用主线ClubService/ClubRepository真实bean及安全身份，而非模拟容量写入。
- [x] scripts/Test-EventCancellation.ps1期望随新增测试实际项数更新，精确锁证据3变5并逐项校验。只修改上述测试/脚本，不删旧覆盖、不提交、不推送、不扩展生产C实现。实现代理仅运行取消专项；主代理之后负责容量回归、普通后端、前端/构建、环境恢复及文档证据。


- [x] `docs/design/event-cancellation-contract.md`：固定协作端口、事务、响应、错误及依赖边界；迁移版本落文件前核对远程占用并记录为提案。
- [x] `backend/src/main/java/cn/edu/club/event/EventCancellation*.java`：管理员定位/详情/确认取消、条件写入及取消审计；协作服务只加入同一事务。
- [x] `backend/src/main/resources/db/migration/`：追加取消审计结构，复用审计追溯原则；不回写旧迁移。
- [x] `frontend/src/components/EventCancellation.vue`及App接入：公开原因、不可恢复确认、加载/空/失败/未知结果核实。
- [x] `backend/src/test/java/cn/edu/club/event/EventCancellation*Test.java`、组件测试、`scripts/Test-EventCancellation.ps1`：身份、严格输入、状态、重复、快照、实际MySQL回滚及精确主键锁竞争；适配器只在测试中操作报名夹具。
- [x] `docs/verification/event-cancellation-preparation.md`及JSON、README和故事记录：只记录实际运行证据，区分C未接入和全故事未完成。

Given C适配器不可用，when请求取消，then拒绝且数据库不变。
Given依赖可用，when任一关联操作失败，then活动、报名和审计全部回滚。
Given并发报名与取消，when按真实锁顺序提交，then取消先行阻止新报名，报名先行由取消统一失效；记录双方连接及目标主键后再释放锁。

## Implementation Notes

2026-11-11用户已批准规格，2026-11-12恢复实施。保持冻结块原文。

实施环境：E盘仓库exec_command需要require_escalated。Maven用mvn.cmd -o，同时-gs/-s tools/maven-central-settings.xml，-Dmaven.repo.local=C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/m2-cache；TEMP/TMP/MAVEN_OPTS指向工作区work/bmad-temp。MySQL8.4.13可执行目录C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64，仅建立新随机端口数据目录。复用scripts/Test-EventReview.ps1的精确连接/主键锁观测与进程清理设计。前端独立源快照可用工作区work/capacity-frontend/node_modules，同锁SHA256899fd3a90137ff3f388c2d4f793a867885f94b5fd6dd7cb333ca9465e1bed4ce，先核对哈希；实际运行用require_escalated避免junction的EPERM。Python D:/Python/python.exe -X utf8。前端时间固定Asia/Shanghai。不得递归bmad-build或自行创建子代理；不提交、不推送。

## Spec Change Log

- 2026-11-13 用户授权补真实HTTP安全边界；新增隔离HTTP脚本及其真实finally环境恢复验证。仅验证真实认证/CSRF/会话撤销/依赖未就绪零写入，不新增生产取消适配器，不扩大为成功取消或本人历史验收。

- 2026-11-13 用户要求继续2.8并衔接前序故事，保留原baseline，integration baseline为4791e6ce19d0ebb70751589c09508bfebaba2c0e。原修改有完整备份；仅整合已合并2.6，PR35/37仍open。新增容量/取消共享真实活动锁验证，不增加生产功能或业务决定。

- 2026-11-13 等待C期间补B侧公开查询联调测试，范围限standalone MockMvc+真实事务服务+隔离MySQL；不新增业务决定或C生产适配器，规格仍in-review，故事in-progress。

- 2026-11-12 当前B补丁先在最新main兼容副本全量验证，再备份并快进原分支到06c89434c58ef875a94649c9952c6b20123a517e，恢复补丁、合并四处冲突；全部变更源码/测试SHA256与已验证副本一致。更新baseline为该main，旧4580ebcef28ec655d534eda98238d80dc22339b7作为前轮历史基线保留；未创建本地提交、未推送。

## Review Triage Log

### 2026-11-13 公开查询增量审阅

三路独立审阅完成；Edge/Verification无发现。Blind四项覆盖建议按低风险测试补强处理：分页size=1跨页及总页数、未截止开放目标、社团名搜索分支、回滚前后完整报名夹具ID/状态/原因快照，均已patch并由19/19专项覆盖。首轮测试配置缺字符串转换器导致两项400，修复测试配置后全部通过；无生产查询缺陷。原有defer/reject项保持原判定，不宣称本轮已解决。

### 2026-11-12 接续修复及独立复核

原B1/B3/B4/B7/B8/V1/V2尚未落地的patch现已完成：409保留恢复标记；请求以身份对象区分同账号新会话，CSRF和成功JSON完成后也复核身份；读取错误独立清理，保留未知结果提示；确认有可访问名称、确认焦点和返回原因焦点。新增非管理员GET拒绝及未知结果核实CANCELLED原原因/409后PUBLISHED新token回归。

| 项 | 判定/路由 | 核查证据 |
| --- | --- | --- |
| R1 Blind/Edge/Verification专项数不匹配 | medium / patch，已修 | MVC新增第8项后脚本仍要求7，改为8；真实专项17/17通过，成功生成证据。 |
| R2 Blind旧验证总数 | medium / patch，已修 | 旧数字保留历史日期；最终报告和JSON新增本次最新主线副本实测，不能把旧16/122当最终结果。 |
| R3 Blind上下文精简 | medium / defer | carried：同原B9，仍为代理上下文维护，权威规则未变；不重复追加deferred条目。 |
| R4 Blind确定拒绝后的存储清理 | low / reject | 仅removeItem故障时有恢复提示差异，不会把失败改成成功；下一次进入保守核实。为低频显示差异新增分支不合适。 |
| R5 Blind恢复ID为404 | low / reject | carried：同原B2，正常路径无物理删除，需篡改本地标记或外部删除才能触发。 |
| R6 Blind适配器外层连接检查 | false / reject | carried：同原B5，未宣称能检测适配器内部独立提交，必须C接入后另验同连接及回滚。 |
| R7 Blind夹具与生产状态名称不同 | false / reject | 独立fixture明确不是C生产表，也未声称验证其状态映射；真实C失效/历史仍待生产适配器验证。 |
| R8 Blind大请求资源限制 | maybe-false / defer | carried：同原B10，缺少资源耗尽证据，项目级限额需另行测量，不重复追加。 |
| R9 Blind既有取消无审计 | false / reject | carried：同原B6，既有合法只读重复不要求补造本次审计，也不覆盖原原因；新增路径四阶段失败全部回滚。 |
| R10 Blind迁移提案可执行 | false / reject | V8作为新Flyway迁移本就会在配置库启动时执行，提案注释不声称是运行开关。本次只在新隔离实例迁移，没有启动日常应用或升级日常库；正式合入前仍需A/C协调版本。 |

三路独立复核均完成，R1三个来源合组修复，但逐项证据保留。环境恢复原有实际finally故障注入新增取消脚本，29/29通过；不新增生产适配器、不恢复未确认业务决策。

| 项 | 判定/路由 | 证据 |
| --- | --- | --- |
| B1 409删除恢复标记 | medium / patch | catch在blocked=true时仍removeItem；刷新可绕过显式核实，保留标记至verified并补重入回归。 |
| B2 404恢复被锁定 | low / reject | 合法待核实活动来自服务端且无物理删除入口，FK保护历史；需人为篡改合法格式ID或外部删库才触发，不为此扩展恢复分支。 |
| B3 同账号新会话被旧401清除 | medium / patch | ensureIdentity只比较userId，同账号重新建立identity对象后旧401仍可清空。比较本次身份对象并补同账号重登回归。 |
| B4 成功JSON解析后未校验身份 | low / patch | clubRequest成功分支直接返回json；使用相同ensureIdentity在await解析后复核，使通用响应契约完整并补迟到成功回归。 |
| B5 外层连接无法检测违规适配器 | false / reject | C实现未安装，契约和报告明确禁止REQUIRES_NEW并要求生产接入验证；未把外层检查声称为内部原子性证明。 |
| B6 已取消缺审计仍返回200 | false / reject | 已确认重复分支读取原活动结果，不重写/伪造历史；既有取消数据不必由本次新增审计产生，null审计不构成新的取消成功或历史覆盖。 |
| B7 成功重读仍显示旧读取错误 | medium / patch | load/read成功未清旧message，普通失败后成功会保留错误提示；定点清理读取错误，保留恢复/未知结果提示并补测试。 |
| B8 确认区缺少焦点处理 | low / patch | 动态确认在按钮后出现但焦点留原入口；增加确认区域命名、聚焦确认及返回输入焦点，并覆盖键盘焦点。 |
| B9 编译上下文丢社团停用约束 | medium / defer | 原上下文含停用可见和保留规则，刷新后缺完整条款；业务权威规则仍在，实际实现不受影响；按工作流agent-context问题延后维护。 |
| B10 请求体无业务字节上限 | maybe-false / defer | 当前按1000码点校验且ADMIN授权，Jackson有默认结构约束；未证明实际内存耗尽，需要独立测量服务器请求限制与大体积负载。若真实影响为medium，未验证；属项目级请求资源策略候选。 |
| V1 管理员GET角色拒绝缺覆盖 | medium / patch | 现有test仅anonymous GET和non-admin POST；补STUDENT/CLUB_MANAGER队列和含取消审计详情403断言。 |
| V2 核实未验证权威新结果 | medium / patch | 现有重读返回同一PUBLISHED夹具；补未知请求后CANCELLED原原因，以及409后新PUBLISHED快照用于后续提交。 |

## Verification

2026-11-13新增提交成功隐藏/回滚保留公开查询两项联调；取消19/19（MVC8+MySQL11），3组精确主键等待；普通后端301项中181通过、120条件跳过，0失败/错误。原始成功证据25e76978f63e，完整范围见验证报告及JSON。本轮无前端改动未重跑前端；不把MockMvc测试身份等同真实Session HTTP验收。C生产适配器和本人结果仍待接入，不提交/推送。

隔离MySQL8.4.13执行新增迁移及并发/回滚专项；仅新建任务数据目录。运行相关MVC、Vue回归及生产构建。普通后端环境门控跳过单列。日志留.local，公开证据脱敏。不得清理无关进程或修改日常数据库。


2026-11-12执行记录：B本地准备任务已实现，故事仍in-progress，冻结意图块未改。取消隔离专项16/16（MVC7+MySQL9）；四阶段失败全回滚，三个场景精确活动PRIMARY锁等待已于放锁前确认双方连接和主键。既有审核隔离回归22/22；普通后端170通过、115环境跳过；Vue122/122及生产构建通过。脱敏JSON和细节见docs/verification/event-cancellation-preparation.{md,json}。C生产适配器未安装，首次取消409零写入；真实C报名/本人结果、A公开查询HTTP整合及C评审待后续。V8为本地提案，37个远程refs复核无V8+占用，合入前仍须协调。无提交/推送/PR，未操作日常数据库。

本地复核补强：V8将活动原因列由VARCHAR(500)扩为VARCHAR(1000)，新增MySQL 1000中文/emoji完整持久化及1001首次/重复拒绝零写入。最新专项16/16，原始实例64715e76a87c；V3未改。

### 2026-11-12 接续最终验证

基于最新main 06c89434c58ef875a94649c9952c6b20123a517e建立独立验证副本并合入B补丁，保留A学生列表/详情，没有混入2.6/2.7。副本验证后已备份原工作区并快进原分支至同一main，README、deferred、sprint和App四处冲突采用已验证结果。全部变更源码/测试哈希一致，保留备份，未创建提交、未推送。

本次取消17/17（MVC8+MySQL9）及3组精确锁等待，审核22/22及8组精确等待，Vue137/137及构建，普通后端299项中181通过/118环境门控跳过，0失败/错误；环境恢复29/29含取消脚本真实清理异常。最新取消证据d05ba9b80183，审核1be8268cc8be，完整路径及源码快照见验证报告/JSON。39个远程引用未发现V8+占用，但V8仍是待A/C协调的提案。完整Story2.8仍in-progress，规格保留in-review等待C生产接入与正式交叉评审；不标done。


### 2026-11-13 主线同步三路复核判定

Edge和Verification均无发现；Blind强制floor=10，各项独立判定如下。此次diff保留原06c89434c58ef875a94649c9952c6b20123a517e基线，包含已合并主线2.6和C证据；这些既有内容不等于本轮新增实现。

| 项 | 判定/路由 | 核查证据 |
| --- | --- | --- |
| S1 容量JSON重复键/尾随值 | medium / defer（既有2.6） | 容量Controller用默认JsonNode解析，没有取消端点的严格解析器；重复键信息在DTO校验前丢失，尾随对象缺少显式拒绝。风险为开发者/调用者误以为整个请求仅含一个容量对象；此入口来自已合并PR34，本轮未改，单列2.6后续验证与修复，不扩大取消范围。 |
| S2 取消适配器改变活动字段 | maybe-false / defer（medium未验证） | 当前唯一生产C适配器不存在，首次取消409零写入；现有测试适配器遵守B独占活动写入契约。无法证明未来生产实现会违规，需接入时评审其活动写入及故障适配器回归，必要时增加期望取消快照守卫；不把注解/连接检查当成字段完整性证明。 |
| S3 V8在正常Flyway目录 | false / reject | carried R10：契约已明确普通启动会执行，不声称提案注释是开关；本轮仅新建隔离库，不启动日常应用，合入前仍需版本协调。 |
| S4 上下文遗漏停用保留规则 | medium / defer | carried B9/R3：相同上下文位置及同一已记录丢失，权威规则和实际代码未变；按工作流不重复修复或追加deferred条目。 |
| S5 未运行真实Session HTTP | false / reject | 报告、JSON和sprint均明确public_query_http_integration_verified=false，未声称通过；本轮MVC身份和独立夹具边界明确，完整故事未完成。不把已声明缺口判成虚假通过。 |
| S6 队列无上一页 | low / reject | 有分页及刷新回首导航，未造成取消错误或无法遍历；增加历史游标是新的交互状态，当前最小定位任务无前后页导航要求。 |
| S7 无直接ID/标题定位 | low / reject | 已发布队列可逐页选择，提供完成取消所需定位。直接搜索/跳转属于便利能力，无证据现有入口无法完成任务；不增加搜索状态及分支。 |
| S8 缺少长度提示 | low / patch | 文本框没有计数，长原因需到确认时才知道超限；添加去Unicode空白后码点数提示，不改变输入及校验。 |
| S9 用户可见原始状态码 | low / patch | 详情及成功反馈直接显示lifecycle；改为中文状态，保留后端协议原码。 |
| S10 负责人不显示公开原因 | medium / patch | ManagerEventController授权返回publicCancellationReason，已取消详情模板未渲染；增加纯文本原因并验证HTML不执行，不新增权限/API。 |

S8/S9同一取消组件显示补强；S10为负责人已授权结果展示补强。原实现代理按最小修改修复，只补相关前端验证；既有生产C集成边界和历史判定保留。


### 本轮最终执行证据

本轮确认PR35/37仍open，按已合并PR34的main `4791e6ce19d0ebb70751589c09508bfebaba2c0e`继续2.8，未引入未合并2.7/契约分支。git fetch受网络连接中断影响，通过GitHub API核实main基线与PR状态后，使用本地同一canonical提交整合。原补丁、逐文件副本、保留的stash及依赖目录备份均位于.local/story28-main-sync。快进后恢复补丁，解决epic上下文、sprint、环境恢复脚本3处冲突，同时保留主线容量和2.8取消入口；没有创建B提交或推送。

补充真实EventCapacityService/ClubService与取消服务的两种锁竞争，使用独立报名夹具而非C生产数据。取消先提交后，等待容量请求在同一活动主键锁上串行并拒绝，容量及递补无写入；容量先提交后，旧取消快照冲突，刷新后取消保留新容量、统一失效且单份取消审计。两个新增场景均在放锁前精确确认双方连接、club_event PRIMARY及目标主键。

| 本轮最终检查 | 实际结果 |
| --- | --- |
| 取消专项 | 21/21（MVC8+MySQL13），5组精确锁等待 |
| 主线容量回归 | 23/23，8组精确锁等待 |
| 共享锁审核回归 | 22/22，8组精确锁等待 |
| 前端最终全量 | 13文件168/168，生产构建通过；含复核修复后新增负责人原因回归 |
| 普通后端 | 总326，192通过、134环境条件跳过，失败/错误0 |
| 环境恢复 | 32/32，包含容量及取消共六份脚本真实finally异常路径 |

前端初次无法找到vitest，未视为业务失败或通过；已保留原node_modules目录，并核对相同package-lock SHA256后接入已验证依赖缓存，重跑成功。补强显示前167/167及构建也是实际历史；上述168是显示修复后的最终结果。三路复核完成，Edge/Verification无发现；Blind10项逐项判定见spec。修复中文状态、去Unicode首尾空白的实时码点计数，以及负责人已授权取消活动结果的纯文本公开原因展示（保留换行、HTML不执行）。既有2.6解析协议和未来C适配器字段完整性验证单列延后，不宣称本轮已解决。

原始成功证据：.local/event-cancellation-tests/60c050402e75/{maven.log,summary.json}、.local/event-capacity-tests/cf2eb463849a/{maven.log,summary.json}、.local/event-review-tests/15de7dc5f59b/{maven.log,summary.json}；其余日志在.local/story28-main-sync/{capacity,review,backend,environment,frontend-final,frontend-build-final}.log。JSON保存本轮摘要与源码哈希。取消核心生产代码、会话恢复修复完整保留，V1–V7、C生产报名和A查询源码与本轮main无差异。V8仍是本地提案；本轮确认main迁移到V7，不把早前39远程引用扫描冒充本轮全远程迁移复核，正式合入仍需A/C协调。

完整Story2.8保持in-progress、规格in-review；生产C失效、本人结果/名单/导出、真实Session HTTP、NFR及正式C交叉评审仍未验收。取消/容量适配器均仅用于测试，生产没有完整C取消适配器时首次取消仍409零写入。PR35合并后还需再同步，不声称已整合未合并的关闭报名代码。


### 2026-11-13 HTTP增量复核及独立审计

仅本轮HTTP脚本及环境恢复脚本增量送三路复核，既有2.8生产/前端已复核且本轮哈希不变，不重复审阅旧500KB证据。Verification无缺口发现；其他逐项判定：

| 项 | 判定/路由 | 证据 |
| --- | --- | --- |
| H1 Blind非clean打包 | medium / patch | 新脚本仅package，删除源码后的旧target/classes可进入jar，manifest无法证明排除旧类；改clean package或空输出，随后重跑真实HTTP。 |
| H2 Blind登录会话轮换未验 | low / patch | 原脚本验证CSRF刷新但没有cookie轮换及旧cookie重放；补真实cookie前后比较及匿名旧cookie401，不输出凭据。 |
| H3 Blind跨会话CSRF未验 | low / patch | 无效/过期token不等于别的仍有效会话token；增加合法会话间错配403及完整业务快照。 |
| H4 Blind HTTP伪造身份未验 | low / patch | MVC已有角色/结构验证，当前HTTP仅普通请求；补非ADMIN伪造身份仍403、ADMIN夹带身份字段400，均完整快照不变。 |
| H5 Blind后端清理异常时MySQL分支未验 | medium / patch | 既有环境AST夹具mysql=null，只证明环境恢复，未执行新增独立MySQL清理；补可观察夹具及MySQL失败路径。 |
| H6 Edge非clean打包 | medium / patch | 与H1同根因，独立保留本行判定后合组修复。 |
| I1 主代理发现Oracle启动器误跟踪 | medium / patch | e1203856f881发布成功摘要后CIM仍见Java PID23712，命令行精确归属本run；已清理并撤销成功摘要。Get-Command指向Oracle/javapath入口，真实进程位于JDK/bin/java.exe。原创建HTTP脚本已有java.home解析方案；新脚本需直接启动实际JVM，核对存活/退出及清理，不能只写true。 |

首轮e67130eddd27因测试把真实membership204误写200失败；第二轮HTTP83断言通过但独立进程审计失败，不作为最终通过。保留http-summary-cleanup-failed.json说明原声明已撤销，不覆盖历史为成功。H1/H6合组，其余独立修复，由原实现代理执行，仅改测试脚本，不触碰生产代码。生产C及成功取消HTTP缺口维持既有记录。


### 真实HTTP增量最终执行

主代理独立运行6fcb57a39023，120/120通过；实现代理修复后ad8c96f86bf3同为120/120。清理/环境故障51/51，七个真实环境变量调用前后精确一致，独立CIM核查本任务残留0。H1/H6用每轮全新隔离构建目录解决，H2/H3/H4/H5及I1全部补强通过。e120摘要已撤销，e671/64b失败记录保留；早前两轮启动器导致的残留已精确清理。源码未改，不重复前端/普通后端。范围、命令、hash及剩余边界见取消准备验证最新HTTP节/JSON，完整故事in-progress，规格in-review，不提交推送。


### 2026-11-13 用户授权提交PR（覆盖早期本地限制）

用户明确要求PR35合并后同步复测，无问题则推送PR。本轮已同步main a4c29ced43f5be1b077064c50b3b4e32afd583a8，4处冲突保留关闭与取消双方行为；取消21/21、关闭22/22、容量23/23、审核22/22、前端192/192及构建、普通后端202通过/146条件跳过、HTTP120/120、环境与清理54/54，均无失败。V8扫描41远程引用无冲突，仍作为提案交A/C确认。本规格原冻结块保存当时范围，不再把其中“不推送/不发PR”视为当前授权限制；仍不实现C生产适配器、不操作日常库、不标完整故事done。最新验证见报告/JSON的pr35PublishVerification，交C正式评审。

### 2026-11-13 A明确决定后的文档同步

A已正式将V8分配给Story2.8，PR37为文档不占迁移版本；此前带日期的提案记录保留为历史。V8仅扩公开原因列500→1000及新增event_cancellation_history，V1–V7不可修改。旧CANCELLED缺审计时保留原状态、原因及审核/报名记录，不补造操作者、时间、原因或快照，允许cancellation detail为空。本机3307/club_events只读核查旧CANCELLED为0，A接受该库证据，不外推其他库为0，也不把其他库情况作为准备PR阻断。C生产适配器启用前只读检查取消活动的有效/转正/候补残留，有则先独立可审计治理；V8不改报名数据、不改学生主动取消、不递补。

本次按A要求仅同步当前状态文字及V8文件头，业务代码和SQL执行语句未变，不重跑全量测试或重写旧测试证据。C此前代码复核未发现阻断，待增量文字核对后正式批准；完整Story2.8继续in-progress。统一规则、部署查询和范围见docs/design/event-cancellation-contract.md，无需再次询问A。
