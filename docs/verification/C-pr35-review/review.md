# C｜PR #35 交叉评审｜Story 2.7 关闭报名准备切片

日期2026-11-12。固定head **2cbfd6955ce90f9890ebffa35d6f7ae7ce7c5d6d**；本次fetch main/base **06c89434c58ef875a94649c9952c6b20123a517e**。指定Clash7890、HTTP/1.1成功获取。未认证API404后，使用Git已配置凭据只读访问GitHub REST成功：PR open、非draft、未merged；普通评论、正式评审、行评论均为空。该状态限定本次读取，不推断随后变更。

已读取AGENTS、GIT_WORKFLOW、project-context、分工、confirmed-business-rules（BR03/04/08及2026-11-11关闭资格补充）、Story2.7、spec-2-7-close-registration及作者验证材料。按B→C交叉评审职责，本轮只审查PR35增量，不处理PR34/3.1开发/性能测试。原工作区和旧证据不切换不覆盖。独立detached worktree review-pr35-close，经ASCII别名F:/BMAD-PR35-review运行。

## 范围与实现核对

- EventRegistrationClosureService.java:25～33：A统一入口要求CLUB_MANAGER；强制非只读READ_COMMITTED同数据源实际连接，活动行FOR UPDATE后锁当前用户/归属/社团，先归属授权后社团启用检查。不是只隐藏按钮。
- 同文件:36～40及49～59：首次只允许PUBLISHED、有效快照且锁后UTC毫秒now<deadline；等待社团锁后才取服务器时间，截止相等拒绝。取消/未知等非发布状态不进入幂等分支。已关闭合法重复返回已关闭，先于快照和截止检查，但角色/当前归属/社团启用仍检查；没有重开路由。
- EventCreationRepository.java:43～60：检查事务绑定、实际连接非自动提交及隔离级别；只UPDATE registration_closed=TRUE，不更改生命周期、容量、内容、审核或报名表。与JdbcEventRegistrationAccess锁同一club_event主键。
- 控制器只接受单个空JSON对象，尾随JSON及身份/状态额外字段拒绝；MVC覆盖CSRF、角色、资源归属、停用、状态/截止及幂等响应。没有在本轮运行真实HTTP安全栈，不能称全端到端。
- 前端未知结果先GET核实；仍开放时保留未知提示，只有再次显式确认才重试同一幂等关闭，不自动POST重放。恢复标记、代次检查及活动/身份切换保护由组件测试验证，没有声称人工视觉验收。

## C独立实际执行

先检查Test-EventRegistrationClosure.ps1：新随机端口、全新datadir，修改账号前核验@@datadir；业务账号仅本库、独立只读观测账号仅三张performance_schema表。仅新实例skip-log-bin，finally限定本次进程并恢复环境，不操作日常开发库。

```powershell
./scripts/Test-EventRegistrationClosure.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4' -Offline
# git archive固定提交的frontend至实际ASCII目录F:/C-pr35-frontend-2cbfd69后：
npm ci --offline
npm test -- src/components/EventRegistrationClosure.test.js src/event-app.test.js
npm run build
```

Maven同时使用项目-gs/-s。MySQL8.4.13隔离实例f5c8554e2309；实际 **22项通过（MySQL12、MVC10）、失败/错误/跳过均0、BUILD SUCCESS、完整脚本退出0**。前端实际 **30项通过（关闭组件21、相关App9），构建通过**。不是照抄B的前端133项或普通回归数量；未运行其全量回归、环境恢复故障专项、HTTP或NFR。

十条实际精确等待记录：关闭→报名、报名→关闭、关闭→关闭、归属→关闭、停用→关闭、截止→关闭、取消→关闭、未知→关闭、关闭→停用、关闭→归属。测试/脚本双重核对两侧连接、同schema/表、PRIMARY/RECORD、两侧主键、WAITING/GRANTED；放锁前Future未结束，反向连接和错误键不能匹配。每场景恰一条，记录见mysql-summary.json，不能复用B连接编号。本次两侧连接103/102及112/111分别绑定活动5/6，证明关闭与真实首次报名服务双向争锁。

幂等零写入使用测试触发器计数；首次关闭只改标志，对四张报名表和审核历史做快照保留核对。外层事务抛错和真实服务写后响应重读抛错均验证数据库整体回滚、关联数据不损坏。真实首次有效/候补由现有RegistrationWriteService产生，不是把直接INSERT夹具称为报名服务；账号、活动创建/发布准备和取消/未知竞争状态仍有受控夹具，按其真实范围解释。

## 未验证边界及问题

本轮未发现需要B修复的确定性阻断问题。以下边界是未交付联动，不当作已通过：

1. 取消、自动递补尚无真实生产链路参与；只证明关闭保留已有记录并阻止真实首次新增。不能把无自动递补调用等同于已验证未来取消/扩容服务都正确拒绝转正。
2. 截止前学生取消仍属C后续联动；本PR文案不作为真实取消能力证据。
3. 学生公开详情/展示、真实HTTP及CSRF会话全链路、视觉/可用性和完整NFR未独立验收。审核及取消状态竞争的SQL/暂停钩子不冒充真实取消服务。
4. 字段/时间/归属守卫与幂等按本轮已确认的关闭规则收敛，不扩大Q06其他生命周期决定。

V1～V7无修改、无新迁移、未改C生产报名代码。Story2.7文档保持准备切片/未完整完成，不能标done。

## 结论交用户确认

**建议本限定准备切片可合并，无新增阻断项；完整Story2.7不可据此判定完成。** 此为C交叉评审建议，等待用户确认；本轮没有发送GitHub评审、Approve、合并、提交或推送。若作者后续修改head，需复核相应差异后再决定，不将本结论自动覆盖新提交。

## 证据

[独立摘要](independent-summary.json)、[MySQL脚本原始输出](mysql-console.txt)、[Maven原始日志](maven-output.txt)、[套件与十条观测](mysql-summary.json)、[前端定向测试](frontend-test-output.txt)、[前端构建](frontend-build-output.txt)、[安装输出](npm-ci-output.txt)。源码及测试脚本哈希记录于独立摘要。B原event-registration-closure.json/md未覆盖。本次路径mysqld/java进程残留0；不导出数据库/凭据XML、Cookie/token或Surefire系统属性XML，独立诊断留忽略目录。
