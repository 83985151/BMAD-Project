# C｜Story 3.1｜报名HTTP重报增量契约

基线72db280436d005403474c6f661c972a81bfedeeb，已含PR33及PR49。沿用已合并首次HTTP契约的路由、真实CurrentUser、STUDENT权限、Session/CSRF、公开DTO、no-store、动态候补位置和写入及首次结果投影同事务。本文只补原契约留下的重报字段接线，不重新讨论重报许可或旧意图保护。

POST /api/events/{eventId}/registrations：首次精确两字段requestId和expectedState=ABSENT；合法重报精确四字段requestId、expectedState=CANCELLED、expectedRound、expectedVersion。例如：{"requestId":"new-intent","expectedState":"CANCELLED","expectedRound":"1","expectedVersion":"2"}。

expectedRound/expectedVersion采用服务端公开结果同类十进制正BIGINT字符串：1至9223372036854775807，拒绝数字类型、0、负数、符号、前导零、空格、溢出或缺失。此为本轮HTTP技术接线选择，避免JavaScript大整数损失，不虚构A/B新增评审决定。ABSENT携轮次/版本、CANCELLED缺字段、未知字段、重复键、错误类型、额外顶层JSON或尾随垃圾均400 INVALID_REGISTRATION_INPUT/data=null，完全校验后才进入业务事务。

重报须以服务端本人当前主动取消结果的round/version、新requestId提交；expectedState是观察前置状态，不是指定目标状态。原requestId和完整请求体仅用于同意图重试；旧首次或跨轮次请求不会自动变成重报。相同requestId异参、过期前置条件沿既有Result.outcome/decision错误映射，冲突刷新、不生成新意图自动重发。

CREATED统一201 REGISTRATION_CREATED，合法同轮只读重复200 REGISTRATION_EXISTS；原HTTP用例事务已支持内部REAPPLY，保留原公开字段与Location。失败投影仍回滚重报当前/历史/请求/候补游标，不以内部创建意图当成功。GET本人结果仍是当前快照，不证明某requestId成败；无记录不说明在途POST失败。

恢复继续绑定原账号、活动及完整请求体；同账号重新登录获取新CSRF并由用户确认重发，换账号停止原操作，不能自动换requestId绕过。页面不保存Cookie/CSRF或身份权威数据。

本轮不新增学生取消、完整我的报名、历史列表、递补入口或迁移。已取消状态由合法夹具用于HTTP验收，真实取消→重报仍归Story3.3联合验收；完整Story3.1是否完成须按AC和交叉评审确认，不由技术接线自动标记。
