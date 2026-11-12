---
title: 'Story 2.6 容量调整B侧本地准备'
type: 'feature'
created: '2026-11-11'
status: 'in-review'
route: 'dispatch'
baseline_commit: '8c896bb2208a91c7333b6ac3657cf5d688063e48'
review_loop_iteration: 0
context: ['{project-root}/project-context.md', '{project-root}/docs/design/capacity-adjustment-plan.md']
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

我（谭园园，B）先完成容量调整的B侧接口、负责人页面及本地测试；2.4/2.5未完成不阻止独立准备。暂不推送或创建PR，不宣称真实报名联调或完整Story2.6完成。

## Boundaries & Constraints

仅当前本社团CLUB_MANAGER、社团启用、PUBLISHED且锁后now<deadline可调额；关闭后仍可调但不递补、不重开。容量为INT正整数且≥最新真实占额（含PROMOTED），仅未关闭的扩容调用C同事务递补。核心字段、归属、创建时间及状态不变。沿用A身份/CSRF、活动→用户/归属→社团锁序、READ_COMMITTED及UTC毫秒；失败整体回滚。

C门面尚未提供：本轮只定义B侧协作端口，不实现C报名生产逻辑。缺少唯一可用适配器时拒绝所有容量写入，零写入；读取占额/剩余为未取得，不能伪装0。测试适配器只在测试代码出现，不作为真实C集成证据。不改旧迁移、日常库及2.4/2.5代码；PR26后续合并时再同步。

## I/O & Edge-Case Matrix

| Given | When | Then |
| --- | --- | --- |
| C未就绪 | 读取/调额 | 明示未就绪，未知人数非0，拒绝写入 |
| 测试适配器可用且合规 | 调额 | 原ID容量变更，只有开放期扩容调用递补 |
| 手动关闭且未截止 | 调额 | 合法调额，不调用递补、不重开 |
| 截止/取消/非发布/停用 | 调额 | 拒绝，零写入 |
| 非法或额外字段、越权、旧快照 | 提交 | 400/401/403/404/409，保留原数据 |
| 占额增加、并发调额或递补失败 | 提交 | 锁后判断，冲突或容量/关联变化一起回滚 |
| 网络结果未知 | 重试 | 先核实，不自动重放，输入不被旧响应覆盖 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/event/`：复用Repository.lock、editToken、BusinessTime；独立控制器避免改PR26构造器。
- `backend/src/main/java/cn/edu/club/club/ClubService.java`：lockMembership及requireActiveClub，归属先于停用反馈。
- `backend/src/main/java/cn/edu/club/registration/persistence/JdbcRegistrationRepository.java`：C已有occupied，仅为未来适配参考，B不直接依赖或改写报名表。
- `frontend/src/components/EventEditor.vue`、`EventCreation.vue`：复用身份隔离、核实/超时与父层更新模式，容量独立组件。

## Tasks & Acceptance

- [x] `backend/src/main/java/cn/edu/club/event/RegistrationCapacitySupport.java`、`EventCapacityService.java`：可选唯一端口及原子编排，未就绪默认拒绝，不造默认0适配器。
- [x] 同目录`EventCapacityController.java`、`EventCapacityInput.java`、`EventCapacityExceptionHandler.java`、`EventCreationRepository.java`：GET/PATCH `/api/manager/events/{eventId}/capacity`，只接受capacity、If-Match，持锁后最新占额检查，只更新容量。
- [x] `frontend/src/components/EventCapacity.vue`、`EventCreation.vue`：就绪/未就绪、字段反馈、确认、核实、输入保留；401沿用App清理。
- [x] `backend/src/test/java/cn/edu/club/event/EventCapacity*Test.java`、对应Vue及父层测试、`scripts/Test-EventCapacity.ps1`：覆盖矩阵，真实MySQL验证B行锁/授权/回滚；测试适配器明确标记，不冒称C生产递补。
- [x] `docs/verification/event-capacity-preparation.md`及JSON、README、2.6故事/进度：分别记录真实证据与缺口，C适配器/2.5/PR26依赖仍保留。

## Implementation Notes

GET返回活动容量快照与协作就绪标记；未取得占额/剩余返回null。缺少唯一适配器时PATCH返回409 REGISTRATION_CAPACITY_NOT_READY；服务端先校验授权、字段、归属、状态、时间与快照。端口签名按现有提案occupied/promoteWaitlisted；将其标为本地候选契约，待C核对。相同容量在全部检查后no-op、不递补；异常和不合理协作返回触发回滚。If-Match只代表活动快照，不能代替锁内人数统计。

测试资源：隔离MySQL8.4.13在工作区work/mysql-runtime/mysql-8.4.13-winx64；前端同锁依赖work/pending-event-edit-frontend/node_modules。E盘exec_command需require_escalated；Maven同时-gs/-s tools/maven-central-settings.xml，TEMP/TMP及MAVEN_OPTS指向工作区work/bmad-temp。复用隔离验证器和精确锁等待观测，仅清理自己创建的实例；不递归调用bmad-build、不自行派生代理。

## Spec Change Log

- 2026-11-12 用户明确要求同步最新信息并推送Story2.6、创建PR交C评审，取代最初仅本地/不推送约束；冻结块保留批准时历史。完整故事仍in-progress，本规格进入B侧准备交叉评审。

## Review Triage Log
| 编号/来源 | 判定 | 证据与处理 |
| --- | --- | --- |
| B1 首次读取默认输入 | low / patch | 初次GET虽更新快照却保留旧props容量；未输入时可能默认提出恢复旧容量。仅在既有revision检查通过时采用读取值，补回归。 |
| B2 核实面板信息 | low / patch | 面板只显示lifecycle，未显示已关闭/协作就绪/可调额；补展示已有响应字段，不增加业务规则。 |
| B3 过期响应清标记 | medium / patch | save成功及确定失败分支在active/generation检查前移除同用户活动标记；离开后旧响应可影响新实例。将现有检查移到清标记前，并复现同key重挂载场景。 |
| B4 清标记失败反馈 | low / reject | removeItem异常被忽略时下一次进入会保守要求核实；不产生重复写入或数据损坏。仅在会话存储异常时出现，额外生产分支复杂度不值此低频反馈问题，补现有恢复分支测试。 |
| B5 截止后按钮 | false / reject | 页面展示的是服务器快照资格，确认文字明确保存时重查；EventCapacityService锁后now>=deadline拒绝且已有真实等待后截止测试，不存在截止后写入。客户端时钟不能成为资格依据。 |
| B6 修复已超容量数据 | false / reject | 所有合法报名/调额均锁同活动且禁止超额，本轮未提供破损数据修复动作；count>现容量表示协作不合理，按批准边界拒绝正确。未证明正常生产路径可到达需修复情形。 |
| B7 协作异常回滚覆盖 | medium / patch | 现有真实库仅异常/负数回滚，未覆盖协作改核心字段及合法范围递补数与最终占额不符；扩展测试适配器和断言，验证共同回滚。 |
| B8 会话存储异常覆盖 | medium / patch | 已实现get/set/remove异常分支但测试未执行；补异常输入保留/禁止无标记PATCH/核实失败保留状态测试。 |
| B9 真实服务器HTTP | false / reject | 验证文档明确本轮未做真实服务器Session HTTP，只报告实际SecurityFilterChain MVC和App模拟请求；没有声称HTTP集成已验收，因此不是被漏报的验收成功。真实联调缺口原文保留。 |
| B10 键盘焦点 | low / patch | 新确认/核实内容出现未移动焦点；在现有面板加本地ref/焦点操作，返回恢复输入焦点，组件测试覆盖，不宣称浏览器视觉验收。 |
| V1 核心字段协作回滚 | medium / patch | 验证层检索确认expected.equals(after)删除将不被现有测试发现；与B7同根因，但本条单独记录，补真实库核心字段/报名/历史回滚断言。 |

边界审阅无发现。上述patch合并执行，但每项判定单独保留。未新增团队规则、生产C适配器或NFR通过声明。

## Verification

MVC/安全链、Vue及父组件覆盖矩阵；隔离MySQL测试真实占额查询夹具、容量/报名并发、关闭/截止/停用/调离、旧快照及测试递补失败回滚。明确夹具与C生产代码的差别；前端构建及原创建/编辑回归。实际执行后填结果，不预记通过；不执行日常库迁移。

### 2026-11-11 实际本地结果

B侧准备任务已实现并本地验证，详见`docs/verification/event-capacity-preparation.md`及JSON：容量23/23、8条精确锁等待；原创建/编辑32/32；前端96/96及构建；普通后端164通过、106跳过；环境恢复29项。无C生产适配器、未完成真实报名联调或完整Story2.6、未推送/PR，故事保持in-progress。

内部审阅patch已按逐项记录完成，根代理独立重跑容量23/23及8条等待、Vue96/96和构建、普通后端164通过/106跳过、环境恢复29。该spec的本地准备范围完成；完整Story2.6仍in-progress，未推送/PR。

### PR26已合并同步

2026-11-11已合入main a6365a2，保留审核/重提及容量功能，核实/保存容量时保留已显示审核意见；五处冲突已解决。容量23/23、审核22/22、前端133/133和构建，普通后端174通过/118环境跳过，环境恢复29通过。原冻结块描述的是批准时状态，PR26同步待办现已完成；真实C和2.5依赖继续保留，未推送/PR。

### PR32合并后提交C评审（2026-11-12）

已同步origin/main 06c89434c58ef875a94649c9952c6b20123a517e，包含PR29、PR31和PR32。README与sprint状态冲突分别保留双方内容，不回退A查询功能。学生列表/详情代码已合入，不再称其尚未实现；容量变更后的学生展示与真实C生产适配仍需联调。未混入2.7/2.8。

最终复测容量23/23、8组精确锁等待；前端139/139及生产构建；普通后端305项中184通过、121环境门控跳过，失败/错误0；环境恢复29/29。审核22/22是此前PR26同步证据，本次不声称重跑；未做真实HTTP/P95或浏览器视觉验收。详见更新的验证记录及JSON。完整Story2.6保持in-progress，提交C正式评审。
