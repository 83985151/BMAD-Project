# Story 2.8：B 本地取消准备验证

## 当前状态补记：A确认V8与历史数据规则（2026-11-13）

以下原有日期段落及测试结果保留为历史，不将“本地提案/待A/C分配”沿用为当前状态。A已正式将V8分配给Story2.8，用于公开原因列500→1000及独立追加取消审计；V1–V7不改。V8 SQL本次仅更新文件头注释，执行语句不变，未重跑全量或追加业务测试通过计数。

A明确：旧CANCELLED记录保留原状态、原因及审核/报名数据；V8不虚构回填，缺少cancellation detail允许如实为空，重复读取不产生新取消。B本机3307/club_events只读核查旧CANCELLED为0，仅代表该库，A已接受；其他开发/共享库未知不构成本次准备PR阻断。C生产适配器启用前须在目标库只读检查取消活动下EFFECTIVE/PROMOTED/WAITLISTED残留，有则单独可审计治理，不能由V8改报名数据或触发递补。规则及查询见[取消契约](../design/event-cancellation-contract.md)。

C已评论独立复核和相关测试通过、未发现代码阻断，待本次文字同步后正式批准；这不等于完整Story2.8验收。生产失效适配器、本人结果/名单/导出及联合验收仍未完成，故事保持in-progress。

## 历史实施与验证记录

2026-11-12 在 feat/B-take-down-event 实施。规格为 `_bmad-output/implementation-artifacts/spec-2-8-take-down-event-preparation.md`；冻结意图块保持原文。仅完成 B 页面、接口、事务协作和测试准备；故事仍为 in-progress，未提交、推送或创建 PR，未取得 C 交叉评审。

## 已实现

管理员最小已发布队列、活动详情及原取消结果，条件快照取消；Session/CSRF、可信ADMIN授权、严格JSON（重复字段/尾随JSON也拒绝）、Unicode首尾空白及1–1000码点原因、未知状态拒绝。仅PUBLISHED→CANCELLED，不受手动关闭、已截止或社团停用限制。合法已取消重复请求只读返回原原因，不要求C适配器，不重复审计。

B新增 EventCancellationRegistrationPort，生产无实现；缺少或多于一个实现首次取消返回409 EVENT_CANCELLATION_DEPENDENCY_NOT_READY，零写入。真实失效归C所有，本次仅test源内适配器操作独立 cancellation_fixture / cancellation_fixture_history，不操作C生产表。活动主键锁、条件状态/公开原因更新、端口失效、取消审计、结果读取在非只读READ_COMMITTED事务内，四阶段注入失败全部回滚。EventCreationRepository增加Spring元数据和实际绑定连接/自动提交/隔离级别守卫。

V8取消审计是本地提案；V7动作限制保持APPROVE/REJECT，取消单独CANCEL、可信操作者、UTC毫秒时间、公开原因和处理前快照，活动ID唯一。落文件前已查远程main迁移止于V7；后续fetch全部远程分支并复核37个remote refs，未发现V8及以后迁移。main=0bfccab94520017c8dfafee48d3ed3bfe943545f。合入前仍须A/C协调版本，未宣称获批。

页面显示不可恢复及全部有效/转正/候补失效影响；文本插值展示内容和原因，显示北京时间毫秒。15秒超时和未知结果仅显式核实，无自动重放；sessionStorage按账号保存活动ID，不保存原因。卸载中止等待并忽略迟到结果，App还在fetch和JSON解析后复核当前账号，旧401不能清掉新身份。

## 先前运行结果（最终接续结果见末节）

| 检查 | 实际结果 |
| --- | --- |
| Test-EventCancellation.ps1，独立MySQL8.4.13、V1–V8 | MVC 7 + MySQL 9 = 16通过，0失败/错误/跳过 |
| 取消专项回滚 | 活动写、报名夹具写、审计写、最终结果读取四阶段全回滚 |
| 精确活动PRIMARY锁等待 | 取消先报名、报名先取消、不同原因并发取消3场景；双方连接、相同主键、WAITING/GRANTED均于放锁前确认 |
| Test-EventReview.ps1，共享活动锁守卫回归 | 22通过，0失败/错误/跳过；8场景精确锁等待 |
| 普通mvn test | 总285；170通过，115环境门控跳过，0失败/错误 |
| Vue / Vitest | 10文件122通过，含取消组件14和取消App5 |
| Vite生产构建 | 通过，18模块 |
| 前端依赖与源快照 | package-lock SHA256一致，全部src及package文件逐文件SHA256一致 |
| 保护范围 | V1–V7与C生产registration目录git diff为空；A学生查询未修改；无2.6/2.7代码；任务实例端口已关闭 |

普通后端跳过项独立列出：AccountDatabaseMySqlTest 12、ClubManagementMySqlTest 15、EventCancellationMySqlTest 9、EventCreationMySqlTest 17、EventLockMySqlTest 12、EventReviewMySqlTest 12、RegistrationStorageMySqlTest 11、RegistrationWriteMySqlTest 27。取消9和审核12随后/另外在各自专项隔离实例实际通过，仍不将普通运行的跳过项改写为通过。

取消通过的私有原始证据：`.local/event-cancellation-tests/64715e76a87c/{maven.log,summary.json}`；审核回归 `.local/event-review-tests/4db1bd6b7d70/`；普通后端、Vue和构建日志分别是 `.local/event-cancellation-tests/{backend-regression-final.log,frontend.log,frontend-build.log}`。公开脱敏机器可读结果见 [JSON](event-cancellation-preparation.json)，数据库随机名替换为isolated_test_schema，连接ID及目标主键保留。

首轮失败如实保留在.local：0ed0a6af4029为测试适配器JDK代理取具体类失败，改用CGLIB；d5cdbe1d1876为夹具密码摘要不满足真实V2约束，改为随机BCrypt；补强前61c9b77dd03c重跑全过（最终列宽边界补强见末节）。首轮Vue因新增页面读取导致旧固定次数mock少一条响应，已在仅测试身份反馈的测试中stub新组件，并新增真实取消App集成测试。未把这些失败报告计为通过。

## 复现

```powershell
# 仓库根；所有命令仅使用显式新建随机测试数据目录
$env:TEMP='<可写任务临时目录>'
$env:TMP=$env:TEMP
$env:MAVEN_OPTS="-Djava.io.tmpdir=$env:TEMP"
./scripts/Test-EventCancellation.ps1 -MySqlHome '<MySQL8.4程序目录>' -MavenRepository '<已缓存Maven仓库>' -Offline
./scripts/Test-EventReview.ps1 -MySqlHome '<MySQL8.4程序目录>' -MavenRepository '<已缓存Maven仓库>' -Offline
mvn.cmd -o -gs tools/maven-central-settings.xml -s tools/maven-central-settings.xml '-Dmaven.repo.local=<已缓存Maven仓库>' -f backend/pom.xml test
# frontend或同锁且源文件哈希一致的独立依赖快照
npm.cmd test
npm.cmd run build
```

## 未完成边界与风险

C生产失效适配器、真实报名历史/本人结果/名单/导出集成均未实现；不把fixture的EFFECTIVE/PROMOTED/WAITLISTED失效证明为C生产集成。C适配器必须MANDATORY、同数据源同连接、活动先锁，不能REQUIRES_NEW或异步，并需用生产报名数据再次验证连接、回滚及竞争。接口注解与调用前后连接检查不能代替未来适配器内部的实现评审。

本地基线不含A的学生查询。只读检查远程discovery/detail分支StudentEventQueryRepository的列表/搜索/详情均有PUBLISHED过滤；本次不修改、不合入A代码，没有运行取消后学生公开查询HTTP端到端测试。整合时须验证CANCELLED不公开，本人结果仅走C授权历史。

本轮安全证据来自MockMvc+Spring Security，不声称执行了取消专用真实Session HTTP登录验收；未操作日常数据库，没有项目级P95/NFR验收。Flyway打印对MySQL8.4的兼容性提醒（当前已选依赖），本机8.4.13实际迁移通过；没有为此升级依赖。V8版本、C接入和C交叉评审仍待后续，整条故事不标done。


### 本地复核修复：活动公开原因列宽

复核发现V3原活动原因列为VARCHAR(500)，先前小原因用例未覆盖501–1000范围；本次仅在新增V8追加ALTER扩为VARCHAR(1000)，不改V3。新增真实MySQL用例对1000个中文BMP字符、1000个emoji分别取消成功，活动与审计完整相等，CHAR_LENGTH=1000、UTF8字节数分别3000/4000；1001在首次和已取消重复请求均拒绝且零写入。最新取消16/16通过实例为64715e76a87c，三组锁证据已刷新。早前61c9b77dd03c的15/15为补强前记录，保留原日志而不冒充最终边界验证。普通最终回归总285、170通过、115环境跳过；审核22/22发生在本次列宽补强前，仍用于共享锁守卫回归，不宣称重跑过审核。测试清理仅操作活动/审计和独立报名夹具，不触碰C的报名表。

## 2026-11-12 接续修复后的最终验证

本次补齐原待修复项：409恢复标记跨重入保留至显式核实；同账号新身份对象的旧401/JSON不能清除身份或覆盖结果；旧读取错误在成功读取后清理且不清除未知结果提示；确认区域命名、确认焦点和返回原因焦点；新增非管理员GET拒绝、未知后CANCELLED原原因、409后最新PUBLISHED token回归。专项验证器MVC期望数随新增测试改为8。

为保留未提交工作，在`.local/story28-validation`以main `06c89434c58ef875a94649c9952c6b20123a517e`建立独立整合验证副本，应用B补丁并保留A学生列表/详情。副本全量验证后，已备份原工作区并快进实际2.8分支至同一main，恢复全部B修改，四处冲突采用已验证内容。所有变更源码与测试SHA256与验证副本完全一致，因此无需为复制相同字节重复跑全套。原提交/暂存内容有备份，修改未丢失；未创建本地提交或推送。JSON保留快进前原B源摘要与最终整合源摘要，最新源摘要对应当前实际分支。

| 本次检查 | 结果 |
| --- | --- |
| 取消隔离专项 | 17/17（MVC8、MySQL9），0失败/错误/跳过，3组精确主键等待 |
| 共享锁审核隔离回归 | 22/22，0失败/错误/跳过，8组精确主键等待 |
| 前端全量与构建 | 12文件137/137；取消组件20项、App8项，构建通过 |
| 普通后端全量 | 总299，181通过、118环境条件跳过，0失败/错误 |
| 进程环境恢复 | 29/29，含5份脚本真实finally异常，新增取消专项脚本 |
| 保护范围 | V1–V7、C生产registration与main无差异；A学生列表/详情未改；不带2.6/2.7 |

本次原始证据位于整合工作区`.local/`：`event-cancellation-tests/d05ba9b80183/{maven.log,summary.json}`、`event-review-tests/1be8268cc8be/{maven.log,summary.json}`、`cancellation.log`、`review-regression.log`、`frontend.log`、`frontend-build.log`、`backend.log`、`environment.log`。早前16/122及旧后端数量是历史，不冒充本次通过。环境恢复最初基础26项也通过，扩展取消脚本后实际29项再通过。所有MySQL进程由各自脚本创建和关闭，未运行日常应用或升级日常库。

三路独立审阅已完成；新增数目校验问题修复，原有上下文和请求资源策略仍按既有记录延后。39个远程引用扫描未发现V8及以后迁移占用，仍须A/C协调；V8在正常Flyway目录，注释不是禁用开关，本次仅在随机新库应用。

B侧修复和主线兼容复测完成，完整Story2.8仍in-progress。C生产失效适配器、真实本人结果/名单/导出、取消后的A公开查询HTTP、真实Session登录流程及NFR未验收；本次没有对这些缺口新增通过声明。

## 2026-11-13 公开查询 MVC 与 MySQL 联调补强

在等待C接入期间，只新增B侧测试，复用现有A学生列表/搜索/详情控制器、真实事务服务和隔离MySQL；未修改A生产查询或C生产报名代码。测试以测试身份调用standalone MockMvc，不代表真实网络、Session登录或CSRF全链路验收。取消端口仍使用独立报名夹具。

新增两项：取消提交后，目标活动从列表、标题搜索、社团名搜索和详情隐藏，详情404与不存在活动一致；每页1条的跨页内容、总数及页数同步更新，其他已关闭/过期的已发布活动仍可查询。取消目标为未截止且未手动关闭的已发布活动；重复取消保留原原因且不新增审计。夹具失效写入后故障时，活动仍公开，报名夹具各记录ID/状态/原因与原始快照完全相等，报名历史和取消审计均为零。

取消专项19/19（MVC8+MySQL11），0失败/错误/跳过；三组精确活动主键锁等待仍通过。普通后端总301，181通过、120环境门控跳过，0失败/错误。前端未变，本轮未重跑前端；上一轮137/137及构建记录保留历史日期。

首轮新增两项曾因测试消息转换器错误返回400；修复为UTF-8字符串转换器后接Jackson转换器后，专项全量通过。失败日志保留为`.local/story28-public-query/run.log`；最终成功原始证据为`.local/event-cancellation-tests/25e76978f63e/{maven.log,summary.json}`、`.local/story28-public-query/run-fixed.log`及`backend.log`。三路独立审阅中Edge/Verification无发现；Blind提出的分页、开放活动、社团搜索和完整回滚快照四项覆盖建议均已补齐并实测。

本次关闭的是公开查询MVC+真实MySQL验证缺口；真实Session HTTP、C生产失效/本人结果/名单/导出和NFR仍待验收，故事保持in-progress。未提交、推送或更改PR34/35。


## 2026-11-13 PR34主线整合与容量/取消竞争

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


## 2026-11-13 真实Session/CSRF HTTP拒绝边界（最终独立复测）

本轮新增scripts/Test-EventCancellationHttp.ps1，在全新隔离构建目录复制并核验当前生产源码manifest，package后使用该新jar。初始化工具使用同哈希jar；直接从java.home下JDK/bin/java.exe启动实际JVM，记录Process/PID/启动时间，避免Oracle javapath启动器提前退出导致误判。真实MySQL8.4.13只在新目录、随机端口启动，核对@@datadir后初始化V1–V8，不升级日常数据库。真实HTTP完成三角色登录、管理员建社团/分配负责人、负责人创建活动、管理员审核发布。唯一账号SQL夹具fixture_admin复制开发管理员摘要，只用于真实停用接口；不安装C适配器或写报名表。

最终主代理独立复测120/120项检查通过；实现代理修复后同样120/120，两轮分别新建隔离实例。每次拒绝后比较club_event、event_review_history、event_cancellation_history、registration_current/history/request/queue七张表全部列的有序完整快照（不包含账号凭据），范围是活动/报名/相关审计不变，账号停用/启用及测试准备本身是预期写入。

| HTTP边界 | 实际结果 |
| --- | --- |
| 登录会话 | 真实cookie登录、JSESSIONID轮换、登录后取得新CSRF；旧cookie重放401 |
| 角色 | 匿名队列/详情及携带自己CSRF的写入401；学生/负责人读取及合法CSRF写入403 |
| CSRF | 管理员缺失、错误、登录前旧token、另一有效会话token均403，业务快照不变 |
| 伪造身份 | 学生/负责人携带ADMIN及操作者字段仍403；管理员夹带这些额外字段400，业务快照不变 |
| 依赖未就绪 | ADMIN正确CSRF及If-Match首次、重复请求均409/EVENT_CANCELLATION_DEPENDENCY_NOT_READY；活动仍PUBLISHED，学生详情200 |
| 会话撤销 | 真实另一管理员停用账号；两份此前可用的独立会话分别GET/携旧CSRF的POST均401/AUTH_REQUIRED；第三份旧会话在重新启用后首次使用仍401 |
| 新会话与登出 | 重新登录GET200、合法写请求仍409零写入；登出204，后续GET401，旧CSRF写请求明确拒绝 |
| 清理及恢复 | 51/51故障检查；调用前后七个真实环境变量null/空串/原值精确一致；独立CIM核查本任务各运行Java/MySQL残留0 |

环境故障51项包括保留的35项及新增16项：后端清理失败仍尝试MySQL、MySQL失败仍恢复环境、保留原测试错误、过期进程句柄被独立PID/启动时间核查拒绝。不靠清理标志硬编码通过。

运行命令：
```powershell
./scripts/Test-EventCancellationHttp.ps1 -MySqlHome '<MySQL8.4程序目录>' -MavenRepository '<本机缓存>' -Offline
./scripts/Test-ProcessEnvironmentRestore.ps1
```

最终主代理证据.local/event-cancellation-http-tests/6fcb57a39023/{http-summary.json,build.log,backend.log}；实现代理修复后证据ad8c96f86bf3。主代理实际环境故障日志.local/story28-http-security/environment-final.log，独立审计independent-audit.json，复核diff在同目录。JSON记录最终源码manifest与jar哈希、检查名及明确范围，不含cookie、CSRF或密码。生产源码/旧迁移与本轮前哈希完全一致，本轮未重跑前端或普通后端；上一轮168和192/134保留原日期与范围，不冒充本轮新执行。

保留失败证据：e67130eddd27因测试将membership真实204误写200停止，无成功摘要；e1203856f881虽然83条HTTP断言通过，但独立CIM发现实际JVM仍在，成功摘要已撤销改存http-summary-cleanup-failed.json，不作为最终通过。两轮均受Oracle启动器跟踪问题影响，主代理已按精确run命令行分别清理其Java残留。64b9422c290c因离线缺clean插件在构建阶段失败，无成功摘要；最终使用每轮全新目录排除旧编译产物。三路复核发现的六项（非clean重复来源分别记录）及独立发现的进程问题全部补强并复测，未把失败轮改写成成功。

本次通过的是“真实Session/CSRF与拒绝边界HTTP”，不是成功取消全链路。成功取消、真实C生产失效、本人结果/名单/导出、成功取消后公开隐藏HTTP和NFR仍未完成；public_query_http_integration_verified继续false。完整Story2.8保持in-progress、规格in-review；未提交/推送/创建PR，日常数据库未操作。


## 2026-11-13 PR35合并后同步与提交评审复测

用户已明确授权同步并复测后提交、推送和创建PR，取代早期仅本地限制；本次交付仍只覆盖B侧准备，完整故事不标done。已核实PR35合并提交`a4c29ced43f5be1b077064c50b3b4e32afd583a8`，备份全部本地修改（含HTTP脚本）后快进到该main，恢复补丁并解决4处冲突。保留2.6容量、2.7关闭及2.8取消入口；异常Advice同时覆盖关闭与取消，环境恢复同时验证8份脚本。未复制未合并的C契约或生产适配器。

本轮实际复测：取消21/21及5组精确活动锁等待；关闭报名22/22及10组等待；容量23/23及8组等待；审核22/22及8组等待；前端14文件192/192、生产构建通过；普通后端总348，202通过、146环境条件跳过，0失败/错误；真实HTTP拒绝边界120/120；环境及清理故障54/54（8份脚本+既有4组清理回归）。独立CIM确认HTTP运行Java/MySQL残留0。旧168/192及51等是前轮历史，不作为本次主线整合结果。

成功证据：取消757f86072292、关闭7c5aa8565852、容量e4138e61ce3e、审核f2a25242d7d5、HTTP0af555426e2d，各自.local专项目录保留summary及原始日志；其他日志位于.local/story28-pr-publish。JSON的pr35PublishVerification为本轮最新快照，HTTP记录的是带未提交B补丁的main基线及逐文件源码hash，不把基线SHA误称最终PR head。

合并前迁移核对：已fetch后扫描41个origin远程引用，未发现V8及以后迁移，当前main止于V7。V8取消审计和原因列扩至1000字符仍以提案随PR供A/C协调；扫描不能涵盖未推送分支，不声明已获正式版本分配。V8位于正常Flyway目录，启动本分支会迁移配置库，本轮只在随机新隔离库执行，未启动日常应用或升级日常数据库。

A查询、C生产报名及V1–V7与本轮main无差异；没有唯一生产C取消适配器时首次取消409零写入。成功取消HTTP、C生产失效/本人结果/名单/导出、NFR及正式C评审仍待完成。PR按B侧准备交C评审，不是完整Story2.8验收。
