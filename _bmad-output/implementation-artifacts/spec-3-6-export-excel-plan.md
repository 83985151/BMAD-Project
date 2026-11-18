---
title: Story 3.6 完整 Excel 名单实施方案
version: S36-D1
type: feature
created: 2026-11-17
status: in-progress
route: dispatch
baseline_commit: 1264f923ae97b4a03c9362fc585d3929330e52a3
scope: 本地实施准备；未批准、未实施、未验收
---

# Story 3.6 实施方案 S36-D1

<frozen-after-approval>

## Intent

负责人从现有名单面板下载本社团活动完整真实 xlsx，覆盖当前有效、候补和全部保留历史；分页、当前标签不限制文件范围。C集中交付后端、页面、定向测试与证据，A正式评审。此块尚未批准；共同契约需A/B同版一致才启动依赖实施。

## Boundaries & Constraints

沿用BR-03/05/06、S35-D1白名单、顺序、角色/归属、停用可读及取消历史规则。后端每次授权；无业务写入。只读独立RR提取后结束事务，再生成文件。不改既有迁移、不申请新编号、不扩学生资料、管理员名单权限或筛选导出。不提交、推送、建PR、发布评论或其他外部消息，不改故事/sprint状态。

## I/O & Edge-Case Matrix

| 场景 | 预期 |
| --- | --- |
| 本社团负责人 | 完整三组xlsx，元数据/人数与单快照相符 |
| 未认证/错误角色/跨社团 | 401/403/404 JSON，无文件、无名单泄漏 |
| 超过一页/空名单 | 全部记录；空组保留列头、活动说明 |
| 活动取消 | 当前两组零，全部历史、公开原因与失效结果保留 |
| 并发写提交 | 文件各组同一RR；下次下载反映新提交 |
| 生成异常 | 响应提交前500 JSON，不发送损坏200文件 |
| 换号/重登/旧响应 | 身份标记或代际不符时不触发本地保存 |

</frozen-after-approval>

## 1. 基线与来源

指定Clash7890/HTTP1.1 fetch已成功。实际Git：
- origin/main及本工作区HEAD：1264f923ae97b4a03c9362fc585d3929330e52a3，真实merge记录为PR63。
- main第一父/契约批准提交：09fd6266e1ab26a7f7e4a37287d38c72ad16a0cd。
- main第二父/Story3.5实现head：063eac43349ee415a4b9cffce7905277ab70211a。
- merge-base(main,实现head)等于实现head，已确认实际合并祖先，未使用API候选merge SHA。
- 工作区F:/BMAD-C-story36-plan，分支codex/C-story36-export-plan。已检查原入口和F:/BMAD-C-registration-reapply，均有其他任务未跟踪文件；为保护它们新建隔离工作区，没有切换原分支、stash恢复或文件搬移。既有stash保留。

API补核限制：gh不在PATH；通过git credential fill尝试现有认证，未获得可用凭据，未发匿名请求推断私有记录，不输出凭据。因此本次API记录未能独立核验；不存在Git/API矛盾结论，也不以404证明记录不存在。正式基线来自上述实际Git父链。

已读AGENTS.md、GIT_WORKFLOW.md、project-context.md、规划分工、confirmed-business-rules.md、Story3.5/3.6、docs/design/story35-roster-contract-draft.md、spec-3-5-manager-roster.md、名单生产代码及作者/独立证据。S35-D1文档头仍为历史proposal，但批准提交09fd626及spec/交付记录明确A/B同版批准：A为PR62#issuecomment-6915487885，B为PR62#issuecomment-6915723859，固定方案6bb5de2d51528e94baf90e385dc247e7d1232845。不可按旧文档头重新询问Q-15字段。sprint仍记3.5/3.6 backlog，spec3.5为in-review；本阶段不更改或据合并擅称done。

## 2. 现状、复用与缺口

| 能力 | 现有事实及直接复用 | 3.6真正增量 |
| --- | --- | --- |
| 身份/范围 | CLUB_MANAGER；逐请求findMembership；SQL event_id+club_id；停用仍读；401 AUTH_REQUIRED/403 ACCESS_DENIED/404 RESOURCE_NOT_FOUND | 下载路由纳入同一授权、AuthContext和no-store匹配 |
| 字段 | Current和History record精确白名单；username标学生账号；ID/轮次/版本字符串；无姓名/联系方式/内部userId | 文件列映射与元数据，无新学生字段 |
| 分组/顺序 | EFFECTIVE含PROMOTED，registered_at/registration_id ASC；WAITLISTED按wait_seq/registration_id ASC，动态位置；HISTORY按history_id DESC | 在一次快照内取全三组；不能调用分页HTTP反复拼接 |
| 历史 | 每动作一行、全部轮次；本轮起点取REGISTER/REAPPLY；缺旧起点null；只有EVENT_CANCEL披露公开原因 | 文件明确历史身份、原状态/结果及未记录，不输出学生私密原因 |
| 取消/关闭 | 取消当前两组强制零；历史不计当前人数；关闭保留当前；旧残留不通过读取治理 | 文件活动说明及历史列标识，缺旧事件历史不补造 |
| 一致性 | ManagerRosterService拒绝外层事务，只读RR同响应；evaluatedAt为工作开始时刻，非数据库提交水位；分页各自新快照 | 导出专用全量快照DTO/入口、事务结束后生成；现有read只取一个view/page，不能原样当全量接口 |
| 文件/页面 | 无POI依赖、无二进制下载协议；ManagerRoster有身份前/响应/后及代际保护 | 真实xlsx writer、下载HTTP、二进制请求/错误识别、保存及清理 |

## 3. 推荐方案（待相应范围确认）

### 库与处理阶段

推荐固定org.apache.poi:poi-ooxml:6.0.0，XSSFWorkbook生成真实OOXML ZIP；Java17兼容。官方2026-10-22发布、最低JDK17，见[下载](https://poi.apache.org/download.html)及[变更](https://poi.apache.org/changes.html)。不把搜索缓存中的5.4.1当最新；本阶段没有安装或验证Maven依赖。B确认工程引入后在实施时保存effective dependency tree，检查Boot BOM对commons-io/compress/xmlbeans等实际仲裁，确需显式版本协调才补最小管理项，不盲目升级Boot。

读取：抽取ManagerRosterService内部授权/映射复用能力，保留原read行为与外层事务拒绝；新增readExportSnapshot(eventId)一次只读RR、同连接取得归属、activity、summary及全量current/history。Repository抽取共用SELECT/WHERE/ORDER，新增不带分页限制的全量读取；如内部分批，必须同事务同连接、稳定排序，不调用read新开快照。返回不可变数据后释放事务，再由独立writer生成byte[]；不在事务回调里建workbook、不使用活动写锁、无临时持久文件/服务端文件缓存。XSSF内存方案减少临时敏感文件及失败清理面，常规技术拆分由C处理。

大数据不静默截断：单sheet上限（含表头）前自动分为“有效名单2”等续表，保持逻辑顺序；元数据列每组总数和物理sheet范围。当前无已批准最大导出量/性能阈值，功能完整不等于任意规模保证；若目标规模压测显示内存不足，转SXSSF及任务私有临时目录属于具体工程修订，需补失败清理证据，不能偷偷改为截断/异步缓存。此风险不作为本轮额外泛化业务决策。

### 下载接口与失败协议

GET /api/manager/events/{eventId}/registrations/export，不接受query、请求体或客户端clubId/userId/view/page/size/sort。eventId正BIGINT十进制字符串；重复/未知参数或非法ID返回400 INVALID_ROSTER_EXPORT_INPUT。GET不加CSRF，原写操作保留。

成功200，Content-Type application/vnd.openxmlformats-officedocument.spreadsheetml.sheet；Content-Disposition attachment，ASCII filename=roster-{eventId}-{UTC yyyyMMddTHHmmssSSSZ}.xlsx及UTF8 filename*=活动名单-{eventId}-{同时间}.xlsx，不把活动标题/账号插入响应头或路径。时间取快照evaluatedAt，不宣称精确commit时刻。Content-Length为最终字节数；no-store，X-Content-Type-Options:nosniff；沿用X-Auth-Context仅作响应身份标记，不写入文件。

401/403/404沿用既有安全协议；参数400及生成异常500 ROSTER_EXPORT_FAILED使用{code,message,data:null}，未知错误500 INTERNAL_ERROR，不回显SQL/路径/学生信息。必须先完成全部生成/close，再设置成功头及返回byte[]，生成/内存处理异常不得伪装200。传输中断发生在200提交后无法改为JSON，浏览器报下载失败、用户可重新请求；不保证网络必达。日志只记事件ID/失败类别及关联诊断，不记录名单和凭据。

### 工作簿、列与输出策略

固定四类sheet：活动说明、有效名单、候补名单、报名历史（超Excel行上限自动续表）。不按当前标签/页过滤，一次完整导出，普通活动也含历史。当前组学生每人当前记录一行；历史每动作/轮次一行，不能拿历史条数称学生人数。

- 活动说明：eventId、title、lifecycle（中文及代码）、registrationClosed、capacity、publicCancellationReason、effectiveCount、waitlistedCount、历史变更条数、evaluatedAt；注明UTC毫秒、读取时快照、学生账号非学号、历史非当前参与、当前账号非历史姓名快照。
- 有效/候补列严格复用Current全部六字段：报名记录ID(registrationId)、学生账号(studentIdentifier)、轮次(round)、参与状态(participationState)、本轮报名时间(registeredAt)、当前候补位置(waitlistPosition)。有效中的位置空白；PROMOTED标已转正（有效占额）。
- 历史列严格复用History全部十二字段：历史ID、报名记录ID、学生账号、轮次、变更后版本、动作、原状态、结果状态、动作时间、本轮报名时间、是否最新轮次、活动取消公开原因；最新轮次不代表参与有效。
- 状态/动作固定映射“中文（原代码）”，历史toState EVENT_INVALIDATED明确失效；未知代码作为纯文本保留，不误标有效。活动取消说明当前有效/候补均零，历史保留原状态与失效结果，原STUDENT_CANCEL不变且不披露私密原因。
- 所有字符串、ID/轮次/版本、时间都显式STRING及文本格式，不调用setCellFormula、不自动超链接/宏/外部链接；=、+、-、@、制表符/换行开头保持字面文本，不简单加引号污染账号。测试应断言所有用户字段非FORMULA且无外链，包含中文、emoji、前导零、大ID和危险前缀。时间用UTC ISO8601 .SSS Z文本，避免Excel序列/本地时区歧义。null空单元格，说明“空白表示未记录/不适用”，不补造时间。XML不能表示的控制字符用可见转义，保留换行/制表符，说明此编码；超过单元格32767字符则明确生成失败，禁止静默截断。
- 列头中文并附字段key，冻结表头、固定列宽/换行；不根据用户内容生成sheet名。空名单仍四类sheet、列头和活动信息，计数为零。

### 前端

ManagerRoster面板增加“下载完整Excel名单”，提示“含有效、候补及全部历史，不受当前页限制；时间为UTC”。独立下载busy，防重复点击；保留刷新/浏览行为。前auth/me、实际二进制响应标记、后auth/me三次身份匹配及userId/eventId/代际/卸载校验全部通过才创建Blob URL和触发a.download，及时revokeObjectURL；迟到、换号、ABA、缺失标记均丢弃字节并清理。不能直接window.location打开链接绕过检查。

App现有JSON请求封装增加显式二进制模式（默认JSON不变），成功核对MIME和文件名，非2xx先按JSON错误解析，不把错误Blob下载为xlsx；401清理身份并提示重登、403拒绝、404记录不存在或不可访问、500/网络错误提示下载失败可重试，错误不是空名单，不自动重放。下载开始后无法撤销已保存文件，不承诺远程擦除。

## Code Map 与集中任务

以下均为批准后待执行，当前未开始：
- [ ] backend/pom.xml：固定POI依赖及必要仲裁检查。
- [ ] backend/src/main/java/cn/edu/club/registration/application/ManagerRosterService.java、persistence/ManagerRosterRepository.java：共用授权/映射/SQL，全量单RR快照，旧分页行为回归。
- [ ] 同application/ManagerRosterExportService.java（新）：事务外writer及完整字节生成；http/ManagerRosterExportController.java与局部handler（新）：参数、文件头、错误。
- [ ] security/AuthContextFilter.java、registration/http/RegistrationNoStoreFilter.java：只增导出GET范围，含安全层拒绝no-store；不更改原角色策略。
- [ ] frontend/src/App.vue、auth-context.js、components/ManagerRoster.vue及对应测试：二进制封装/上下文与UI。
- [ ] backend/src/test/java/cn/edu/club/registration/ManagerRosterExportHttpMySqlTest.java（新）、writer单测、scripts/Test-ManagerRosterExportHttp.ps1（新）：复用Test-ManagerRosterHttp.ps1隔离生命周期，不改旧证据。
- [ ] README.md、docs/story36-export-local-results.md及docs/verification/C-story36-export/：集中交付证据、失败与复测、源哈希、AC映射、环境恢复及限制。正式评审C→A，作者修复由A复核；B只协调共享工程依赖。

默认复用V1–V10现有表，不新增迁移。只有实际EXPLAIN/目标规模证明索引确需增加才向B给出SQL、规模、Rows/Extra、开销和最小迁移理由，版本由协调决定；不修改历史迁移，不预占编号。无学生资料或快照表新增需求。

## 验收矩阵与证据边界

统一Given/When/Then：给定以下数据/状态，执行真实下载并解析工作簿，得到对应结果。当前所有3.6新增验证均NOT_RUN。

| AC/场景 | 作者定向补证 | 后续独立复核/真人 |
| --- | --- | --- |
| AC1/4、NFR004：真实HTTP授权 | 隔离Boot+Session：匿名/撤销401，学生/ADMIN403，未分配/跨club/不存在404，本社团200；伪造query400，归属变化下一请求、停用仍读；所有拒绝无文件/名单且no-store；下载头及精确白名单 | 独立在固定head重验新路由关键矩阵，不将旧名单HTTP当新下载授权通过 |
| AC1/2完整性 | 每当前组和历史均超过页面20及至少两页；停在第2页/不同标签下载，对比同快照DB完整ID多重集、数量、稳定顺序、候补空洞、轮次；解析实际HTTP字节不是只测writer | 独立复核集合/排序断言与样本；真人确认文件可打开、列可理解 |
| AC3空/文本/时间 | 空仍完整合法xlsx；中文/emoji/前导零/大ID/各危险前缀、控制字符/毫秒/null；解析cell类型和zip内公式/外链，日期精确值 | 真人Excel或约定软件打开无修复提示，字面危险文本不执行；记录软件版本，不用jsdom替代 |
| AC6、3.4AC6导出子项 | 真实管理员取消混合有效/转正/候补；当前零，历史原状态→失效，公开原因；学生已取消独立、旧缺历史不补造；关闭仍保留当前 | 独立复核解析及DB对应；不据此标整3.4完成 |
| AC5并发快照 | 真实MySQL首读建RR后探针暂停，另一连接真实取消/递补或活动取消提交，释放后旧文件全部组/总数一致、新下载见新状态；确认readonly/RR/non-autocommit、零写入及无活动写锁等待 | 独立复核同步点/连接证据，不能用mock或只验注解替代 |
| AC5生成/传输失败 | writer输出故障注入在响应提交前500 JSON、无附件/部分xlsx；成功byte[]可解析；确认事务先结束、无数据库写入、资源close；前端模拟断流/非xlsx拒绝保存 | 独立复核失败注入确到生成链路，不改生产协议暴露故障开关 |
| 页面下载与提示 | 受影响组件/请求封装、二进制/JSON、双击/切页/卸载/换号/同号重登/ABA/迟到；Blob URL清理；定向旧名单回归及build | 真实浏览器下载/取消活动/失败提示/跨标签身份切换；A真人验收，不冒充自动化已覆盖 |
| NFR005/规模 | README命令可用及核心自动化证据；记录依赖树/内存/数据量/时长用于风险观察 | 没有批准导出性能阈值不宣称性能NFR通过；Q14继续暂停NOT_RUN，与导出功能分离 |

直接引用旧证据（在063eac43349ee415a4b9cffce7905277ab70211a可达）：docs/story35-manager-roster-local-results.md；docs/verification/C-story35-manager-roster-http/{summary.json,explain.json,maven-output.txt}；docs/verification/C-story35-manager-roster/{independent-review-result.json,independent-http-summary.json,source-hashes.json,frontend-final-tests.txt,frontend-build.txt}。作者HTTP11方法15执行、受影响前端98项及build，独立HTTP15执行/名单组件15项分别记录，不累加。覆盖旧字段/排序/历史/真实业务联动/RR，足以复用这些基础结论；新全量提取、文件和下载链路仍须上表定向验证。

旧全量前端8失败在精确基线同名复现，见baseline-failure-summary.json和frontend-baseline-final.txt，不宣称全绿、不在本轮顺便修旧测试。容量/取消算法、3.4AC3 EXPAND/SHRINK及首次失败只引用原证据，不重跑/搬移/发布。当前未跑全量、未启动数据库或测试进程。

后续验证隔离：F盘任务目录创建独立MySQL8.4实例/专属schema/端口及Boot；目标连接启动前断言任务身份、端口、schema，拒绝日常3307/club_events；凭据不入日志。新空库应用完整迁移链。Maven始终同时-gs/-s指向tools/maven-central-settings.xml，参考scripts/verify.ps1但不默认调用其全量流程。finally只停止任务记录PID且核对路径/命令行，检查Boot/MySQL进程、监听端口、任务临时文件及环境变量未定义/空/非空三态恢复，保留失败原始日志与修正后结果；不广杀java/mysqld、不清理他人实例或stash。

## Open Questions：一次协调正文（未发送）

以下正文可一次同时转发A/B。技术内部类拆分、普通样式、测试方法数量由C处理，不请求逐项团队决定。

> A、B好：请核对C的Story3.6方案S36-D1。本轮仅本地准备，未实现、未提交推送或发布。本版实际main为1264f923ae97b4a03c9362fc585d3929330e52a3；Story3.5 head 063eac43349ee415a4b9cffce7905277ab70211a已由PR63实际父链确认合并。S35-D1既定学生账号/白名单、分组顺序、权限及历史披露直接沿用，不重新征求。
>
> 【请A确认：业务/页面增量 A1】推荐负责人名单面板统一“下载完整Excel名单”，无筛选导出；普通/关闭/取消活动均下载活动说明、有效、候补、报名历史四类sheet。不限当前标签或页，历史每动作一行，历史不是当前参与；取消活动当前两组零但历史必须保留。列完整沿用S35-D1，标题学生账号、缺失值留空说明；状态中文带代码、时间UTC毫秒文本。请确认此文件组织、页面提示及真人打开验收口径，或一次列明差异。既定隐私边界不扩展，非请求新增姓名/学号/私密原因。
>
> 【请B确认：工程与共享入口增量 B1】推荐org.apache.poi:poi-ooxml:6.0.0（Java17），实施核对Boot实际传递依赖仲裁；新增GET /api/manager/events/{eventId}/registrations/export，无query/body，成功xlsx附件、固定安全文件名、最终字节长度，参数400 INVALID_ROSTER_EXPORT_INPUT，生成失败500 ROSTER_EXPORT_FAILED JSON；401/403/404沿用现有安全层。扩大AuthContext/no-store匹配和前端二进制请求支持，旧JSON默认行为不变；不改活动写服务、共享写端口或旧迁移，无新编号申请。请确认路由/错误码无冲突及工程影响；如有实际冲突请一次给固定依据和建议替代。
>
> 【请A/B共同确认：同版共享契约 J1】导出一次授权、独立只读RR，以同一连接取活动/人数/全部三组并固定为不可变快照，结束事务再生成；不调用分页HTTP拼接，不在活动名额锁内生成。文件为读取时快照，evaluatedAt不是精确commit水位；并发提交可能在下一次下载体现，不承诺下载完成时实时状态。继承在途请求可完成及下一请求重新归属授权规则。生成提交前失败返回JSON不发损坏200，已提交后的网络中断仅提示重试。危险文本用显式STRING且无公式/外链；不自动截断或补造历史。请双方明确回复“S36-D1 J1同意”或集中列差异；需两人都回复且口径一致后，才启动依赖实现。
>
> C统一实现页面/后端/定向验证与证据，A正式评审并复核修复，B仅实际共享工程依赖协调，不增加B代码评审。已合并名单基础证据直接引用，仅补下载路由、全量文件、并发文件快照、失败和浏览器保存缺口；真实事务/队列/并发用隔离MySQL、项目Maven -gs/-s，不碰日常库。3.4AC6只补导出子项，Q14保持NOT_RUN，不标任何故事done。请按A1、B1、J1回复同版本；如已有不同正式决定，提供固定来源与精确差异。

## 启动条件与本阶段状态

收到A对A1、B对B1、A与B分别对同版J1一致决定后，把决定和固定来源写入本spec，再进入依赖实施。不同意见先统一版本再双方确认，不以一人回复、超时或方案文本代替共同决定。用户本轮只授权准备；上述决定到齐后仍按用户后续实施指令启动，不把本阶段默认为实施授权。

不可逆项：当前只有本地文档与分支，无数据库/外部副作用；未来迁移若确需另协调。Footprint见Code Map。方案自查已覆盖六AC与具体缺口；仍有上述共享决定，因此保持draft，不能ready-for-dev，更不能done。长说明作为同一用户目标的证据/协调附件保留，按用户要求完整交付，不拆成独立功能或额外审批流。

## Implementation Notes

尚未实施。bmad-build已执行render并读取workflow、step01、step02和spec模板；按用户限定停止于本地准备与未决决定汇总，不进入实现/发布步骤。未跑产品测试；未改正式故事、迁移或状态文件。

## Spec Change Log

## Review Triage Log

## Verification

本阶段仅Git父链/工作区及文档引用检查；3.6所有产品验收NOT_RUN。后续命令示例：mvn.cmd -gs F:/BMAD-C-story36-plan/tools/maven-central-settings.xml -s F:/BMAD-C-story36-plan/tools/maven-central-settings.xml -Dtest=ManagerRosterExportHttpMySqlTest test（由隔离运行器传入其环境，不能直接指向日常库）；前端仅运行变更涉及测试及npm.cmd run build。生成/HTTP测试必须实际执行后记录结果，不预填通过数量。

## 2026-11-17 实施授权与当前事实（覆盖历史准备阶段状态）

用户已明确确认PR64的S36-D1获A/B同版确认，并授权完整实施、修复、定向测试及本地保存；不重复征求A1/B1/J1。PR64实际Git合并10089ebf2b932293b241d9f1728054f17c10f0e1，父为1264f923ae97b4a03c9362fc585d3929330e52a3及c300e296302e0dcba15e74a11f2df6423e0b7a87，方案提交为实际祖先。实施基线为10089ebf2b932293b241d9f1728054f17c10f0e1（上方baseline_commit保留原准备历史）。工作区F:/BMAD-C-story36-plan，分支codex/C-story36-export。上文Open Questions为历史协调正文，A1/B1/J1均由用户确认已解决，不作为现时阻断。现阶段集中实施全部Code Map任务和验收矩阵，禁止提交、推送、建PR、评论、Approve、合并；保护其他任务及stash，不改正式故事或sprint状态、不标done。

用户补充冻结边界：页面提示精确为“含有效、候补及全部历史，不受当前页限制；时间为 UTC。”。四类sheet且超行上限续表不截断；同一独立只读RR连接完整不可变快照、事务结束后生成；前端身份标记/代际/活动上下文匹配才保存。采用已批准POI6方案并留实际Boot依赖仲裁证据；真实MySQL隔离验证及Maven项目-gs/-s。实际HTTP下载xlsx须尝试在真实桌面表格软件打开并记录版本、无修复提示/中文/续表/空值/时间/危险文本结果；无法执行项明确NOT_RUN及人工步骤，不能以单测替代。后续独立复核与作者验证分开，Q14 NOT_RUN。所有写入/运行工具对F:/BMAD-C-story36-plan需require_escalated，默认cwd仍F:/BMAD-Project，不可误写其他工作区。

context文件（实施前加载）：AGENTS.md、GIT_WORKFLOW.md、project-context.md、_bmad-output/planning-artifacts/club-event-registration/分工.md、confirmed-business-rules.md（同规划目录）、stories/3-5-view-registration-roster.md及3-6-export-excel-roster.md、docs/design/story35-roster-contract-draft.md。允许加载本机computer-use技能并用CUA完成桌面文件验证。历史已批准frozen块保持原样，当前授权以本节与用户指令为准。
