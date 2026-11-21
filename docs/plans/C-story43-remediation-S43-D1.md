# S43-D1：管理员异常报名处置完整候选方案

2026-11-21；状态：待A/B同版确认；仅方案、作者自查，不实施产品、不跑测试、不改故事状态。

## 基线与已核事实

origin/main及任务HEAD=4d72d3b2a3d0efb182dfe285b054e81d0cabe309（PR74实际merge）；独立F:/BMAD-C-story43-plan、codex/C-story43-remediation-plan。原入口与所有既有任务工作区、未跟踪文件及stash未动。git merge-base --is-ancestor确认3.3实现4f86694、3.5实现063eac4、4.2实现head3628231均为main祖先；Git log显示3.3 PR61 merge2339509、3.5 PR63 merge1264f92、4.1 PR69 merge839fd7f、4.2 PR72 mergec778781。这些是本地真实Git历史，不用故事draft/done或API候选SHA代替依赖合并事实。

已读AGENTS、GIT_WORKFLOW、project-context、分工、confirmed-business-rules、prd FR-009、4.1/4.2/4.3及admin-audit-query-contract。FR-009只有处理异常并留操作者/时间/对象/原因，未给异常分类和允许动作；Story4.3明确“管理员取消有效/候补”仍是未批准候选。4.1只读全局活动且明确不含报名名单；4.2冻结为EVENT审核/下架两来源，REGISTRATION返回空。不能用学生registration_history伪装管理员处置。

## 推荐的有限业务候选（全部待确认）

异常识别推荐仅“管理员基于线下核实登记的违规参与”，非系统自动判违规、不做行为评分或自动修复。界面文案明确人工核实，必须选择MANUAL_POLICY_VIOLATION并填写原因；不能把重复合法报名、正常候补或活动取消自动判异常。数据库人数超额/队列缺损/历史缺失只显示不可处置的完整性告警及人工调查提示，不开放自动修复SQL。

最小动作只ADMIN_CANCEL，对象当前EFFECTIVE/PROMOTED/WAITLISTED；无强制报名、强制转正、恢复、改队列优先级、直接改活动/容量、删除记录。推荐仅PUBLISHED且now<deadline时可写，手动关闭允许退出但不递补；截止后、活动取消、其他生命周期拒绝。社团停用历史可查，推荐仍允许此只减参与动作但不触发新增递补；该例外需A确认。若不同意该边界，替换确定状态表，不据猜测开发。

有效/已转正→ADMIN_CANCELLED释放一额，正常开放且社团有效且锁后now<deadline时按原wait_seq最小合法候补只转一人；WAITLISTED→ADMIN_CANCELLED只退出队列不释放名额、不递补；手动关闭不转正。新状态推荐阻止该活动自助重报，避免违规取消马上重报绕过；不误用CANCELLED，因为现有REAPPLY只接受学生CANCELLED。若允许再报名必须由A明确资格和轮次，不新增恢复入口。其余候补相对顺序及高水位不回退，展示位置从当前队列重算。

管理员原因推荐1–1000 Unicode码点、去首尾空白后非空；保留原提交文本用于幂等比对，长度按规范化后文本校验。学生/负责人仅见“管理员取消”及发生时间、不见内部理由或操作者；管理员4.2可见完整理由。活动取消公开原因继续仅按已确认规则披露，不混入管理内部原因。

## 页面、接口与错误候选

4.1活动详情增加“报名处置”入口，独立管理员页按活动读取当前报名与真实管理处置历史；不扩4.1原返回字段。仅展示username、报名ID/轮次版本、状态、UTC报名时间、候补位置和服务端eligible/action/blockReason；无姓名学号联系方式。选择动作→显示影响、原因、确认→提交，禁止任意目标状态输入；失败不乐观改名单。401清身份，403提示权限，409刷新并提示对象变化；网络不确定保持同requestId手动确认重试，不生成新requestId重放。身份上下文/请求代际沿用现有App安全规则。

候选GET /api/admin/events/{eventId}/registrations?view=current|history&after=...：固定50行、稳定服务端游标，当前按registrationId，历史按时间+唯一ID；不支持客户端任意sort/limit、不承诺跨请求快照。候选POST /api/admin/events/{eventId}/registrations/{registrationId}/remediations：{requestId,expectedRound,expectedVersion,action:'ADMIN_CANCEL',abnormalType,reason}；可信操作者取Session，不能接受userId/role/forceState。响应200 {code,data:{receipt,current,promotedRegistrationId?}}，ID/轮次/版本十进制字符串、UTC毫秒Z时间。

400 INVALID_REMEDIATION_INPUT；401 AUTH_REQUIRED；403 ACCESS_DENIED（保留CSRF）；404 EVENT_NOT_FOUND/REGISTRATION_NOT_FOUND；409 REMEDIATION_CONFLICT（轮次/版本变化）、REMEDIATION_REQUEST_MISMATCH（同key异参）、EVENT_CANCELLED、DEADLINE_REACHED、EVENT_NOT_OPEN、REMEDIATION_BUSY；500通用失败不泄SQL。动作白名单和参数非法均不能绕鉴权。首次成功或同key同参确认均200且同一receipt；先查成功凭据再判当前截止/取消以确认历史成功，不再次写。不同key过期版本拒绝，不把新一轮目标当旧请求成功；同key异参即使状态已变仍409。

## 代码复用与数据/事务

复用RegistrationWriteService活动锁约定、StudentCancellationService活动→报名稳定主键锁序/RC写事务与RR只读凭据确认、CapacityPromotionRepository候补选择和转正、BusinessTime锁后时间、MyRegistrations/ManagerRoster投影。不能直接调用学生cancel：其可信用户=学生、STUDENT_CANCEL原因和CANCELLED允许重报语义不适用于ADMIN。新增管理员应用服务协调同事务，报名及队列仅C报名模块写，活动模块只读锁接口，4.2来源扩展经共享契约。

当前V4状态及history action CHECK不含ADMIN_CANCELLED/ADMIN_CANCEL；所以推荐方案确需追加迁移：扩当前/历史状态及动作允许值；追加管理员处置审计/幂等receipt表（主键、requestId+actor唯一、registrationId/eventId、expected/after round/version、from/to、异常类型、原因、可信actor、UTC完成时间），与状态/队列/转正历史同事务。可以一表兼审计receipt，避免重复事实。V9转正source限制也要核对并按需扩新ADMIN_CANCEL来源。不修改V1–V10、不分配新编号，编号由B协调；此阶段不写DDL。不得为管理员改写旧学生历史，不回填虚构管理记录。

事务：鉴权→参数→成功凭据确认；首次锁活动→稳定报名行→资格/版本/截止重检→状态更新→仅允许时选候补/转正→追加报名变化历史+真实管理员audit/receipt→提交。异常含审计失败整体回滚，事务不拆为异步补审计。提交不明通过同key确认；死锁/超时返回可重试忙，保持同key。测试验证真正DB状态/历史/队列/receipt，不凭HTTP成功推断原子性。

4.2扩展需REGISTRATION:<remediationId>来源、objectId=registrationId、eventId独立详情字段，动作ADMIN_CANCEL；合并游标新增来源rank并明确相同时刻顺序、旧游标兼容/失效规则；不能把原Row.eventId直接当全部对象ID。列表公共字段延用，报名标识不放敏感原因给学生；新增详情允许字段由同版contract固定。AdminAuditRecordRepository目前UNION两来源且service只识别现有来源，必须真实扩展repository/service/controller/前端action与objectType白名单，再用真实管理员写入复测。

## 集中交付与验收矩阵

实施一次交付包含管理员页面/接口/领域服务、必要追加迁移、本人记录/名单/导出新状态、4.2真实审计接入、README、自动化及原始证据；不拆成接口/页面/证据多个未闭环交付。

|场景|作者补证与预期|复核/真人/NFR边界|
|---|---|---|
|真实HTTP授权/CSRF|匿名401、学生负责人403、管理员可操作；目标归属/不存在/伪造actor无越权|A独立代码与证据复核；不扩大为浏览器验收|
|有效/候补与原因|含PROMOTED的转换、释放/不释放、同事务真实audit；空白/Unicode长度；公开范围|真人确认文案及可见信息|
|关闭/截止/取消/停用|按批准表锁后边界；关闭不转正、取消不恢复|旧取消关闭规则直接引用，管理员新路径补测|
|重复/过期/提交不明|同key同参一次副作用、异参409、旧版本409，后续状态变化仍可确认旧成功|不伪造网络断开，故障注入与物理断网分开|
|并发|隔离MySQL屏障控制新报名/学生取消/扩容/关闭/活动取消/同管理员重复；最终容量队列历史一致|单独NFR阈值沿既定标准；未实际运行NOT_RUN|
|回滚|审计/转正/receipt注入失败，所有状态/队列/成功审计零提交|真实事务必须MySQL，mock不代替|
|4.2查询|真正POST处置产生REGISTRATION记录，动作筛选/详情/混合来源相同时间游标无重漏，内部字段不外泄|旧EVENT证据复用仅其原范围|
|关联页面|本人/负责人刷新新状态、无内部原因；导出真实xlsx兼容新状态，页面身份切换旧响应丢弃|真人浏览器/桌面另记，不以单元测试替代|

历史入口：docs/verification/C-student-cancellation-http/summary.json及restart/summary.json可复用原学生路径原子性/重启事实；docs/verification/story28-closeout-audit.md仅活动取消旧范围。4.2对应已合入代码及测试只证明原EVENT范围，不能充当未来REGISTRATION真实动作通过。实施前逐条核对源码hash与证据范围，充分证据不全量重跑。新事务并发测试隔离MySQL，Maven用项目-gs/-s，测试后核实进程端口及环境恢复；不碰日常库。本阶段执行测试0次，所有本表新验收NOT_RUN；作者自查文档一致性，不独立复核。

## 一次转发A/B的完整协调正文

A、B：请按S43-D1同版集中回复以下事项，当前全部只是候选，未实施产品。

A业务/页面/PRD：A1是否采纳“人工核实违规参与”唯一类型+ADMIN_CANCEL有效/转正/候补，排除自动判违规和数据修复？推荐采纳，影响白名单及FR-009验收。A2资格推荐PUBLISHED且截止前、手动关闭可取消但不转正、已取消/截止后拒绝；社团停用允许减参与但不递补，是否同意？影响边界矩阵。A3推荐ADMIN_CANCELLED禁止自助重报、无恢复入口，是否同意？影响轮次/页面状态及防绕过验收。A4原因1–1000码点非空，完整理由仅ADMIN，学生负责人只见管理员取消状态时间；是否同意？影响隐私/文案。请A将最终动作/边界/可见信息落实PRD及确定AC，不以旧条件AC当已批准。

B共享工程：B1请确认追加状态/history动作约束和一表审计receipt的必要结构、迁移版本协调，C不预占编号；旧表迁移不可改。B2确认4.2扩REGISTRATION:<id>、objectId报名ID、eventId详情、新动作/来源rank与旧游标兼容方案（推荐新增最高rank，旧合法游标按原rank继续；源码协议需明确版本验证），以及真实动作接入责任边界。B3确认管理员新read/write接口、错误码、expected轮次版本+requestId幂等与Session/CSRF约束不冲突；不把学生取消接口改成管理员接口。影响工程集成和HTTP/游标/回滚验收。

A/B必须同版共同决定：J1完整状态转换与名额递补表（含关闭/截止/取消/停用/禁止重报）；J2公开状态/内部理由和4.2字段模型共享契约；J3幂等凭据与历史/审计原子边界及迁移结构。推荐以上表述作为同版契约初稿。只有两人均明确回复同一版本且一致、A需求条款落地+B契约/迁移协调完成后，才能启动依赖产品实施；一方同意不视为共同批准，分歧集中记录后再定，不以技术默认填业务空白。

C负责集中实现与作者证据，A评审及修复后复核，B协调工程/契约；代码涉及B独立修改仍按B→C评审。已确认截止比较/关闭不递补/取消失效不重开/Session与CSRF/报名唯一不重复询问。

## 待发布的PR材料（本地草稿，不实际发布）

标题：C｜Story 4.3｜提出管理员异常报名处置方案 S43-D1
源分支codex/C-story43-remediation-plan，目标main。正文：本PR仅供同版业务与共享契约确认，基线4d72d3b；记录有限管理员动作、状态/截止及候补影响、真实管理审计、幂等/事务/迁移及集中验收方案。管理员取消仍为候选。未修改产品、迁移、测试或故事状态，未执行产品测试；待A/B一致决定后另行授权实施。评审安排C→A，B确认工程影响。检查：作者核对Git祖先/实际代码/冻结契约及候选标识；独立复核、真人验收与新功能NFR均NOT_RUN。

作者自查：无API候选基线、无已批准虚构、无测试PASS预填、无新迁移编号、无故事done；仅此文档新增。未创建PR、评论或发送团队消息。

完整Git补记：4.1 merge839fd7f6878661d50d83d3a507eb171adead1156，第二父实现head7df3a868c6cfaeaf989dd6b842e5d42b6fdf0d72；4.2 mergec778781e4d4c71a2adccfd2254ef0a05a830f695，第二父实现head3628231795443b988fcbf17d785246f40189f341。完整PR正文已内嵌于上节；额外本地PR草稿不属本次提交范围。
