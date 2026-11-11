---
title: 'Story 2.2 修改本社团待审核活动'
type: 'feature'
created: '2026-11-11'
status: 'done'
route: 'dispatch'
baseline_commit: 'd5cef34433deb34f61e0c7a88986976c1a495355'
review_loop_iteration: 0
context: ['{project-root}/project-context.md', '{project-root}/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md', '{project-root}/_bmad-output/planning-artifacts/club-event-registration/stories/2-2-edit-pending-event.md']
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

我（谭园园，B）实现本社团待审核活动编辑。用户已确认先前方案及时间规则，并于本轮明确继续实现；PR18/20已合并，C正式评审仍在交付后进行。

## Boundaries & Constraints

仅CLUB_MANAGER、本社团启用时可写PENDING_REVIEW；身份来自A，归属每次读数据库。复用2.1的标题/纯文本内容/地点/容量/截止/开始六字段校验，UTC毫秒存储、北京时间填写。锁后now < deadline < startsAt，过期须先改为未来时间。ID、社团、创建时间及状态不变。草稿、驳回重提、审核发布和报名不在本故事；不改V1–V6，不升级日常库，不推送/评论/合并。

## I/O & Edge-Case Matrix

| 场景 | 预期 |
| --- | --- |
| 合法编辑 | 原ID原归属保存、刷新一致，仍待审核 |
| 字段/额外字段/时间错误 | 400字段反馈，原数据保留 |
| 匿名/其他角色/跨社团或未分配 | 401/403/404，零写入 |
| 社团停用 | 保留已有读取，保存409 |
| 状态非待审核/未知或旧快照 | 冲突409，不能覆盖最新内容/状态 |
| 断网/超时 | 结果未知，先核实，不自动重放 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/event/`：EventCreationInput/Repository/Controller和BusinessTime可复用。
- `backend/src/main/java/cn/edu/club/club/ClubService.java`：已有活动先锁活动再lockMembership；先确认资源归属再检查社团启用，避免越权泄露状态。
- `frontend/src/components/EventCreation.vue`：保留创建，接入独立EventEditor.vue。
- `frontend/src/App.vue`：clubRequest现会丢options.headers；保留If-Match并确保CSRF取自当前认证，维持401清理及无自动重放。
- `scripts/Test-EventCreation.ps1`、`Test-EventCreationHttp.ps1`：复用隔离MySQL、只读观测及精确环境恢复，不重复写大型启动器。

## Tasks & Acceptance

- [x] `backend/src/main/java/cn/edu/club/event/EventCreationRepository.java`：活动锁读取和六字段更新；活动→用户/归属→社团统一锁序。
- [x] `backend/src/main/java/cn/edu/club/event/PendingEventEditService.java`、`ManagerEventController.java`、`EventCreationExceptionHandler.java`：PUT `/api/manager/events/{eventId}`，资源/状态/时间/旧快照检查；所有异常回滚。
- [x] `frontend/src/components/EventEditor.vue`、`EventCreation.vue`、`App.vue`：编辑/保存/取消/核实、错误定位、输入保留；毫秒往返，旧响应不得覆盖新活动或输入。
- [x] `backend/src/test/java/cn/edu/club/event/`、`frontend/src/components/EventEditor.test.js`：覆盖矩阵、回滚、真实审核状态竞争及停用/调离、旧响应与未知结果。状态竞争用明确标注的SQL夹具，不冒称Story2.3已实现。
- [x] `scripts/Test-PendingEventEdit.ps1`、`Test-PendingEventEditHttp.ps1`或小范围扩展既有验证器：MySQL与真实Session/CSRF，保存精确连接/主键等待记录及脱敏原始输出。
- [x] `README.md`、`docs/verification/pending-event-edit-checks.md`及`.json`、故事2.2、`sprint-status.yaml`：真实记录，未正式评审不记done。

Given 其他人已保存，When 旧快照提交，Then 冲突且原新数据保留。
Given 审核状态已先提交，When 编辑取得锁，Then 拒绝；编辑先提交则完整保存，后续审核须读最新内容。

## Implementation Notes

用户已批准本地实现；原未提交方案不在当前工作目录，本轮按已审阅范围重新落盘，尚未实现部分不得预填完成。内容指纹用于详情editToken及PUT的If-Match，锁内比对；规范序列化/长度分隔避免文本歧义，不新增版本列；不能当身份凭据。未知结果提示跨刷新按用户/活动隔离，不存表单或秘密。

资源：隔离MySQL8.4.13位于C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64；前端同锁依赖可用workspace/work/event-creation-frontend/node_modules，运行前核对锁和源码。TEMP/TMP及MAVEN_OPTS可设workspace/work/bmad-temp。Maven必须同时-gs/-s tools/maven-central-settings.xml。外部E盘写入/执行需exec_command require_escalated。不要调用bmad-build递归，不创建子代理；根代理安排后续独立审核。

## Spec Change Log

## Review Triage Log

| 审查项 | 判定/处理 | 证据或理由 |
| --- | --- | --- |
| Blind1：409仍可重复保存 | medium / patch | needsVerification阻止保存，重新GET后显式接受；组件回归通过 |
| Blind2：核实GET无限等待 | medium / patch | 15秒超时、取消及重试；初次/核实读取均有测试 |
| Blind3：非待审核未知标记无法结束 | medium / patch | 显式结束核实清除标记，不写业务数据 |
| Blind4：核实后列表/详情仍旧值 | medium / patch | verified事件更新父组件，独立保留未保存表单 |
| Blind5：显式采用最新内容需重新填写 | low / reject | 输入在显式选择前保留；按钮明确替换为核实内容，不增加自动重基或字段合并功能 |
| Blind6：成功后清理存储异常误报未知 | medium / patch | 确认成功与清理警告分离，仍发送saved；异常用例通过 |
| Blind7：缺双编辑真实竞争 | medium / patch | 精确活动行等待后一个成功、一个409，整条记录等于胜者 |
| Blind8：缺等待时过截止测试 | medium / patch | 精确社团行等待、移动权威时钟后放锁，拒绝且零写入 |
| Blind9：缺存储异常回归 | medium / patch | 成功清理异常及重入读取异常均覆盖 |
| Blind10：键盘焦点丢失 | low / patch | 进入标题、返回入口、核实区域焦点与取消回归 |
| Edge1：认证后停用仍可能完成在途编辑 | false / reject | BR-09明确允许已经通过安全过滤器的在途请求完成；下次请求由安全层撤销，真实HTTP覆盖401 |
| Edge2：读取超时缺失 | medium / patch | 与Blind2同根因，统一超时及重试测试 |
| Edge3：UTC9999转北京时间10000失败 | low / patch | 按分量格式化和扩展年份解析；普通与美国时区均往返通过 |
| Verification1：未断言父列表与详情新值 | medium / patch | 新增保存后标题/容量变更及两个显示位置断言 |

三份独立复核均已逐项处理，无待处理阻塞项；此为本地复核，不替代C正式评审。

## Verification

执行后端单元/MVC、隔离MySQL（明确锁等待与失败回滚）、真实登录HTTP/CSRF、前端组件/跨时区/构建。主分支后端与前端需相关回归；不挪用2.1旧结果。所有实测命令/通过/失败/跳过及证据路径追加记录。完成实施报告后由根代理独立核对和复测，暂不推送。


## 2026-11-11 实际实施接续

实施代理中途因平台用量限制停止，已保存的代码由主代理接续检查、补充HTTP和前端状态回归。未重置工作目录。复用两份现有验证器，小范围增加编辑模式，未另造启动器；未改迁移或报名模块。30后端专项、78真实HTTP、普通后端153通过/85跳过、前端57及跨时区35、构建和环境恢复26均实际执行；原HTTP前置条件错误的失败与修正保留在证据中。主代理仍须进行独立复核，C正式评审待办，不推送。

## 本地交付完成

最终专项32通过、真实HTTP78通过、前端66通过、跨时区44通过、构建通过、环境恢复26通过；普通后端153通过/87环境项跳过。HTTP沿用后端生产代码未变化前的真实执行结果，其余最终证据见pending-event-edit-checks。工作副本与测试副本逐字节核对，V1–V6和锁文件未改。实施规格done表示本地工作流完成；sprint故事保持review，等待C正式评审。仅保存本地提交，不推送。
