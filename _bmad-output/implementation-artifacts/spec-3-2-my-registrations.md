---
title: C｜Story 3.2｜本人报名列表与历史查询
created: 2026-11-15
status: in-review
route: dispatch
baseline_commit: f253c4ea5354a55e6b76e0ef01ad689fa97f7c68
context:
  - AGENTS.md
  - project-context.md
---
<frozen-after-approval reason="用户已授权按批准的S32-D2实施">
## Intent
为学生提供本人跨活动列表与私有详情/轮次历史页面，按已批准S32-D2完整实现并以组件、真实Boot/Session/MySQL验证。用户2026-11-15明确允许本地实施；B在PR55 issuecomment-6889489136解除实施暂停。S32-D2@a404450是完整字段和协议依据；S32-P1暂停文字仅历史，不改变本次授权。
## Boundaries & Constraints
只新增GET /api/registrations/me和GET /api/registrations/me/{registrationId}。严格沿用D2参数、DTO、状态、原因白名单与排序；CurrentUser STUDENT，详情本人限定，非法/他人/不存在ID统一404；401/403沿用安全层，no-store，包括拒绝与错误。各读用例同一readOnly REPEATABLE_READ快照、同数据源连接，不取写锁或调用取消资格服务。沿用队列动态位置，活动取消及主动取消分别显示。保留单活动/me。不得新增取消、重报、名单、导出写入口；不改V1–V9、不预占迁移号。仅真实EXPLAIN证明必要才报告B协调索引。生产未启动前本轮已固定main。
保护原文档分支、未跟踪S32-P1、其他文件及stash。不提交、推送、创建PR、发布消息，不标故事done或修改团队故事状态。Q14真实计时NOT_RUN，不招募或模拟执行，不以技术测试代替。集中一个交付。
## I/O & Edge-Case Matrix
| 场景 | 输入 | 结果 |
| --- | --- | --- |
| 本人列表 | 多活动、同时间、分页、单状态筛选 | 最新current轮次，稳定registeredAt DESC/id DESC，空页保留总数 |
| 私有详情 | 本人记录/多轮历史/缺历史 | 200白名单、round DESC/historyId DESC，缺历史空页，不补造 |
| 候补 | 序号空洞/旧历史/转正后刷新 | 仅当前WAITLISTED计位次，其他null，读取快照 |
| 取消原因 | EVENT_CANCEL/STUDENT_CANCEL/其他action | 仅对应公开/本人原因，内部reason及审计信息不泄露 |
| 越权输入 | 别人ID/非法ID/无Session/错误角色/未知重复参数/GET body | 404或401/403/400按D2，读取零写入 |
| 前端在途 | Session换号/条件切换/卸载/乱序 | 旧数据与旧响应不得显示；错误不冒充空 |
## ID-D1用户批准增量（2026-11-15）
A/B已批准ID-D1，最终分工C统一完整实现，A整体正式评审，B仅实际依赖协作；撤回拆分编码及B额外评审。随机认证上下文绑定每次成功登录，普通稳定、同账号重登也更新，覆盖失效/撤销。请求从实际Principal对应认证对象捕获，不在响应时读共享Session。仅auth/me及本故事两GET增X-Auth-Context和no-store，不改DTO/GET CSRF。请求封装内部元数据；前/响应/后三标记、身份及代际一致才展示，缺失/非法/不一致清旧结果和恢复上下文并阻止自动请求；普通网络失败保留未确认意图，不重放写入。用户授权本地验证，不提交发布、不标done。
</frozen-after-approval>
## Code Map
- backend/src/main/java/cn/edu/club/registration/{http,application,persistence}：已有RegistrationController/HttpService/ViewRepository，仅单活动；新加独立查询类，不改写事务。
- backend/src/main/resources/db/migration/V4__registration_storage.sql、V9__registration_promotion_audit.sql：复用current/history/request/queue与现有索引。
- frontend/src/App.vue：STUDENT菜单，现有clubRequest封装和身份。
- frontend/src/components/StudentRegistration.vue、StudentEventDetail.vue：复用实际/auth/me与代际保护模式，不改既有写入规则。
- backend/src/test/java/cn/edu/club/registration/RegistrationReapplyHttpMySqlTest.java：真实Boot/Session/数据库夹具/客户端模式。
- scripts/Test-RegistrationReapplyHttp.ps1、Local-Dev.Common.ps1：复用独立MySQL启停/脱敏/环境恢复，Maven双-gs/-s。
## Tasks & Acceptance
- [x] 新建查询DTO/Repository/service/controller及局部错误处理，保持RR及身份白名单。
- [x] 新建我的报名组件与测试、App导航，覆盖加载/失败/分页/历史/刷新/身份及乱序。
- [x] 新建隔离真实HTTP/MySQL测试和专用脚本，验证D2矩阵、七表零写入、真实EXPLAIN和RR一致性；复用已合并服务制造取消/转正，学生取消可夹具且标注。
- [x] 定向组件测试、生产构建、隔离专项执行，保存原始结果/哈希/清理记录，精简交付说明映射AC。
Given本人跨活动多轮样本，When读取列表/详情，Then只见本人最新current与独立历史且排序分页正确（AC1）。
Given候补和取消活动，When刷新，Then位置来源当前记录且私有取消信息符合白名单、公开详情仍隐藏（AC2/3）。
Given双学生和错误身份/输入，When查询或切换Session，Then权限及异步保护不串人、不写业务表（AC4）。
AC5真实学生计时未执行，记录NOT_RUN及环境/账号/数据/知情同意/排期待备，不作为本轮技术完成判据。
## Implementation Notes
主分支最新增量为PR56查询故事登记，不是3.2实现。原S32-P1继续原地保留。无新增未决业务语义；具体迁移冲突才报告，不重复询问已确认条款。开发与证据全部保留本地。
## Verification
前端Vitest定向相关组件及生产构建；MySQL8.4隔离实例真实Boot/Session专项，Maven使用项目-gs/-s。保存baseline、源码与manifest/config SHA256、实际方法数/跳过数、查询计划、清理记录；不累计历史测试为本轮数量。凭据、Cookie、CSRF和.local不作正式交付。

## Review Triage Log
- blind 1：焦点后旧身份显示，medium/patch，已补focus/visibility重读及回归。
- blind 2与edge 1：A→B→A无法绑定查询响应，已组件复现，high/intent_gap；仅此共享协议增量待协调，未改冻结条款或新增字段，不回退已授权有效工作。具体证据见交付记录S32-ID-01。
- blind 3/4/5：缺少已返回时间、关闭及生命周期文案，low/patch，已补页面展示。
- blind 6：翻页失败无恢复路径，false：刷新始终可用且回第一页，详情返回按钮亦可用；无需新增复杂状态。
- blind 7/8：空页误导及菜单当前项，low/patch，已补提示/aria-current与回归。
- blind 9：可能复用旧查询计划，medium/patch，先删除旧计划再要求本轮生成，12项结果校验。
- blind 10：进度未更新，low，已更新技术任务勾选；AC4协议缺口和AC5未验收不标done。
- verification 1：缺时间主排序验证，medium/patch，新增更小ID时间更晚的跨页断言，保留同时间ID排序断言，12项专项通过。

## Implementation Notes（追加）
技术实现及常规验证已保存；56项组件/App、12项真实HTTP/MySQL及构建通过。Q14 NOT_RUN；S32-ID-01未修复，不能声明全部AC完成。原准备稿及契约快照用于本地调查，团队可从固定a404450文档链接读取，不依赖本机.local。最终评审与具体接口缺口协调未完成，保留in-review、不改故事状态，不按默认流程提交或推送。

## ID-D1实施与验证（追加，取代前轮未修复状态）
- [x] LoginAuthentication/AuthContextFilter、认证及三个GET接线，无共享Session属性发送时重读。
- [x] WeakMap请求元数据及前端三标记消费，原缺陷转正确回归，网络失败保留原意图。
- [x] 20次真实HTTP（18方法）、34次认证单元/MockMvc、80次组件及构建，0失败/错误/跳过；哈希与清理见集中交付记录。
- 先前triage的intent_gap由A/B ID-D1和用户授权解决，S32-ID-01作者验证已修复，待独立复核；不能继续沿用前轮“未修复”结论，也不提前宣称正式验收通过。Q14 NOT_RUN。
- 检查origin/main 25a34da的PR57文档增量，无生产兼容冲突，保留HEAD f253c4e和未提交材料，不创建合并提交。故事状态不动。

## 独立复核及提交授权（追加）
用户明确告知Story3.2及ID-D1独立复核通过，S32-ID-01关闭，无其他技术交付阻断；12份生产文件与组合A930EE0FE256BB79D7E0DA4921C29855C67D9E4F50878BFBAEAE4D41FDA80BBA完全一致。独立HTTP20次/18方法、定向前端39项及构建通过；副本无Git元数据导致测试后的基线归档退出，整体归档未完成，清理另核实进程0/端口关闭。不能称运行器全流程通过，不为归档重跑产品测试。
本轮用户授权明确选择本任务文件提交并推送原分支，取代此前仅本地限制；不创建PR、评论、Approve或合并。Q14及真实浏览器跨标签E2E/运行中Vite代理/自然超时等待未执行，故事不标done，后续A整体正式评审，不加B评审。
