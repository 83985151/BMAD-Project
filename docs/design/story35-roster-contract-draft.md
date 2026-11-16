---
version: S35-D1
status: proposal-awaiting-A-B-same-version-review
baseline_main: 233950940ee256a81f2403b944d4f84a17072241
scope: Story3.5负责人名单；不含Excel、写动作或故事状态修改
---
# Story3.5 名单契约与集中交付方案 S35-D1

本轮仅代码/契约核对及方案准备，无产品测试执行、生产实现、提交或推送。下述新增接口、DTO、历史披露及一致性方案均为C推荐提案，不冒充A/B决定。双方同版一致后才启动依赖实现。

## 1. 核实基线及现状

通过Clash7890、HTTP/1.1 fetch。最新main为233950940ee256a81f2403b944d4f84a17072241；GitHub只读API核实PR61 merged=true，merge SHA同上，head为4f86694f64ea26eb9d0424cc86a0cb756fbe1066。当前F盘工作区HEAD仍为该实现提交，是main祖先，二者文件树无差异；不为准备任务切换/覆盖原分支或自动stash。

S32-P1未跟踪材料、方案分支和PR33 stash保持原状。F:/BMAD-C-story34-ac3只读查看，未修改、重跑、发布或把其未提交成果混入本方案工作区。

正式故事依赖3.3、3.4。代码可用与整故事完成分开：最新sprint-status中3.3/3.4仍为backlog，3.2也未done，不自行根据PR合并改状态。用户已说明3.3技术交付通过PR61合并；3.4 AC3缩容/扩容最小补证已齐但未提交，首次断言失败及修正后SHRINK均须保留。Q-14暂停NOT_RUN不自动阻断只读名单的代码准备，也不据此标故事完成。

依据：正式Story3.5、Story3.3/3.4/3.6、confirmed-business-rules、分工、AGENTS/GIT_WORKFLOW/project-context及下列实际代码。正式故事旧open_questions中的Q-13不再重新提问。

## 2. 已确认规则与未确认增量

**直接沿用：**
- BR-03/05/06及Q-13：EFFECTIVE与PROMOTED均占额，WAITLISTED独立；学生主动取消CANCELLED与活动失效EVENT_INVALIDATED分开。当前有效/候补不能包含取消历史。
- Q-13来源：registration-contract.md §候补公平性表U1，R-A1/R-B/R-A2/R-C；持久wait_seq顺序允许空洞，动态位置只统计当前WAITLISTED，不恢复旧轮优先权，不承诺点击/HTTP到达顺序公平。
- BR-06：活动取消后保留历史名单与公开原因，当前有效/候补为零；手动关闭保留当前名单且不再自动转正。截止不删除名单。
- club-management-contract.md §2/3：当前数据库归属逐请求判断，不缓存Session；归属变更提交后下一请求生效；停用社团保留已有活动/名单读取，不以requireActiveClub拒绝读。
- AccessAuthorizer/CurrentUser：仅CLUB_MANAGER；匿名/失效401 AUTH_REQUIRED，STUDENT与ADMIN角色不足403 ACCESS_DENIED；未分配、跨社团、资源不存在统一404 RESOURCE_NOT_FOUND，管理员名单权限未定义不擅自开放。
- Session及既有ID-D1机制沿用；本轮不重新讨论Q-14、取消/容量审计、迁移编号。

**真正新增待同版确认：**
- Q-15最小学生标识、名单DTO及历史视图的披露范围。
- 名单新GET路由、筛选/分页排序、每次读取的一致性及跨页边界。
- 新私有GET纳入既有认证响应归属/no-store机制，负责人页面入口及已有活动列表集成。
未找到Q-15最终字段批准来源：仓库Q-15仍指向待明确，GitHub仓库问题搜索“Q-15”无结果。此检索不能证明所有离线决定不存在；若A/B掌握既有明确决定，请提供固定来源与具体差异，优先沿用，非重新设计已定规则。

## 3. AC逐项差距

| AC | 可复用实际能力/证据 | 真实剩余及验收口径 |
| --- | --- | --- |
| AC1字段/人数/候补顺序 | V4当前表；JdbcRegistrationRepository.occupied；RegistrationViewRepository/MyRegistrationsRepository动态位置；容量及取消生产服务 | 缺负责人授权名单查询、学生字段白名单和分组UI；EFFECTIVE+PROMOTED人数与同快照详情一致，CANCELLED/失效排除 |
| AC2完整访问 | ManagerEventController已有本社团活动列表；现有分页DTO/参数校验模式 | 无名单分页；超过两页、同时间并列、空及越界页，稳定数据集遍历ID无重复遗漏，总数不可用当前页长度代替 |
| AC3资源隔离 | AccessAuthorizer.requireRole/requireSameClub、ClubService.findMembership、club_organizer实时归属、Session撤销 | 缺名单真实HTTP授权矩阵；跨社团改eventId/伪造clubId/userId均不可泄露；变更归属后的下一请求及停用仍可读 |
| AC4关闭/取消历史 | 关闭、活动取消失效适配器、V8公开原因及V4追加历史，PR61取消 | 缺独立历史标签/分页；取消活动当前两组为0，历史保留原轮次/原状态/失效结果，不返回内部审核或学生私密说明 |
| AC5已提交变化刷新 | PR61真实取消/递补、容量生产适配器、本人和详情已联动；3.4 AC3本地补证 | 缺真实动作提交后负责人名单/总数与DB同快照对比、加载代际与身份保护；不重做原写入算法 |

AC验证依赖可分开：名单可在已合并生产取消/容量代码基础上实现并独立验证；3.3/3.4整故事验收不能先假定完成，也不能因为“名单尚未完成”无限等待它们整故事done。新增名单联合证据回填原故事缺失子项，由故事负责人统一登记，不擅自改状态。

## 4. 推荐一个最小接口

仅新增：
GET /api/manager/events/{eventId}/registrations?view=EFFECTIVE&page=0&size=20

view为EFFECTIVE（默认）、WAITLISTED、HISTORY；page默认0、非负十进制整数，size默认20、1–100；约束page*size在可执行INT范围。仅接受以上三个查询键，重复参数/未知参数/非法枚举或溢出400 INVALID_ROSTER_INPUT，eventId为正BIGINT十进制字符串，非法格式400。无clubId、目标userId、自由sort或学生搜索参数；不添加跨活动名单或单学生档案接口。

成功200 REGISTRATION_ROSTER，包络{code,data}。data精确白名单：
- activity={eventId,title,lifecycle,registrationClosed,capacity,publicCancellationReason}；公开原因只在活动取消时返回，其余null。
- summary={effectiveCount,waitlistedCount}，前者包含EFFECTIVE+PROMOTED；两者跨全部当前记录，而非当前页。
- view、evaluatedAt（服务器UTC毫秒）、page、size、totalElements、totalPages、items。
- EFFECTIVE/WAITLISTED item={registrationId,studentIdentifier,round,participationState,registeredAt,waitlistPosition}。
- HISTORY item={historyId,registrationId,studentIdentifier,round,versionAfter,action,fromState,toState,occurredAt,roundRegisteredAt,isLatestRound,activityCancellationReason}。

所有ID、round、versionAfter为十进制字符串，日期UTC ISO8601毫秒；计数/分页为整数，动态位置为正整数或null；字符串纯文本输出。

**Q-15推荐字段：**studentIdentifier取app_user.username，页面明确标签“学生账号”，不冒称真实学号或姓名。V2没有姓名/独立学号/联系方式字段，不新增迁移或臆造信息。内部user_id仍是稳定关联主键，不返回到名单；registrationId用于稳定行键。历史显示当前账号标识，不宣称历史时点姓名快照。若业务确需姓名/独立学号，这是具体共享用户字段增量，不能由C猜值；本推荐无需其即可实施。

不返回password_hash、账号状态、Cookie、Session、认证标记作为DTO字段、CSRF、原requestId、receipt、operator_user_id、executor_type、trigger_source、editToken、内部审核意见。学生取消原因不对负责人返回（当前仅确认本人可见）；历史STUDENT_CANCEL显示动作及前后状态即可。仅EVENT_CANCEL的历史activityCancellationReason显示已确认公开原因，其他动作null。reason数据库列可含不同语义，不能整列透传。

空/越界页200，items=[]，保留真实totalElements和summary，不冒充活动不存在。未登录401/错误角色403/资源404沿用已有码；新参数400如上，未知故障500 INTERNAL_ERROR。错误业务包络{code,message,data:null}，过滤器级认证响应沿用现有安全层；不因包络补齐而改共享认证协议。GET不要求CSRF，所有成功和失败Cache-Control:no-store。

### 历史、分组和排序

当前有效view：仅当前EFFECTIVE/PROMOTED，ORDER BY registered_at ASC,registration_id ASC；候补view：仅当前WAITLISTED，ORDER BY wait_seq ASC,registration_id ASC；取消活动当前两组均空、summary为零。历史不计入当前人数。

HISTORY是一条历史动作一行，覆盖所有保留轮次/动作，ORDER BY h.history_id DESC，唯一历史主键保证并列时刻排序；totalElements明确“历史变更条数”，不是学生人数。按round和registrationId呈现轮次，不伪造取消后仍参与。roundRegisteredAt取对应轮次REGISTER/REAPPLY的occurred_at，不错误套用当前最新registered_at；缺旧起始历史则null，不补造。isLatestRound比较当前round，只是最新轮次标记，不代表仍有效。保留原状态和toState可明确“曾候补→转正→失效”。

直接读取真实历史；旧取消无EVENT_CANCEL历史不补造，活动公开原因可由activity展示。沿用本人查询的取消生命周期防御投影，若检测旧取消活动当前仍有参与残留，当前名单仍不得展示为有效；记录异常，不通过只读查询治理、回填审计或恢复参与。

## 5. 权限、快照及前端接线推荐

新名单服务使用同一数据源、只读REPEATABLE_READ事务；在同事务内取得当前负责人数据库归属、活动元数据、总数、当前页、动态位置和历史。AccessAuthorizer.requireRole(CLUB_MANAGER)，使用ClubService.findMembership的无锁查询结果交给requireSameClub；不使用lockMembership/requireActiveClub或活动FOR UPDATE写锁服务。已有EventCreationService.list/read走RC且lockMembership，不能直接嵌套后宣称RR零锁；只复用其现有入口/字段，不改其写入事务。

数据库club_id/归属每请求读取，SQL带event_id及club_id限定。已在途请求采用该次快照，不承诺中途撤回；归属变更提交后新请求必须读到新归属。读取零业务写入，不创建receipt、修改轮次/队列或审计。身份捕获及no-store复用现有Filter，仅为此私有GET增加路径匹配；前端封装增加内部元数据范围，不能只信页面userId引用。

**分页一致性边界：**每次响应的activity/summary/选定view/total共享同一RR快照；翻页是新快照，不承诺跨请求冻结名单。静态数据集遍历无遗漏重复；并发变更时明确“读取时快照”，刷新回第一页并重新读取，不能将多页累计当作同一时点全量。若团队要求并发下跨页永久冻结，这是超出本推荐的具体协议增量，需另定快照机制，不在本轮偷偷引入。3.6未来全量导出须独立一次授权一致快照，不能拼当前页或跨页快照。

负责人现有EventCreation.vue活动列表（含取消活动）增加“查看报名名单”入口，复用列表选择；新名单面板三标签、人数、当前页/总条数/翻页/刷新、公开原因、明确历史身份。没有记录为空态，网络/授权失败为错误态；不自动切换公开学生详情以绕过取消隐藏。

展示私有名单前，核对auth/me前、名单响应、auth/me后标记和身份一致，加活动/view/分页请求代际及卸载保护；换号/重登/ABA、取消选择或旧响应迟到均不得覆盖新页面。同账号社团重新分配但认证标记未变化时，以新名单请求授权为准，404清空旧名单；普通网络失败不显示为空或触发任何业务写入。无需新增认证机制。

## 6. 数据与索引可行性

复用app_user(V2)、club/club_organizer(V5)、club_event、registration_current/history(V4)，不读receipt作名单。V9审计和V10 receipt无需结构改动。已有：
- 当前UNIQUE(event_id,user_id)、队列(event_id,state,wait_seq)适合活动限定及WAITLISTED排序/动态COUNT。
- 当前PK registration_id、历史(registration_id,round_no,history_id)支持归属联接及按轮定位；app_user PK取username；club_organizer按user_id查归属。
- 有效组registered_at排序、跨本活动的历史history_id排序可能filesort。不得把历史索引声称为event_id领先；history本身没有event_id，必须JOIN current限定活动。

实施中仅针对上述新查询用隔离真实数据EXPLAIN和结果验证，记录规模、Rows与Extra。暂不申请迁移或占编号；若实测确需索引，再给B执行计划、数据量及最小索引依据，由B协调版本，不回写V1–V10。不新增“学生资料表”满足不存在的姓名字段。

## 7. 集中实施顺序、验证及联合缺口

方案一致后，在最新main独立实现分支集中交付页面、HTTP、只读服务/Repository、组件与隔离HTTP验证及证据；常规技术拆分C自主，A正式评审，B仅实际接口/迁移/联合依赖协作。

1. 固定实施main与依赖；实现一个GET及三view DTO/权限/RR读取，不复制写服务。
2. 在已有负责人活动入口加名单面板，内部标记接线、加载/空/错/刷新/代际保护。
3. 随实现做定向验证，不另起泛化测试计划：
   - 两社团负责人、未分配/停用社团、学生、ADMIN、匿名/撤销Session；跨club及下一请求改归属拒绝，白名单及no-store全路径。
   - 混合状态、多轮历史、并列时间、序号空洞和超过两页数据，静态全量ID集合与DB精确比较，空页/参数边界，读取前后业务表快照零变化。
   - 实际本人取消→递补后刷新名单/人数，真重报后仅当前轮参与、历史各轮保留；关闭后取消只释放名额，候补仍保留、新增拒绝；活动取消后当前为零，历史保留失效及公开原因、学生主动取消保持独立。
   - 对已有负责人容量HTTP执行必要集成动作后读取名单：扩容FIFO/不足/无候补、缩容边界后名单不误变；以可复用旧证据为基础，只补名单这一侧，不重新跑容量/取消全专项。
   - RR同响应总数/分页/动态位置与DB快照一致、并发提交后新读取更新；组件测试旧响应、账号变化、错误非空态及刷新；生产构建。
4. 本地隔离Boot/Session/MySQL使用最新迁移链、项目Maven -gs/-s；只清理任务实例，记录源码哈希、真实方法/执行次数、进程端口及恢复。没有本轮执行结果，不预填PASS。
5. 负责人名单刷新补齐3.3 AC8及3.4 AC5/AC6“名单”部分；3.4 AC3仅引用既有本地EXPAND/SHRINK，首次失败保留。不把未提交本地材料写成远端可访问或已合并证据。
6. 3.4 AC6“导出”及Excel全量/危险文本归Story3.6，本次不生成Excel或宣称该子项通过。Q-14继续暂停NOT_RUN，不因技术验证或名单完成标3.2/3.3/3.4/3.5 done。

可复用证据：PR61固定4f86694的docs/story33-cancellation-local-results.md及对应HTTP/独立摘要；现有容量接入及关闭/活动失效正式证据；Story3.2查询RR/认证归属模式（并非负责人名单验收）。3.4本地资料路径为F:/BMAD-C-story34-ac3/docs/verification/C-story34-ac3/，其中first-run-preserved/保留失败，SHRINK.json及shrink-59c59847b4e4/为修正后范围。本轮只读查验、不复制或重跑。

## 8. 可直接复制的同版协调正文

### 发A（仅准备，未发送）

请核对C的Story3.5集中方案S35-D1，main基线233950940ee256a81f2403b944d4f84a17072241（PR61已合并）。本轮仅文档，尚未实现新共享接口。
已确认角色/本社团隔离、停用保留读、关闭保留当前、活动取消仅历史失效、Q-13持久顺序和动态位置直接沿用，不重新征求这些规则。
请集中核对本版新增Q-15与私有页面消费：
1. 仅CLUB_MANAGER读取本社团；学生/ADMIN不开放。最小学生标识使用现有username并标“学生账号”，不返回userId/姓名/联系方式，不把账号冒称学号，无迁移。
2. 单GET /api/manager/events/{eventId}/registrations，以EFFECTIVE/WAITLISTED/HISTORY三个view分页；有效包含PROMOTED。独立历史逐动作/轮次展示，不计当前人数，显示公开活动原因但不披露学生私密取消原因或内部审核/操作者。
3. 每次只读RR同快照；静态全量分页不重复遗漏，跨页新快照不承诺并发冻结，刷新回第一页。3.6导出另做完整授权一致快照，不拼当前页。
4. 新私有GET复用ID-D1、no-store、Session及前/响应/后归属核对、代际保护，GET不加CSRF；负责人现有活动列表加入口，加载失败不能冒充空。
请回复明确标注“S35-D1”，指出具体条款异议或既有确认的固定来源；不需要替C设计技术方案。A负责正式评审，C负责完整实现/测试。B也将核对同一版本，双方一致后C才启动依赖实施。名单用于补3.3/3.4联合缺口；不扩展Excel，Q-14暂停NOT_RUN，不标故事done。

### 发B（仅准备，未发送）

请核对C的Story3.5集中方案S35-D1，同版main基线233950940ee256a81f2403b944d4f84a17072241，PR61已核实合并。本轮未实现共享接口或申请迁移编号。
推荐仅新增一个负责人名单GET，复用现有活动列表入口与事件字段、当前/历史表；不改容量/关闭/取消服务或写端口。
请核对具体集成事项：
1. 现有ManagerEventController活动列表覆盖本社团含取消活动，可供名单入口；字段title/lifecycle/registrationClosed/capacity/publicCancellationReason以club_event为来源。停用仍可读、归属按库每请求读取。
2. 名单采用只读RR，无锁findMembership+requireSameClub及同事务event/club限定；不嵌套会取写锁的EventCreationService/lockMembership，不调用报名活动写锁。每响应分组总数/分页/位置一致，新请求反映已提交变更；不承诺跨页冻结。
3. EFFECTIVE/PROMOTED占额、WAITLISTED按wait_seq、历史不计当前；容量门禁/批量CAPACITY_INCREASE和取消行为保持，Q-13不变。先以既有索引真实EXPLAIN，不占迁移编号。
4. 复用PR61及容量/失效证据，只补真实动作提交后的名单读取联动；3.3 AC8、3.4 AC5和AC6名单子项联合验收。3.4 AC3在F盘已有本地EXPAND/修正SHRINK及首次失败保留，不重跑不擅自发布；C将在后续阶段集中归档3.4 AC3证据，保留首次失败和修正后结果；B仅配合统一状态/联合验收登记，不承担提供C本机证据入口。AC6导出留3.6。
请回复明确标注“S35-D1”，只列具体共享字段/事务/入口或验收差异及其固定依据。A同版核对最小身份披露/页面消费，C统一开发测试，A正式评审；不额外安排B代码评审。双方一致前不启动依赖实施；Q-14暂停NOT_RUN，整故事状态不改。
