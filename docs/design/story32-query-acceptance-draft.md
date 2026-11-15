---
title: C｜Story 3.2｜本人报名查询契约及验收方案
version: S32-D2
status: draft-pending-A-and-B-same-version-review
updated: 2026-11-15
---
# Story3.2查询与验收统一草案 S32-D2

## 0. 来源、状态与范围

D1原调查main：56745f9b4e796323c449dc50c4a99287bedaa052（已合并PR53）；D2实际fetch main：18af6db2b3fd588b969e21356e0aa3a99f6f378c（PR54合并提交）；文档分支docs/C-story32-query-acceptance。依据[Story3.2](../../_bmad-output/planning-artifacts/club-event-registration/stories/3-2-my-registrations.md) AC1–AC5、[业务规则](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md) BR05/06/07/09、[既有报名HTTP契约](registration-http-first-draft.md)、[重报增量](registration-http-reapply-contract.md)及project-context.md、项目分工。已读registration_current/history/request/queue的V4、V9及RegistrationViewRepository、Controller、StudentRegistration、StudentEventDetail/App代码。

已确认直接沿用：服务端STUDENT本人身份、Session、读取不需CSRF、无目标用户参数、动态候补只计当前候补、活动取消不是学生主动取消、保留全部轮次历史、未知请求结果不能靠GET判requestId成败、账号切换清旧展示/禁止旧操作恢复。现有单活动GET /api/events/{eventId}/registrations/me和真实报名/重报事务不重复实现。

下文新增路由、DTO、筛选、分页、快照实现及Q-14均是C推荐方案，待A/B对同版一致回复，不是既有团队决定。用户告知Story3.1 AC1–AC7收尾核对通过、正在交B登记；主线状态仍3.1 backlog、3.2 backlog，本文不擅改登记。Story2.7 AC2已由[PR54](https://github.com/83985151/BMAD-Project/pull/54)补齐，固定合并提交[18af6db2b3fd588b969e21356e0aa3a99f6f378c](https://github.com/83985151/BMAD-Project/commit/18af6db2b3fd588b969e21356e0aa3a99f6f378c)，该提交sprint-status登记2.7 done；不再作为未完成前置缺口。完整学生取消写入、HTTP及递补仍由Story3.3承接，不因资格判断已实现而视为已完成。转正/学生取消历史可用受控夹具，后续3.3补真实动作，活动取消优先复用已有真实服务。

## 1. AC最小交付与接口提案

推荐只新增两GET，列表展示每活动最新current，详情同时返回该记录的当前结果及分页轮次历史，不另拆只为形式的history接口。菜单“我的报名”进入跨活动列表；点击进入本人私有记录详情，公开活动详情仍独立且取消后404。详情不含取消/重报按钮：已有报名入口可复用导航但不新增写动作。

### 1.1 GET /api/registrations/me

只允许page（0起，默认0）、size（默认20，1–50）、participationState（可选，单值EFFECTIVE/WAITLISTED/PROMOTED/CANCELLED/EVENT_INVALIDATED）；不新增搜索、日期或任意sort。筛选按可见当前参与状态，不按历史曾经状态；活动后来取消而本人已学生取消，仍按CANCELLED筛选，同时显示活动取消标记。未知/重复参数、非法值、body非空、userId/studentId/role均400 INVALID_REGISTRATION_QUERY，data:null；输入拒绝不是客户端身份来源。

200 REGISTRATION_LIST，data={items,page,size,totalElements,totalPages}；无记录或超出末页200空items，total保留实际值。page/size/count为安全范围整数，page*size溢出拒绝；不以分页参数访问他人。稳定排序本轮registeredAt DESC、registrationId DESC（唯一tie-break，不按候补位置或状态漂移排序），不接受客户端排序字段。重报可使记录移动到最新页：跨请求不保证固定快照或绝无重复/遗漏，显式刷新回第一页；这是当前列表而非历史流水导出。

item={registrationId,eventId,eventTitle,clubName,startsAt,deadline,eventLifecycle,registrationClosed,round,version,participationState,registeredAt,waitlistPosition,publicCancellationReason}。不返回userId/requestId、wait_seq、审核意见、操作者、内部来源。标识/round/version十进制字符串；Instant统一UTC ISO8601毫秒，页面北京时间；位置只对当前WAITLISTED且活动未取消有值，其他null。counts不从历史累加。

### 1.2 GET /api/registrations/me/{registrationId}

只允许historyPage（0起默认0）、historySize（默认20，1–50），沿列表输入拒绝规则。本人记录存在200 REGISTRATION_DETAIL；他人ID、不存在或不合法ID统一404 RESOURCE_NOT_FOUND/data:null，不透露其存在性。未登录401 AUTH_REQUIRED、非STUDENT403 ACCESS_DENIED（沿现有安全包络，不承诺强改全局安全响应）。不新增目标userID路径。

data={current:item,activity:{eventTitle,clubName,location,startsAt,deadline,eventLifecycle,registrationClosed,publicCancellationReason},history:{items,page,size,totalElements,totalPages}}。activity只白名单展示报名所关联活动的必要信息，不恢复公开取消活动详情、不输出审核/管理员内部信息。current与activity重复字段仅用于列表同DTO复用，不提供content/名单/审计快照。

history item={historyId,round,versionAfter,action,fromState,toState,occurredAt,activityCancellationReason,ownCancellationReason}；不返回wait_seq或其他旧持久排序键。historyId/round/versionAfter字符串，UTC时间毫秒；action仅REGISTER/REAPPLY/PROMOTE/STUDENT_CANCEL/EVENT_CANCEL。按round_no DESC、history_id DESC稳定分页，轮次标题帮助区分；不伪造每轮汇总接口。活动信息为当前信息，不能当作每条历史时点的活动快照。

公开原因分开：EVENT_CANCEL历史activityCancellationReason来自该行reason（生产取消协议已明确）；STUDENT_CANCEL的ownCancellationReason只限本人该动作的已有原因，其余action这两个字段null。不直接序列化原history.reason给所有动作；A需核对学生原因展示白名单，不能把PROMOTE或未来内部reason泄露。operator_user_id/executor_type/trigger_source不返回。历史动作及原状态保持原值，不能把历史EFFECTIVE当当前占额。没有历史（旧记录审计缺口）返回空页且当前仍可读，不补造时间、操作者或原因。

两个新增接口均Cache-Control:no-store。现有单活动/me无记录200 REGISTRATION_ABSENT且不泄露活动存在性的语义保持不变；新私有记录详情404不是改变旧接口。错误示例推荐{code:"INVALID_REGISTRATION_QUERY",message:"查询参数不正确",data:null}。

## 2. 字段来源、隔离与一致性

current：registration_current的id/event/user限定、round_no/version_no/state/registered_at；活动与社团展示字段club_event JOIN club白名单。关联记录外键RESTRICT，活动取消仍可本人私有读，不因关闭/截止/社团停用拒绝读取历史。eventLifecycle与participationState分开：活动CANCELLED且参与者统一EVENT_INVALIDATED；旧CANCELLED参与残留属于已有部署前置治理，查询仅投影失效不得写修复。学生主动CANCELLED保留状态和原原因，同时可显示活动后来取消与活动公开原因，不将其学生历史改为EVENT_CANCEL。旧活动无V8取消审计可读，按A已确认规则保留缺口。

候补位置复用RegistrationViewRepository语义：同event当前WAITLISTED且wait_seq<=本人键的COUNT；允许空洞，只统计当前候补，不按历史、不返回持久排序键。该位置为本次读取快照，不承诺之后仍相同，不要求推送。已转正PROMOTED属于当前占额、显示“已转正”，不是仍候补。

所有SELECT首先固定CurrentUser.userId，详情history必须经本人current限定join，不先全量后前端过滤。建议新增读用例使用同数据源read-only REPEATABLE_READ一致快照（所有列表计数/行、详情/current/history计数/行在一个事务内），不用FOR UPDATE/写锁；不改变现有单活动RC读接口。此为待B核对的实现方案，可换等价单语句快照；不能以多个RC查询拼接为同一快照。成功/拒绝/翻页均不写业务表，不调用写入或补审计。Flyway初始化不算查询行为，零写入快照在启动迁移结束后取。

前端每次加载绑定账号+过滤/页码+请求代际；响应前核对当前真实/auth/me并在必要前后检查，采用3.1已修复的防跨标签Session变化模式。身份不符清旧列表/详情及恢复上下文并要求重新进入，卸载/切换/旧响应不得改当前数据；网络失败保留错误态，不能误显示空列表，无自动写重试。列表/详情只刷新，不自动报名/取消。

## 3. 表和索引可行性（不预设迁移）

复用V4四表、club_event/club及V9；本查询无需registration_request返回字段，也不新增状态表。current仅存最新轮次，history保留旧轮；不要用request关联替代历史列表，也不重建历史current。

已有：current主键registration_id、UNIQUE(event_id,user_id)、队列索引(event_id,state,wait_seq)；history索引(registration_id,round_no,history_id)。详情本人主键查一行后user过滤可用PK；history分页可用现有前缀；动态位次可用队列索引。现无以user_id领先的跨活动排序索引，列表可能扫描/排序；现有(event_id,user_id)不能声称有效支持user-only查询。

实施前用隔离真实MySQL EXPLAIN/实际数据核对列表及筛选、COUNT和候补相关子查询，先控制分页避免N+1，列表候补位置批量SQL或同一投影SELECT计算。若观测证明需新增，候选(user_id,registered_at,registration_id)；可选state索引要基于实际筛选负载，不预建两套。只在确认必要后由B协调未占用迁移版本，当前不占编号、不改V1–V9。无性能结果，不声称P95通过；既有活动查询性能数据不能替代本人列表测量。

## 4. Q-14三分钟真实流程推荐（待A/B同版确认，尚未执行）

推荐6名真实目标学生，非本功能开发/测试作者，基础Web使用能力即可；各自独立执行两轮：有空位、已满进入候补，各3人先有效/3人先候补以减轻顺序学习偏差。6人是有限课程资源下的小规模形成性可用性样本，不是统计代表性、原PRD规定或已招募事实；不可将A/B/C开发者代替目标用户或虚构姓名。参与者只用匿名P01–P06，记录招募条件及知情同意，不收集无关个人信息。

任务口述统一：“使用提供的学生测试账号登录，找到指定活动，阅读详情并提交报名，进入我的报名确认当前结果，告诉观察者你现在是否占有名额；若为候补，指出当前候补位置。”不讲解按钮路径、不提示答案。两轮使用不同活动名/账号，第二轮不能继承第一轮登录结果，避免把自动登录当本轮流程。

开始：加载完成的登录页，点击‘开始’/观察员统一口令后首次操作（账号密码在纸面可读，不先登录），浏览器计时器performance.now或同步单调计时工具记录T0；结束：本人列表/详情已显示权威状态，参与者准确口述“有效/候补”及候补位置，记录T1。耗时=(T1-T0)/1000，不扣除加载、错误重试、思考时间。预加载登录页时间不计，登录请求和后续耗时均计；刷新/网络未知核实所花时间计入。

推荐判定：每人每轮<=180秒、完成上述路径且准确识别状态（候补不得误认占额），无观察员导航帮助/越权或重复业务写入；记录12轮逐次结果，不只报告平均。任一轮超时/识别错误/需提示为该轮FAIL，整体本轮不宣称AC5通过，修复后对受影响流程真实复测，原失败保留。不能用平均<180掩盖个人失败。不得把12轮称独立12名用户。

设备/环境由B固定：同型号桌面/笔记本、分辨率建议1366x768或以上、浏览器及版本、输入方式、CPU/RAM/OS、网络类型及实际RTT/丢包观察、后端构建SHA/前端SHA、部署方式与冷暖条件（推荐服务已就绪、每人新浏览器会话）；不把推荐设备当团队已具备。若仅同一设备顺序使用要如实记录，无需人为制造弱网。

每轮全新测试账号，无旧报名；用固定可重复发布活动：OPEN剩余至少2（每轮重置），FULL有固定有效与非零候补（预期本学生排位明确）；社团启用、未来足够截止、服务器UTC毫秒，无其他测试同时改活动。计时前后台只读核对数据；重置只能由授权测试准备程序在隔离环境执行、轮次间完成并记录，不算参与者操作。不在日常库操作。

记录{版本,构建/数据集,匿名ID,轮次,顺序,设备/网络,T0,T1,秒数,实际路径,最终状态/位置,口述判定,提示/错误,结果,证据索引}。参与者退出记WITHDRAWN、网络/服务故障记INTERRUPTED及原因和已用时间，不算PASS、不删除，修复后另记新runId；不得因故障暂停表再延长180秒。录屏/观察须经同意，脱敏账号和Cookie/CSRF，不能用开发者截图或AI推测代替真实计时。

## 5. AC→验收分层与复用

| AC | 组件（模拟请求，非真实HTTP） | 隔离Boot/Session/MySQL | 真实用户 |
| --- | --- | --- | --- |
| 1 | 多活动/最新轮次/空态/错误/历史分页 | 正常/重报真实记录；多轮历史夹具；分页排序/筛选/零写入 | 能找到本人结果 |
| 2 | 手动刷新、候补快照及转正反馈 | 当前候补计数、序号空洞，转正/取消后刷新；不计旧历史 | 能识别候补及位置 |
| 3 | 活动取消/学生取消分开展示，禁恢复操作 | 真实管理员取消后列表/详情，公开详情404，原因UTF8，旧学生历史原样，无内部字段 | 识别活动取消与主动取消 |
| 4 | 账号切换、在途迟到/离开页、未知不冒充空 | 真实两学生Session：改ID/非法user参数/页码均不串人；401/403/404同类语义及七表零写入 | 非可用性计时的越权测试 |
| 5 | 仅检查流程可操作，不代替计时 | 环境冒烟和固定数据检查，不当三分钟证据 | 6人×两轮按Q-14真实执行 |

复用已合并3.1的Session/CSRF、首次/重报与投影、动态位置、身份变化及详情代际修复；PR44及后续B取消联调与Q01/Q02仅证明指定活动/me及限定子项，不能替代跨活动列表/历史权限分页。复用现有真实取消/容量服务准备数据，不重复开发；学生主动取消和旧历史样本以合法夹具，明确非3.3业务验收。新增仅覆盖本人列表/详情历史差异、账号/参数越权及读取零写入和Q-14真实流程。记录业务断言数与AC用例数分别计数，不与历史42/10/31/补充5累计。

建议页面/HTTP验收：加载失败不显示空列表；所有DTO白名单；GET前后current/history/request/queue/event/活动审计/审核历史七表有序快照不变；页面活动列表与私有历史入口分开；账号切换不得展示前账号结果。无完整名单、导出、取消按钮或3.3接口。

## 6. 核对、执行门槛与协调消息

A核对身份/权限及统一不存在响应、DTO白名单、活动取消本人私有信息范围/学生原因白名单、页面消费与可用性任务/成功判定；B核对字段来源/生命周期、读快照事务、索引可行性及集成基线，确认设备/网络/账号/发布活动与重置环境能实际提供。常规代码分层和SQL组织由C负责，不要求重批已有业务规则。

只有A与B都明确回复S32-D2且C对照无冲突后，才冻结新增接口及Q-14并启动依赖生产实现/招募执行。可继续不依赖决定的源码调查，但本轮不写生产或执行测试。若任一回复改字段或计时定义，生成后续版本列差异，两人确认同一新版；不得拼接两份不一致的同意。3.1正式登记由B维护，不把草案当开工或done证据。

### 发A（可直接复制，未发送）

A，请核对《Story3.2查询与验收统一草案 S32-D2》（docs/design/story32-query-acceptance-draft.md）。正式范围按AC1–AC5：推荐本人跨活动列表和一个包含分页历史的私有详情，复用现有单活动/me；无学生取消、名单或导出。请一次核对本人权限/404与401/403、字段白名单和取消信息边界、页面状态及账号变化保护，以及Q-14推荐6名真实学生各两轮、每轮从登录操作至准确识别结果<=180秒的判定。以上新增协议和测量方法均待核对，已有身份、排队和取消规则不重问。请明确回复“同意S32-D2”或按章节列具体异议和替代文本；B也需核对同一版，C对照一致后才实施/定稿，冲突集中处理，不把单方回复当三方决定。本消息仅准备协调，未启动生产实现或真实计时。

### 发B（可直接复制，未发送）

B，请核对同一份《Story3.2查询与验收统一草案 S32-D2》（docs/design/story32-query-acceptance-draft.md）。请集中确认活动/社团字段来源与取消后本人信息范围、同事务读取快照、现有表和索引可行性及固定集成基线；并说明Q-14所需设备/浏览器/网络、隔离环境、12轮独立账号及OPEN/FULL固定活动数据、重置与清理的可提供安排。推荐方案不占迁移编号、不改旧迁移，索引仅在真实EXPLAIN证明需要后协调。Story3.1收尾登记由你维护，2.7 AC2已随PR54完成且登记done；完整取消写入、HTTP与递补仍归3.3，不把它们作为本读功能循环依赖。请回复“同意S32-D2”或按章节列具体异议/替代文本及环境缺口；A需核对同版权限/页面和Q-14，C确认两人一致后才实施或执行。未执行的测试/参与者不得写成既成结果。

## D1→D2变更记录与PR54影响

D2仅更正前置状态及其实际影响，新增接口、DTO、分页/筛选/排序和Q-14建议未变，仍待A与B对S32-D2同版核对，未获得一致回复前不实施或定稿。协调消息版本同步为D2，避免以D1回复替代新版核对。

已读取PR54新增StudentCancellationEligibilityService：它要求可信STUDENT身份，在活动锁下读取本人当前记录与服务器时间，判断PUBLISHED、now<deadline及可取消参与状态；手动关闭和社团停用不额外阻止合规取消。该服务不写取消、不释放名额、不递补，不提供HTTP，资格结果不能缓存为未来写入许可。3.2拟议接口仅只读列表/私有详情/历史，不提供取消按钮，也不需要调用这个会取得活动写锁的资格服务；不得把其取消资格变成历史查询门禁。因此对本草案新增查询路由、DTO、读快照、索引和Q-14无具体实现影响，无需新增共享接口或迁移。未来完整学生取消→历史刷新由3.3集成，不能把PR54误作真实取消链路证据。

本次仅文档状态与影响核对，未改生产代码或故事状态，未执行任何测试、Q-14或发布消息。
