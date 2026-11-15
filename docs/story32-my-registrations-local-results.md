# C｜Story 3.2｜本人报名与历史查询集中本地交付

## 当前状态与来源

已在原工作区、原分支`codex/C-story32-my-registrations`完成Story3.2本地实现及ID-D1修复；Story3.2及ID-D1独立复核已通过，S32-ID-01关闭，无其他技术交付阻断；后续交A整体正式评审。不是A的APPROVE、不是CI或整故事验收；Q-14仍NOT_RUN，不标故事done，不安排B额外评审。

测试执行时的HEAD/实现基线：`f253c4ea5354a55e6b76e0ef01ad689fa97f7c68`。本轮fetch核对的最新origin/main为`25a34da041bf7386f58dece5ec2ff2b835c829bf`（PR57）：仅文档、验收登记和B环境交接增量，无backend/frontend/scripts生产变化。为保护现有未提交实现与README，未创建合并提交或伪称HEAD已同步为25a34da；未来集中交付再处理文档整合。原文档分支a404450、未跟踪S32-P1、证据及PR33 stash均保留。

- [S32-D2固定契约](https://github.com/83985151/BMAD-Project/blob/a404450e30c60366bfcf624ad2f82bd2d0d137a0/docs/design/story32-query-acceptance-draft.md)、[A批准D2及Q-13/Q-14](https://github.com/83985151/BMAD-Project/pull/55#pullrequestreview-5909134536)。
- [B解除实施暂停](https://github.com/83985151/BMAD-Project/pull/55#issuecomment-6889489136)。
- [ID-D1提案](https://github.com/83985151/BMAD-Project/pull/55#issuecomment-6889867075)、[A批准及最终分工](https://github.com/83985151/BMAD-Project/pull/55#issuecomment-6890374759)、[B一致同意/撤回旧安排](https://github.com/83985151/BMAD-Project/pull/55#issuecomment-6891339127)。C统一负责完整机制、后端、请求封装、页面和全部测试；A整体正式评审；B仅具体接口依赖时协作，不执行此前拆分编码或额外评审。

## 实现及ID-D1落地

新增两个只读GET：`/api/registrations/me`、`/api/registrations/me/{registrationId}`。可信STUDENT本人限定、严格参数及DTO白名单、稳定分页/筛选；当前记录和轮次历史分开，动态候补只计当前WAITLISTED，原因按EVENT_CANCEL/STUDENT_CANCEL白名单。各查询同一只读REPEATABLE_READ快照，不调用资格写锁服务，成功和拒绝均no-store。既有单活动/me、首次/重报事务、容量及取消适配器直接复用；无新写入口或迁移，V1–V9不变。

页面支持本人列表、私有详情/历史、筛选、分页、加载/空/错误、刷新及焦点重验证；请求代际/卸载保护拒绝旧响应。列表显示时间、活动及关闭状态，空页区分无记录与过期页。

[ID-D1实现记录](design/auth-context-id-d1.md)说明：每次成功登录创建带32字节随机标记的不可变认证对象，普通请求稳定、同账号重登也更新；绑定实际Principal而非独立可变Session属性。Security链在授权后捕获认证对象的标记，响应使用捕获值；不能可靠绑定时拒绝私有成功。登出、失效与撤销仍按既有Session/CSRF及BR-09处理。

仅给三个批准GET（auth/me及本故事两GET）增加X-Auth-Context并no-store；标记不具认证权限，不暴露Session/Cookie/CSRF/userId，不改业务DTO，不令GET必须CSRF。请求封装以WeakMap传内部元数据。页面要求查询前、查询响应、查询后标记全等，真实身份、角色和代际均通过才展示。缺失/非法/不一致则清旧结果和旧账号恢复上下文、停止自动请求并要求重新进入；普通网络失败保留未确认原请求，不重放写入。未把此机制自动扩大到单活动/me或其他业务端点，不能声称其他端点所有ABA问题也已解决。

## 当前作者执行结果（不同层次不相加）

| 层次 | 实际执行结果 | 证据性质 |
| --- | --- | --- |
| 本人查询及ID-D1隔离HTTP | 20执行、18测试方法，0失败/错误/跳过；含原查询12执行及ID-D1新增8执行 | 真实Boot随机HTTP端口、数据库登录、Cookie Session/CSRF、MySQL8.4.13；空库真实V1–V9 |
| 认证相关定向回归 | 6套件34执行，0失败/错误/跳过 | 单元与MockMvc，不冒充真实HTTP/MySQL；新增4项机制测试及既有30项 |
| 前端相关回归 | 8文件80执行，0失败/跳过，生产构建通过 | Vitest/jsdom模拟请求；含前轮相关56项和ID-D1新增24项，本轮确实重跑，不与历史重复累计 |
| Q-14 | NOT_RUN | 6名真实学生、每人OPEN/FULL两轮、每轮<=180秒的方法已批准，真实计时未执行 |

[最新ID-D1摘要及逐文件源码/manifest/config哈希](verification/C-story32-id-d1/summary.json)、[组件输出](verification/C-story32-id-d1/component-output.txt)、[认证回归输出](verification/C-story32-id-d1/security-output.txt)、[构建输出](verification/C-story32-id-d1/build-output.txt)。

[20项真实HTTP原始日志](verification/C-my-registrations-http/maven-output.txt)、[完整后端源码/迁移哈希及清理摘要](verification/C-my-registrations-http/summary.json)、[真实查询计划](verification/C-my-registrations-http/query-plans.json)、[补充进程清理核验](verification/C-story32-id-d1/cleanup.json)。这些是当前正式本地证据入口，不依赖本机绝对路径或.local。

### 响应标记与实际Principal的真实HTTP证据

`inFlightResponseRetainsCapturedPrincipalDuringRealSessionAtoBtoA`对list/detail/me三个路径分别执行：先登录A，再登录B；在真实请求读取/控制器处理时核对SecurityContextHolder的B Principal与B标记并暂停；同一Cookie客户端重新登录A后释放旧请求。逐项断言响应数据确属B、头等于捕获的B上下文且不等于当前A，最后读取当前Principal确实为A。由真实Cookie Session并发完成，不仅检查头是否存在；当前页面组件同时验证必须丢弃这种响应。

另覆盖普通同会话稳定与双学生数据归属、A→B→A每次登录标记不同、同账号重登/旧CSRF拒绝、新CSRF报名正常、登出、撤销及实际容器Session.invalidate后的失效、伪造旧标记不能代替Cookie认证。单元覆盖缺失/损坏绑定不能私有成功、共享Session被替换不改旧请求标记、范围不扩张。组件覆盖三阶段缺失/非法、同账号重登/在途响应、普通网络失败保留未确认意图，以及真实App请求封装元数据路径。

## AC映射及剩余边界

| AC | 当前技术覆盖 | 验收边界 |
| --- | --- | --- |
| AC1 | 多活动/最新轮次与多轮历史、时间主排序及ID并列排序、分页筛选/空页、白名单、缺历史不补造 | 学生取消历史合法夹具不代表3.3写入已实现 |
| AC2 | 序号空洞、当前候补计数、真实负责人扩容转正后列表/详情刷新；PROMOTED无位置 | 读取时快照，无推送承诺 |
| AC3 | 真实管理员HTTP取消后本人失效/公开原因、公开详情404、学生原取消状态及原因保留 | 真实学生主动取消→刷新留3.3集成 |
| AC4 | 双学生/角色/参数/ID隔离，三读取标记绑定与ABA、同账号重登、失效/撤销、异步/卸载及零写入 | 作者定向验证及独立复核均通过，S32-ID-01关闭；后续A正式评审，不提前写整故事验收通过 |
| AC5 | 方法已批准，保留准备清单 | Q-14 NOT_RUN；招募、同意及排期由C统筹，B配合环境/账号授权/数据及设备网络 |

RR并发验证在count/current后暂停并由另一真实连接提交变化，本次返回一致旧快照、下次刷新读新状态；实际连接检查readOnly、非自动提交及REPEATABLE_READ。七表零写入在迁移/数据准备结束后取current/history/request/queue/event/cancellation_history/review_history有序快照。测试探针只在TestConfiguration中存在，不引入生产端点。

EXPLAIN及EXPLAIN ANALYZE使用2000条current（本人200条）及非空history，复用既有user外键索引、队列/轮次索引；单次计划不等于P95或规模NFR验收，没有证据要求本轮新增索引，不占迁移编号。

仍未执行真实浏览器跨标签E2E、Vite代理运行联调及Q-14；HTTP证据直连Boot。自然Session超时计时未单独执行，实际invalidate/登出/撤销已覆盖。不扩展3.3取消、页面写动作、名单或导出。

## 历史、开发过程及复核

[前ID-D1历史目录](verification/C-story32-frontend/README.md)保留旧56项与原缺陷探针，只证明当时范围；旧REPRODUCED_NOT_FIXED不应用于修复后代码。原缺陷探针已转为MyRegistrations.test.js中S32-ID-01正确行为回归，当前不再执行“错误结果出现即PASS”的历史探针。旧12项HTTP原始副本也保留本地历史范围，本次20项已包含其回归；当前验收不依赖旧绝对路径。

[开发轮次说明](verification/C-story32-id-d1/development-attempts.json)保留初轮撤销测试安排失败、后续19项和最终20项的区别。初轮先GET使同一Session失效、再POST误期望撤销首请求401；沿用原AuthControllerTest用独立被撤销Session验证POST，未修改生产CSRF/撤销规则。初轮实例/端口已核验清理，失败日志本地保留；不得把多轮相加。既有Story3.1/容量/取消证据按原交付引用，不机械重跑所有写入或竞争专项。

独立复核已通过；后续A正式整体评审，B不增加一轮评审。用户本轮授权提交并推送原实现分支，仅更新交付材料、不改生产代码、不重跑产品测试；不创建PR、评论、Approve或合并，不改故事状态。

重现：隔离专项`pwsh -NoProfile -File scripts/Test-MyRegistrationsHttp.ps1 -MySqlHome <MySQL8.4目录>`；认证与组件的实际选择和命令见原始输出。Maven同时使用项目-gs/-s配置，不改全局设置。仅清理本任务实例，最终确认MySQL退出、端口关闭、精确配置路径无残留、Boot JVM退出及环境恢复，未操作日常开发库。临时数据库文件、凭据、Cookie和CSRF不进入交付。

生产改动组合SHA256：`A930EE0FE256BB79D7E0DA4921C29855C67D9E4F50878BFBAEAE4D41FDA80BBA`。按路径排序的12个生产文件，每行`path + TAB + 大写SHA256 + LF`以UTF-8再哈希；逐文件及其他被测源码哈希见最新ID-D1摘要。

## 独立复核结果及归档边界（本次提交补记）

用户本轮明确告知Story3.2及ID-D1独立复核通过、S32-ID-01关闭，无其他技术交付阻断。12份生产文件的每份SHA256及组合SHA256与批准值完全一致，未将旧批准用于变化后的代码。

| 执行方 | 已完成的实际验证 | 归档与清理 |
| --- | --- | --- |
| C开发验证 | 真实HTTP20次执行、18个方法；认证回归34项；前端80项及构建通过 | 原开发运行结果及清理记录按上文保留 |
| 独立验证 | 真实HTTP20次执行、18个方法；定向前端39项及构建通过 | 独立副本没有Git元数据，运行器在测试通过后的基线归档步骤退出，整体归档未完成。清理另行核实：精确归属进程残留0、MySQL端口关闭；隔离子PowerShell退出、父环境未改变 |

[独立复核脱敏摘要](verification/C-story32-id-d1/independent-review-summary.json)、[独立源码哈希原件](verification/C-story32-id-d1/independent-source-hashes.json)、[独立清理原件](verification/C-story32-id-d1/independent-cleanup.json)集中纳入本次交付，只导入这两份必要原件及摘要，未复制整个独立目录或.local。原件摘要以文件实际内容及用户本轮结论为来源，不伪造额外评审链接。测试方法数、执行次数与两方重复运行不累计为新增验收数。

不得将产品测试通过写成独立运行器全流程通过，不为归档失败重跑已充分通过的产品测试。Q-14仍NOT_RUN；真实浏览器跨标签E2E、运行中Vite代理、自然Session超时等待均未验证。不将本次技术交付或独立复核扩大为Story3.2 done。

## 集中交付变更清单（46个文件）

- `README.md`
- `_bmad-output/implementation-artifacts/spec-3-2-my-registrations.md`
- `backend/src/main/java/cn/edu/club/registration/application/MyRegistrationsService.java`
- `backend/src/main/java/cn/edu/club/registration/http/MyRegistrationsController.java`
- `backend/src/main/java/cn/edu/club/registration/http/MyRegistrationsExceptionHandler.java`
- `backend/src/main/java/cn/edu/club/registration/http/RegistrationNoStoreFilter.java`
- `backend/src/main/java/cn/edu/club/registration/persistence/MyRegistrationsRepository.java`
- `backend/src/main/java/cn/edu/club/security/AuthContextFilter.java`
- `backend/src/main/java/cn/edu/club/security/AuthController.java`
- `backend/src/main/java/cn/edu/club/security/LoginAuthentication.java`
- `backend/src/main/java/cn/edu/club/security/SecurityConfig.java`
- `backend/src/test/java/cn/edu/club/registration/MyRegistrationsHttpMySqlTest.java`
- `backend/src/test/java/cn/edu/club/security/AuthContextFilterTest.java`
- `docs/design/auth-context-id-d1.md`
- `docs/story32-my-registrations-local-results.md`
- `docs/verification/C-my-registrations-http/.gitattributes`
- `docs/verification/C-my-registrations-http/maven-output.txt`
- `docs/verification/C-my-registrations-http/query-plans.json`
- `docs/verification/C-my-registrations-http/summary.json`
- `docs/verification/C-story32-frontend/.gitattributes`
- `docs/verification/C-story32-frontend/README.md`
- `docs/verification/C-story32-frontend/build-output.txt`
- `docs/verification/C-story32-frontend/component-output.txt`
- `docs/verification/C-story32-frontend/identity-gap-output.txt`
- `docs/verification/C-story32-frontend/identity-gap-probe.js.txt`
- `docs/verification/C-story32-frontend/summary.json`
- `docs/verification/C-story32-id-d1/.gitattributes`
- `docs/verification/C-story32-id-d1/build-output.txt`
- `docs/verification/C-story32-id-d1/cleanup.json`
- `docs/verification/C-story32-id-d1/component-output.txt`
- `docs/verification/C-story32-id-d1/development-attempts.json`
- `docs/verification/C-story32-id-d1/independent-cleanup.json`
- `docs/verification/C-story32-id-d1/independent-review-summary.json`
- `docs/verification/C-story32-id-d1/independent-source-hashes.json`
- `docs/verification/C-story32-id-d1/security-output.txt`
- `docs/verification/C-story32-id-d1/summary.json`
- `frontend/src/App.vue`
- `frontend/src/auth-context.js`
- `frontend/src/auth-context.test.js`
- `frontend/src/cancellation-app.test.js`
- `frontend/src/club-app.test.js`
- `frontend/src/components/MyRegistrations.test.js`
- `frontend/src/components/MyRegistrations.vue`
- `frontend/src/event-app.test.js`
- `frontend/src/my-registrations-app.test.js`
- `scripts/Test-MyRegistrationsHttp.ps1`
