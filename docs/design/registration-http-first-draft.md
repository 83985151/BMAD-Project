# 首次报名 HTTP 与本人结果确认：最小契约草案

状态：A、B已分别确认其负责范围；C已对照51f36a5整合，无冲突；本轮补充严格JSON解析约定。未实现接口、未运行本轮产品测试。日期：2026-11-11；作者：C。
基线：`a6365a21541ce660843ebf32af1b92b79225ad91`（本轮 fetch 的 origin/main）；分支：`docs/C-registration-http-contract`。

## 1. 沿用内容与本次补空范围

沿用[原报名契约](registration-contract.md) R-B2/R-A3/R-C2、U1/U3/U4、I1/I2：身份来自服务端、首次声明不存在、同意图复用原请求、合法同轮重复只读、关闭/截止不阻止该重复分支、活动取消不得回放有效成功；候补排序键稳定而展示位置动态。沿用[已确认规则](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md)、[社团规则](club-management-contract.md)及[真实社团接入说明](../registration-club-integration.md)，不重新提出业务规则选择。

main 已具备真实 CurrentUser/角色校验、Session/CSRF、首次写入事务及真实 ClubService；来源为代码 CurrentUserProvider、AccessAuthorizer、RegistrationWriteService 和已合并 PR #19/#21/#27。旧契约中的“身份、锁、存储未实现”等为当时历史。本次将协议空缺整理为推荐方案；以下分别注明A/B确认来源及本轮补充，不将任一方评审扩大为接口已实现或测试通过。Story 3.1 仍为 draft，完整故事范围不随本草案完成。

### 本轮确认来源及状态

来源标识 R-A4：用户本轮提供的A原文“A侧评审结论：通过，身份、账号恢复和响应契约按以下要求确定”。本记录同步日期为2026-11-11；未提供独立评审时间或评论链接，不补造。R-A4确认第2节身份权限、第3节响应字段及POST新建201/合法重复200、第4节GET路径/200业务码/无记录与恢复语义，以及POST/GET响应Cache-Control: no-store。GET纳入Story 3.1最小交付，不推迟至3.2。

来源标识 R-B3：用户本轮提供的B回复，原评审基线为 [ca58e3d](https://github.com/83985151/BMAD-Project/commit/ca58e3df437c1526e2cd3bc1840bfe2acabd670e)，不是51f36a5。B从活动状态、错误映射及事务边界看无异议，确认：新增检查活动/关闭/截止/社团；合法同轮重复只读；READ_COMMITTED外层事务及活动锁内写入和首次投影、失败整体回滚；当前候补位置快照；本人查询不写入且不因关闭/截止/停用阻止已有结果；实施采用最新main的V1–V7迁移链，未知生命周期停止写入、取消不回放旧成功。B另建议严格解析拒绝空对象及合法对象后的额外JSON/尾随垃圾。本记录仅注明本轮同步，不补造独立评审时间或评论链接。

C本轮对照当前51f36a5763853aae3a963040b92e5a5d954f8a1f：其相对ca58e3d主要同步A身份、GET、恢复、字段、状态码/no-store及Story范围，未改变B已评审的事务、候补及状态语义。A/B意见无冲突：A负责身份恢复与响应消费，B确认活动/错误映射/事务/迁移范围；严格解析补充如下。B“无异议”不作为对A新增说明逐字重审的虚构记录。现无已发现的阻塞协议问题；未来main若新增迁移或活动状态，应在实施时重新核对，不能把V1–V7确认或旧49项V5测试当作最新完整迁移联调已通过。

## 2. 请求与身份

【A已确认，R-A4】两端点均需真实登录且角色 STUDENT，调用 `AccessAuthorizer.requireRole(STUDENT)` 取得 CurrentUser；userId 只取该返回值，不解析另一套 Session 或接受客户端身份。POST 沿用现有 Session CSRF；GET 只读，不要求写操作的 CSRF。沿用安全层401 AUTH_REQUIRED、403 ACCESS_DENIED及失效Session规则，不改变过滤器优先级。

推荐沿用 I1：`POST /api/events/{eventId}/registrations`，Content-Type 为 application/json；eventId 为正的十进制 BIGINT 路径标识。请求必须恰含两个字符串字段：

```json
{"requestId":"550e8400-e29b-41d4-a716-446655440000","expectedState":"ABSENT"}
```

- requestId 必填、非全空白、可精确 UTF-8 编码的1～128字节，沿用现有 requestBytes 校验；区分大小写和尾空格，不trim、不改写。推荐调用方生成UUID，但服务端不强制UUID格式。作用域为服务端用户＋活动＋REGISTER动作，不新增请求头版本。
- expectedState 本切片只接受精确字符串 ABSENT；它是前置观察，不是目标状态。不能缺省、传null或自动转换类型。
- 按R-B3及本轮用户要求，在此端点局部严格解析：空对象、缺字段、未知字段、重复JSON键、类型不符、额外查询参数、多个顶层JSON值，以及合法对象后的尾随垃圾内容一律400 INVALID_REGISTRATION_INPUT，不产生业务写入；不修改全局Jackson配置。包括 userId/studentId/role/state/waitOrder/expectedRound/expectedVersion，不能静默忽略。CANCELLED等请求不是本切片支持的重报输入。
- 必须完整消费请求体：恰有一个合法请求对象，后面只允许JSON空白直至EOF。不得只解析首个对象后忽略剩余输入；先完成整体解析和校验再进入报名业务事务。
- 错误体为 `{"code":"INVALID_REGISTRATION_INPUT","data":null,"message":"报名请求格式不正确","fieldErrors":{"request":"仅允许requestId和expectedState"}}`；fieldErrors仅用于输入错误，不回显敏感值。非JSON媒体类型415 UNSUPPORTED_MEDIA_TYPE。

## 3. 公开结果与映射

推荐统一包络 `{"code":"…","data":…}`；错误另外包含面向用户的message，必要时包含公开conflicts数组。不要序列化 Result、RegistrationDecision、reasons或数据库实体；先判断 Result.outcome，再映射其必要语义。拟新增事务编排入口，在同一非只读 READ_COMMITTED 外层事务、同一活动锁保护下调用现有 register 并组装首次公开响应；内部服务加入外层事务，不得在 register 已独立提交后再补查并假定仍处于原事务。当前结果与动态候补位置投影失败则整体回滚，外层事务提交成功后才发送成功响应。提交成功并不保证响应必达，网络中断仍按第4节确认结果。

【A已确认，R-A4】POST新创建201、合法重复200；POST与GET响应设置Cache-Control: no-store。data 为本人结果或null，结果字段固定：registrationId、eventId、round、version（全部十进制字符串）；participationState（EFFECTIVE/WAITLISTED/PROMOTED/CANCELLED/EVENT_INVALIDATED）；registeredAt（UTC ISO-8601，毫秒，如2026-11-11T08:00:00.123Z）；waitlistPosition（正整数或null）；publicCancellationReason（仅活动取消时可见公开原因，否则null）。不返回userId、他人名单、内部审核信息、原始requestId或排序键。后续状态枚举仅用于读已有记录，不提供这些状态的写入口。

以下表中新建201/重复200已获A确认；B在ca58e3d基线上对错误映射无异议。本表承接该映射，保持原策略的组合判断，不增加未讨论的业务优先级。

| 内部正常返回/异常语义 | HTTP / code（确认范围见上文） | data与行为 |
| --- | --- | --- |
| outcome=CREATED | 201 REGISTRATION_CREATED | 当前本人结果；Location指向下述GET |
| outcome=DECISION_ONLY，EXISTING | 200 REGISTRATION_EXISTS | 当前本人结果，同轮只读重复 |
| DECISION_ONLY，EVENT_CANCELLED | 409 EVENT_CANCELLED | 有本人记录则按活动取消投影为失效结果，原主动取消保留；无记录则null |
| DECISION_ONLY，REJECTED | 409，对应下列单项业务码 | data=null，不写入 |
| DECISION_ONLY，NEEDS_CONFIRMATION | 409 REGISTRATION_CONFLICT | data=null；conflicts为下列公开业务码的有序子集，提示刷新，不能执行新动作 |
| OUTSIDE_FIRST_SLICE | 409 REGISTRATION_ACTION_UNSUPPORTED | 不代表已创建；不触发重报 |
| 活动/社团不存在 | 404 RESOURCE_NOT_FOUND | 不泄露内部标识或SQL |
| ClubFailure停用 | 409 CLUB_DISABLED | 仅新增路径触发，不阻断合法重复 |
| 已知待审核/驳回生命周期 | 409 EVENT_NOT_OPEN | 不新增；不向学生返回内部审核内容 |
| 未知/不规范生命周期或内部不变量错误 | 500 INTERNAL_ERROR | 停止写入，服务端诊断，不当作普通成功/重试 |
| 数据库锁超时/死锁 | 409 REGISTRATION_BUSY | 整次回滚，不局部自动重试；先确认本人结果 |
| 其他未预期异常 | 500 INTERNAL_ERROR | 不泄露堆栈、凭据；客户端按结果未确认处理 |

沿用B已核对无异议的映射：公开单项业务码采用 REQUEST_MISMATCH、REQUEST_EXPIRED、REGISTRATION_CLOSED、DEADLINE_REACHED、EVENT_CANCELLED；组合conflicts按此顺序输出，数组成员来自显式映射而非直接导出内部枚举。本次只规定传输，不改变既有策略的组合判断或活动取消优先语义。若正常Result仍携CREATE意图但outcome不是CREATED，不得映射201；无法匹配的内部组合按500处理。

## 4. 本人当前结果与恢复

【A已确认，R-A4】纳入Story 3.1最小交付的原I2：`GET /api/events/{eventId}/registrations/me`，无请求体、无用户选择参数。200 REGISTRATION_CURRENT，data为本人当前结果；没有本人记录时统一200 REGISTRATION_ABSENT、data=null，包括合法格式但不存在活动的ID，不借此查询暴露活动存在性。POST/GET响应设置Cache-Control: no-store。非法路径ID按输入错误映射返回400，沿用B核对的错误映射。

查询仅从当前用户＋活动限定的记录读取，在同一只读查询快照中结合活动取消状态及候补位置；不调用register、不创建请求关联、不检查“社团必须启用”或“仍在报名期”。已有取消活动的本人记录可查，返回公开取消原因和失效投影，投影不冒充已落库失效事务。活动取消时位置null；不返回活动其他隐藏资料，也不提供历史列表。关闭、截止、社团停用仍可确认已有本人结果。

【A已确认，R-A4】恢复上下文绑定原学生ID、原活动ID及完整原始POST请求体；客户端绑定仅作交互保护，后端身份始终以CurrentUser为准，不将绑定用户ID加入请求。401后重新登录，必须以服务端 `/api/auth/me` 返回的真实userId核对原学生身份；只有账号一致、活动一致时，才允许用户确认后重发原请求；切换账号时停止原操作恢复，不得自动使用新账号提交旧请求，也不得生成新requestId规避原请求。

响应丢失时先在上述同主体、同活动条件下GET本人当前结果：有记录则展示当前事实，GET不证明某个requestId成功或失败；无记录只表示查询快照尚无已提交结果，不能据此断言在途POST失败。需要确认原意图时完整重发同一POST及requestId，由既有锁和关联处理重复；不换标识、不补造轮次。重新认证后使用当前Session的有效CSRF，保持原业务请求不变；409冲突提示刷新，不自动转译为重报。无需新增历史响应回放或后台重试系统。

## 5. 候补字段

waitOrder是内部持久排序键，允许空洞，重复不能重置，不等于“前面有几人”。【A已确认返回字段，R-A4】本次返回动态waitlistPosition，不返回持久排序键；以下计算及事务安排已获B在R-B3确认：在同一查询快照中，按该活动当前WAITLISTED且排序键不大于本人键的记录数计算，第一名为1。非候补或活动已取消时null；关闭/截止/社团停用保留队列位置。POST和GET采用相同的字段投影语义，位置仅是本次读取时的快照，可随后变化。POST按第3节在外层事务及活动锁内完成当前结果与位置读取、组装，投影失败整体回滚，提交成功后发送响应；独立GET采用只读查询快照，不调用报名写入。即使提交成功，响应仍可能丢失，通过本人查询及原请求重试确认，不能承诺响应必达。

## 6. 必要验收与边界

建议实施时只覆盖以下核心场景，不要求本草案阶段执行：

1. 真实Session学生＋CSRF首次有名额201、满额候补201；ID字符串、UTC毫秒及候补位置正确。
2. 未登录、错误角色、无/错误CSRF、伪造身份被拒绝，报名数据不变；只可查询本人。
   严格JSON解析使用有效学生Session与CSRF参数化验收：`{}`；仅requestId或仅expectedState；合法字段外另带未知字段；重复键/类型错误；合法请求对象后接第二个对象、数组或标量；合法对象后接非JSON垃圾。均400 INVALID_REGISTRATION_INPUT、data=null，当前/历史/请求关联/队列四表快照不变。单个合法对象后仅JSON空白为正向对照，不因尾随空白误拒绝。复用现有断言，不新增复杂故障条件。
3. 同requestId重试及合法不同标识重复200且同一记录，历史/关联/游标不重复；关闭、截止、社团停用后仍符合既定只读重复语义。
4. 新增遇关闭、截止、停用或活动取消按表返回且不写入；同键不一致/过期/组合错误的映射及无记录GET返回稳定。
5. 丢失POST响应后GET与原请求重试能恢复本人结果；在途未提交时GET无记录不误报失败；同账号重新登录后经用户确认才重发，换账号或活动不匹配停止恢复、不提交。首次投影失败整体回滚，提交后响应丢失仍可确认。候补键有空洞时位置按当前候补数计算，不直接用键。
6. 真实隔离MySQL基本异常回滚及必要的最后名额并发，复用已有事务证据，针对HTTP新增集成验证；实施时采用最新main的V1–V7实际迁移链，并保存真实验证及清理结果；若链继续增长则重新核对兼容性。不能将原49项仅应用V5的证据称为V1–V7接口验证。

【A已确认范围，R-A4】本切片不实现真实重报、取消/递补写动作、页面、完整我的报名、活动取消批量失效协调、容量联动、全部状态机或完整NFR。查询失效投影不代替这些写入服务。Story 3.1 AC-7的合法重报仍是后续必须落实的要求，不能省略或视为移出Story 3.1；真实取消/递补及完整我的报名按各自故事推进。本切片不代表整个Story 3.1完成。A/B分别确认其负责范围，C已整合本轮意见；后续接口实现需另行授权，届时按最新main核对迁移并执行必要验收。本草案不修改已确认规则、迁移或故事完成状态；仅提交文档供评审，不代表获准实现接口。
