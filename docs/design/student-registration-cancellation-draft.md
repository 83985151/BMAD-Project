---
version: S33-D3
status: proposal-pending-A-B-review
updated: 2026-11-16
---
# C｜Story3.3｜学生取消统一协议草案 S33-D3

本文给出一套推荐方案，不是团队已批准的新决定；仅准备文档，未实施、提交或发送协调消息。调查main为db0716aca42cd79e79b03adc5c5ce53667008610；工作区HEAD9461757781ef966b017a4341bf2174119f2c97b1为其祖先。现有S32-P1、文档分支、证据及stash原地保留。

## 1 已确认规则与来源

[Story3.3](../../_bmad-output/planning-artifacts/club-event-registration/stories/3-3-cancel-and-promote.md) AC1–AC8和[BR02–06](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md)直接沿用：EFFECTIVE/PROMOTED占额；候补取消不释放有效名额；PUBLISHED且服务器now<deadline可本人取消，手动关闭或社团停用不阻止合规取消；关闭不递补；活动取消拒绝学生取消；真实重报重新排队、不恢复旧优先权。

Q-13按[A对S32-D2的正式决定](https://github.com/83985151/BMAD-Project/pull/55#pullrequestreview-5909134536)：活动锁内分配持久wait_seq，递补按当前WAITLISTED的wait_seq升序，动态位置仅当前候补计数，允许空洞。不得重新按客户端时间排序。

[PR37 A最终决定](https://github.com/83985151/BMAD-Project/pull/37#pullrequestreview-5885946882)、[B回复](https://github.com/83985151/BMAD-Project/pull/37#issuecomment-6843029549)及[容量契约](registration-capacity-contract.md)已固定自动PROMOTE：executor_type=SYSTEM、operator_user_id为真实上游触发者（本场景学生）、trigger_source=STUDENT_CANCEL；每次转正version+1、恰追加一条历史，保留ID/轮次/wait_seq/REGISTER关联。不因为字段允许NULL而另解审计含义。

STUDENT_CANCEL自身的version+1、历史一条、真实学生操作者、executor_type/trigger_source均NULL、原因规范化及本草案HTTP/幂等优先级，是本次待确认提案，不能套用EVENT_CANCEL或PROMOTE决定宣称已确认。

## 2 请求和持久化：唯一推荐方案

POST /api/events/{eventId}/registrations/cancel，服务端CurrentUser STUDENT，Session+CSRF，no-store。只接受requestId、expectedRound、expectedVersion、可选reason；轮次/版本是无前导零的正BIGINT十进制字符串。requestId沿既有报名格式：非空白、合法Unicode、UTF-8长度1–128字节，不trim、不改大小写，二进制精确匹配；页面每个新取消意图生成UUID，仅恢复同意图时重用。

reason可省略或null；字符串去Unicode首尾空白，空串归null，最多1000个Unicode码点，拒绝非法代理项。缺少/null/空白原因规范化为同一null；JSON字段顺序不参与比较。相同参数指同活动、同expectedRound/Version及规范化reason。拒绝空对象、缺必填、未知/重复键、错误类型、额外顶层JSON及尾随垃圾，400且零业务写入；媒体类型非application/json返回415。

requestId必要：用于区分取消意图、重启后恢复及同键异参，不能只凭当前CANCELLED判断。本方案申请新增独立表registration_cancellation_request，不放内存、不复用REGISTER关联表、不改V4/V9；B已分配V10__registration_cancellation_request.sql，仅用于取消receipt表。本轮只登记，不创建SQL文件、不修改V1–V9、不夹带其他结构变化、不升级日常库。

建议字段与约束：
- user_id BIGINT NOT NULL、request_id VARBINARY(128) NOT NULL，联合主键(user_id,request_id)。这是取消动作内、每个学生跨活动跨轮次的唯一键；与REGISTER命名空间分离，复用同字符串不影响原报名关联。
- event_id BIGINT NOT NULL、registration_id BIGINT NOT NULL、expected_round BIGINT NOT NULL、expected_version BIGINT NOT NULL、reason_normalized TEXT NULL、cancelled_version BIGINT NOT NULL、cancel_history_id BIGINT NOT NULL、completed_at DATETIME(3) NOT NULL。除规范化原因可NULL外，各receipt字段均必填。所有ID/数字必须正数，cancelled_version=expected_version+1且防BIGINT溢出。
- UNIQUE(registration_id,expected_round)，每轮至多一份成功取消意图；UNIQUE(cancel_history_id)。复合外键(registration_id,event_id,user_id)引用V4已有uq_reg_current_identity；cancel_history_id引用history主键；event/user经复合身份约束及必要外键保留ON DELETE RESTRICT。不将旧轮绑定current.round_no。
- 取消结果不另存可漂移的当前状态：通过cancel_history_id持久关联该条STUDENT_CANCEL，得到from_state、to_state=CANCELLED、round_no、version_after、occurred_at及reason；receipt保存的取消前版本/原因/时间须与历史匹配，由同事务写入及读时完整性检查保证。单列外键不能自动证明history动作/归属匹配，不能宣称DDL已覆盖此语义。
- 仅成功事务保存，不预写pending行、不保存失败回执；提交前所有写入连同递补和首次响应投影一起原子完成。无保留期删除，避免旧键被重新当新意图；不伪造旧取消历史的请求关联。

唯一键并发：同活动先活动锁；跨活动同学生同键由主键仲裁。唯一键冲突后整事务回滚，另起只读确认查询已提交receipt并做全参数比较；死锁/锁超时返回BUSY，不在失败事务内继续，也不局部重试业务写入。

复用行为固定为：同学生同ID同规范化参数→确认原已提交取消；同ID异参（包括另一活动、另一轮或版本）→409 CANCEL_REQUEST_MISMATCH，零写入。不同学生同ID互不影响。不同ID命中同轮已成功取消→409 CANCELLATION_CONFLICT，不建立别名、不再次取消；页面读当前结果后提示该轮已退出。失败事务未保存ID，原ID原参数可重试；不同意图仍须新ID及用户确认。

## 3 响应优先级与恢复

先认证/CSRF/严格输入，再查本人receipt：
1. 有相同ID：先比所有参数，不同即MISMATCH；相同返回原取消确认，不再执行当前取消或因后来截止/活动取消而拒绝确认。
2. 初查无该ID：进入RC写用例，取得同活动锁后必须再次查询本人同requestId的已提交receipt，优先于生命周期、截止、轮次、版本及状态拒绝。命中同参返回待确认信号，命中异参返回CANCEL_REQUEST_MISMATCH；两者都不执行业务写入。只有二查仍不存在才走新取消：活动不存在404 RESOURCE_NOT_FOUND；活动CANCELLED→409 EVENT_CANCELLED；非PUBLISHED→409 EVENT_NOT_OPEN；全部必要报名锁后重取服务器时间，now>=deadline→409 DEADLINE_REACHED；再比本人当前轮次/版本和参与状态，不符→409 CANCELLATION_CONFLICT。只操作自己的current，无记录也用该冲突码，不泄露他人记录。
3. 条件全满足才执行新取消。额外等锁后必须重新判断；不把前次资格快照当许可。社团停用不加新增门禁。

成功及确认包络data={requestResult,current}：
requestResult={action:"STUDENT_CANCEL",registrationId,eventId,round,versionBefore,versionAfter,stateAfter:"CANCELLED",completedAt,reason}，明确表示原操作结果，不叫当前参与状态；ID/轮次/版本字符串，UTC毫秒。current复用既有单活动本人结果DTO，是本次读取的最新快照；不得用旧receipt填充current，当前缺失不伪造（外键正常情况下应存在，异常完整性失败返回500）。不返回请求原键、他人/递补者ID或内部审计对象。

首次200 REGISTRATION_CANCELLED；同ID同参确认200 CANCELLATION_CONFIRMED。错误包络{code,message,data:null}：400 INVALID_CANCELLATION_INPUT、409 CANCEL_REQUEST_MISMATCH/CANCELLATION_CONFLICT/DEADLINE_REACHED/EVENT_CANCELLED/EVENT_NOT_OPEN、409 CANCELLATION_BUSY、404 RESOURCE_NOT_FOUND、415 UNSUPPORTED_MEDIA_TYPE、500 INTERNAL_ERROR。401 AUTH_REQUIRED/403 ACCESS_DENIED沿安全层原包络，不强改全局机制。

| 后续事实 | 原ID同参重试 | 当前取消新意图 |
| --- | --- | --- |
| 取消成功后又重报 | 200 CONFIRMED；requestResult旧轮CANCELLED，current新轮参与，零业务写入，不取消新轮 | 新ID+最新轮次/版本才进入资格判断 |
| 活动随后取消 | 200 CONFIRMED；current保留活动取消及公开原因/实际参与状态，零写入，不恢复参与 | 409 EVENT_CANCELLED |
| 已过截止 | 200 CONFIRMED，零写入 | 409 DEADLINE_REACHED |
| 同ID改参数或跨活动/轮次复用 | 优先409 MISMATCH，零写入，不能改成新取消 | 不自动换ID绕过冲突 |

原请求确认优先于后来生命周期门禁，仅用于已持久存在的本人同意图receipt，不构成截止后执行新取消的许可。确认读取receipt/current采用同一只读RR快照；首次取消及投影仍在非只读RC外层事务活动锁内，投影失败整体回滚；提交后才发送成功，网络仍可能丢失。

页面先展示活动、本人状态与本轮次，确认后提交；只有确认操作结果才提示“该次取消已确认”，当前卡片始终来自current，尤其不能把新轮改显示成已取消。成功/确认后刷新本人列表/历史及公开详情人数；current为新轮时明确“原取消已确认，当前为第N轮”，不自动取消/重报。未知网络结果保留绑定原账号、活动、完整原体的意图，GET只核实当前快照，不证明requestId成败；同账号重新登录并再次确认后以新CSRF重发原体，换账号停止恢复。MISMATCH/状态冲突刷新、不自动改ID/版本重试；截止/活动取消停止新取消。GET沿ID-D1；本次新增取消POST的明确复用增量见下节，不改变其Session/CSRF要求。

## 3.0 推荐事务编排及锁等待复查

使用不带事务的应用编排器（明确NOT_SUPPORTED，外层不得持有业务锁），调用独立代理Bean或TransactionTemplate。初查只读查询结束后再进入RC写事务；初查命中则直接进入独立只读RR确认事务。

RC写事务先取得活动锁，再用当前读语义的RC查询复查本人receipt（不缓存第一次未命中）。命中同参时返回CONFIRM_EXISTING信号，异参返回MISMATCH信号，均无业务写入；RC正常结束并释放活动/报名锁之后，编排器才调用独立readOnly REPEATABLE_READ确认事务。确认事务重新读取receipt及current，以同一快照核对全参数并构造原操作结果/当前快照；不得从RC事务内普通嵌套调用RR，也不得持有活动锁时启动或等待新事务。

推荐具体实现为编排器NOT_SUPPORTED + 独立RC TransactionTemplate + 在其execute返回后调用独立RR TransactionTemplate；不依赖同类自调用注解切换隔离级别。新取消成功在原RC事务内完成写入及首次投影，正常提交后响应；已有意图确认不再次调用写服务。唯一键冲突在整个RC回滚、释放锁后由编排器进入RR重新查receipt及比较参数；若没有可确认receipt则返回BUSY而非盲目重写。参数不匹配始终MISMATCH；完整性异常500，不退化成新取消。

方案级定向验收要求（不另立测试计划、不在本轮执行）：两个请求初查都未命中，后者等待活动锁，前者提交receipt后，即使已跨截止、当前已取消/重报或活动随后取消，后者锁后二查仍须优先命中receipt。同参确认原操作，异参仍MISMATCH，不得被生命周期/截止/版本/状态分支提前拒绝；RC已结束才进入RR，重复确认七表及receipt零业务写入，无重复取消/递补、无持锁等待确认事务。

## 3.1 取消POST复用ID-D1的响应归属增量

这是S33新增端点复用[既有ID-D1](auth-context-id-d1.md)的明确协议增量，纳入S33-D3协调；不是另造认证协议，不改变S32-D2业务DTO、Q-13、RR或Q-14。将POST /api/events/{eventId}/registrations/cancel加入既有请求捕获及内部响应元数据范围，私有requestResult/current响应携带X-Auth-Context并no-store。标记仍绑定本次实际认证Principal，在处理时捕获，响应只用捕获值；不在发送时读取可能已变化的Session属性。无法可靠绑定时不得返回无标记私有成功；但客户端未收到有效标记不能推断业务事务未提交。

提交前先取得/auth/me，核对可信学生身份与有效认证上下文，绑定原学生、活动及完整规范化取消意图，方可携当前Session/CSRF发送原请求。该POST沿用内部元数据传递，不把标记塞入业务DTO或当认证参数。返回后先检查该次POST响应标记，再核对当前/auth/me身份及上下文；只有提交前、POST响应、返回后上下文一致，且学生身份、活动、请求代际和组件有效性均通过，才展示requestResult/current或提示成功。缺失、非法、不同或核对失败均不展示未经确认的私有结果。

必须分开两种上下文：响应展示/自动恢复上下文失效时立即清除旧结果、解绑旧账号的可执行恢复状态，停止自动请求并要求重新进入；原取消意图仍作为不可自动执行的“结果未知”记录保留，绑定原学生、活动、requestId及完整原请求体，不转交新账号、不带入新账号页面。不得因拒绝展示而宣称服务器未取消、自动换requestId、自动重放或发起补偿重报。标记不保存为可跨登录复用的凭据。

以后仅在服务端/auth/me确认仍为原学生、重新取得有效认证上下文和新Session的CSRF，并由该学生明确确认后，才能恢复原意图并重发原requestId及原体；采用本次新上下文重新完成三方核对。换账号停止旧操作；切回原账号也不能自动恢复执行。本人GET只是当前快照，不证明某requestId成败；原POST重试经receipt确认原操作，展示仍区分requestResult与current。普通网络失败或丢失响应同样保留原意图，不盲目删除、不自动重放。

认证标记不替代Session、CSRF或服务端本人权限，客户端取消请求/卸载/丢弃响应均不能承诺撤回已在途执行或已提交的取消。事务是否提交只能通过已有receipt确认协议核实。

定向验收（组件与真实Session HTTP分别留证，尚未执行）：正常同会话成功；POST在途换号拒绝展示；A→B→A不能因前后userId相同而接受旧上下文；同账号重登更新上下文并阻止旧响应展示；三个阶段缺失/非法标记；丢失已完成响应后保留原意图、同账号用户确认并以原键恢复；不同账号不得读取或自动执行旧恢复；原请求已提交且之后重报/活动取消/截止时，恢复仅确认旧操作，不重复取消或递补。真实HTTP必须核对响应标记与处理POST的实际Principal及receipt归属一致，不只检查头存在；同时断言响应被丢弃不意味着业务回滚，重复确认零业务写入。

## 4 结构必要性与兼容

V4 current只有最新轮次/版本，不保存取消requestId或规范化意图；history可存动作、原因、版本后值，但没有requestId、取消前版本或幂等唯一范围。不能用version_after-1加reason猜出请求身份。registration_request强制action=REGISTER，并UNIQUE(registration_id,success_round)，FIRST/REAPPLY约束不允许取消，不能直接塞CANCEL或覆盖原关联。V9仅扩PROMOTE审计，不解决请求持久化。

故申请上述新增表最小迁移，旧表和V1–V9不变，B已分配V10__registration_cancellation_request.sql，仅用于该receipt表；本轮仅登记，不创建SQL、不改旧迁移或升级日常库。现有历史不回填receipt、不伪造requestId；旧取消记录以新ID调用返回状态冲突，通过本人历史查看，不能虚称已确认某旧请求。旧报名/重报路径不读写新表。新功能启用前必须完成新表迁移及兼容验证，缺表不得当作“没有请求”而放行。

## 5 事务与共享候补原语

复用活动锁、资格判断、occupied(EFFECTIVE+PROMOTED)、CapacityWaitlistReader及追加历史基础；不直接调用要求CLUB_MANAGER和社团启用的RegistrationCapacityService作为学生取消入口。活动先锁，当前及候补采取统一、无反向的稳定报名锁序，必要锁后重取UTC时间；同数据源同物理连接RC事务。取消保留ID/round/registeredAt/wait_seq及原REGISTER关联，version+1，追加STUDENT_CANCEL及receipt；有效/PROMOTED取消且开放时最多递补一人，候补取消或关闭时递补零人；所有路径不推进、重置或回收queue高水位。

C内部抽取显式参数的转正规划/写入原语：输入可信触发者、来源枚举及maxPromotions；容量包装仍执行原负责人/社团门禁并以真实空位为上限、来源CAPACITY_INCREASE；学生取消包装使用可信学生、STUDENT_CANCEL、上限1且不继承社团启用门禁。只允许两种已确认来源，禁止自由字符串或默认来源；数据库写入读取规划中的来源，不能继续写死CAPACITY_INCREASE。不改B现有端口签名，不允许取消路径跳过活动/截止守卫。

定向回归：容量多空位批量转正/FIFO/不足/空洞、同容量校验后no-op、关闭零递补、截止及等锁跨截止、版本/REGISTER/queue不变、SYSTEM+负责人+CAPACITY_INCREASE历史、所有阶段回滚；新增学生来源最多一人及真实学生审计；取消与容量/新增/重报/活动取消共同锁竞争。使用真实隔离MySQL，不能用mock替代锁/事务。

## 6 集中交付与AC映射

一个后续实现交付：内部取消+持久幂等+受限递补→本人HTTP→确认/未知结果恢复页面→真实取消重报与本人/人数查询→必要组件/HTTP/MySQL及证据。已实现代码不重造。

AC1有效/已转正取消无候补释放；AC2开放FIFO只转首位；AC3候补取消不改变占额、后续动态位置刷新；AC4本人/截止相等及跨截止/活动取消拒绝零写入；AC5同键同参/异参/跨活动跨轮/重启后恢复及新报名竞争；AC6取消/current/history/receipt/PROMOTE及首次投影逐阶段故障整体回滚；AC7真实取消→重报、旧取消请求不伤新轮、原历史及请求逐行保留；AC8关闭取消不递补、不重开，人数及本人查询一致。

AC8负责人名单刷新能力缺失单列联合验收依赖，不扩展名单开发，不将未执行子项标PASS。Q-14暂停位置保留原执行材料和就绪清单，继续NOT_RUN；不删除重做、不伪造，不把3.2或3.3标done。

## 7 可一次性交A/B核对的完整正文（未发送）

A、B，请集中核对《学生取消统一协议 S33-D3》。既有关闭/截止/社团停用/FIFO及PROMOTE审计决定直接沿用，不重新确认。

推荐只新增本人POST /api/events/{eventId}/registrations/cancel，requestId+字符串expectedRound/expectedVersion+可选规范化reason，Session/CSRF及严格JSON/no-store。新建取消receipt表，以(user_id,request_id)在取消动作内跨活动跨轮唯一，保存活动/报名、取消前轮次版本/规范化原因、取消后版本及STUDENT_CANCEL历史引用；每报名每轮至多一份成功意图。同ID同参确认原取消，同ID异参/跨活动跨轮复用409，不同ID指向已取消轮次409，不给成功意图建别名。失败不存receipt，重启后靠数据库确认。

已有receipt的同意图确认优先于后来重报、活动取消和截止：200 CANCELLATION_CONFIRMED，requestResult为原操作结果，current独立读最新结果，零业务写入且绝不取消新轮；无receipt才按活动取消/生命周期、锁后截止、本人轮次版本状态依次执行新取消。首次200 REGISTRATION_CANCELLED；冲突、截止、活动取消和参数错误码按第3节固定推荐，不让页面自动换ID/版本重放。未知结果绑定原账号/活动/原体，查询不证明请求成败，同账号用户确认后重试；换号停止。

STUDENT_CANCEL自身建议保留ID/round/wait_seq/原请求，version+1、一条历史、真实学生操作者、executor/trigger均NULL，原因可选规范化并只本人展示；这部分请A核对。取消触发PROMOTE的SYSTEM、真实学生、STUDENT_CANCEL来源及版本历史关系已有PR37决定，不重开。开放有效取消最多FIFO转正一人；候补取消或手动关闭不递补，额外等锁后重检时间，全部状态/历史/receipt/投影失败整体回滚。

新增取消POST明确复用ID-D1：请求处理时从实际Principal捕获X-Auth-Context，私有响应使用捕获值并no-store，请求封装仅以内部元数据传递，不改requestResult/current DTO。提交前核对原学生及上下文，返回后核对POST响应归属与当前/auth/me；三方标记一致且身份/活动/代际均通过才展示。换号、A→B→A、同账号重登、缺失/非法标记均停止展示和旧账号自动恢复。必须保留绑定原账号/活动/原键/原体的不可自动执行意图：拒绝展示不代表服务器未取消，不自动换键、不自动重放；后续仅原账号明确确认后，以新上下文/新CSRF恢复原请求。标记不替代Session/CSRF，不承诺撤回在途取消。定向验收增加在途换号、ABA、同账号重登及丢失响应后原请求确认，组件与真实HTTP分开，HTTP核对实际Principal、标记及receipt归属。

初查未命中后，RC取得活动锁必须再次查本人同requestId的已提交receipt，先于生命周期/截止/轮次版本状态拒绝；同参转原操作确认，异参MISMATCH，仍不存在才执行新取消。无事务编排器须在RC提交/回滚释放锁后才进入独立只读RR确认，不能普通嵌套沿用RC，也不持锁等待新事务。定向验收要求覆盖两次初查未命中、锁等待后前者已提交且截止/状态变化，同参仍确认、异参仍MISMATCH、重复确认零写入；本轮只记录方案要求。receipt除reason_normalized可NULL外均NOT NULL，历史动作/归属/版本关系由同事务和完整性检查保证，单列外键不够。

请A核对新增取消审计、原因/响应及重复优先级、上述POST响应归属和页面恢复隐私语义。请B核对新增receipt表约束/兼容及迁移版本分配、现有活动端口及事务锁序影响，以及仅在实际存在时协作确认响应头透传依赖；B已分配V10__registration_cancellation_request.sql仅用于receipt，本轮不创建SQL或升级日常库。C内部抽取候补原语，保留容量端口、角色门禁、批量上限及CAPACITY_INCREASE行为，按第5节定向回归；常规模块拆分由C负责。

执行条件为同版协议核对一致、按B分配的V10准备receipt迁移及隔离环境；验收按AC1–AC8及第6节故障/竞争/重启幂等矩阵。AC8名单刷新缺口单列联合验收依赖，不扩大名单开发。Q14继续暂停NOT_RUN，不作为技术准备的自动阻断，不改故事done。请对S33-D3集中回复同意或具体修订；本稿已给完整推荐方案，无需两人先替C设计。

## D1→D2变更记录

D1的receipt、持久关联、重试优先级和迁移必要性推荐保持；D2仅补取消POST复用ID-D1及其展示/恢复边界、协调正文和定向验收。用户本轮要求为来源，不伪称A/B已批准此新增端点范围。未实施代码、迁移、测试、提交、推送或发送消息；名单联合验收依赖及Q-14暂停NOT_RUN不变。

## D2→D3变更记录

按用户转述B对固定提交d789c3b的反馈修订；未取得新的回复链接，不编造链接。D3补活动锁后receipt二查优先级、RC结束释放锁后独立只读RR确认的事务编排、双未命中锁等待的定向验收要求及receipt必填NOT NULL。登记B分配V10__registration_cancellation_request.sql，仅用于取消receipt，不创建SQL、不改V1–V9、不夹带结构变化或升级日常库。此前“不占编号”是D2时点，现由本分配取代；原调查main与HEAD仍保留历史基线。

保留原活动端口签名、容量负责人/社团门禁、批量上限及CAPACITY_INCREASE行为，学生取消不直接调用负责人容量包装。C负责完整实现与测试，A正式评审，B负责迁移协调及实际接口协作；名单联合验收依赖、Q-14暂停NOT_RUN不变。版本S33-D3，仍待A/B同版确认；本轮只改本文并按授权提交推送原方案分支，不实施、不运行测试、不发送协调消息。
