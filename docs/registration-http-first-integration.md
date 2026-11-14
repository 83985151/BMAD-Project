# C｜Story 3.1｜首次报名HTTP入口及本人结果查询


## 2026-11-14 PR33本地恢复同步（当前）

工作区F:/BMAD-C-evidence，原任务分支feat/C-registration-http-first。原本地HEAD为13743c8e41cf0fd5ff5d3877a1d2b8be38f90f12；已实际整合最新main 889d2a3106130657631090c0d4d5689ea9c6921c，并解决README冲突，保留主线条目和本HTTP入口。本轮按用户要求不创建提交，工作区处于冲突已解决的未提交合并状态；摘要分别记录baseline、integrationMain、mergeParents和源码哈希，不将HEAD伪写为已提交集成版本。

最终隔离实例c_registration_http_87170119fa87，2026-11-14T11:32:40.7543627+08:00：42项通过，0失败、错误、跳过，BUILD SUCCESS。真实Boot应用、MySQL8.4.13从空库实际应用V1–V9，真实学生登录、Session/CSRF和HTTP专项保留；精确迁移链断言已更新，实际上下文容量与取消完整生产端口各唯一。V8审计清理顺序已适配，没有修改业务规则或迁移。100项源码/配置/迁移运行前后哈希一致，实例停止、环境恢复及清理检查通过。脚本可如实记录未提交合并和普通工作区两种元数据情况。

旧V1–V7原始两份证据逐字保存在本地历史目录 `docs/verification/C-registration-http-first-history/b05253c/`（未跟踪、不纳入本次提交，仅供本地溯源；远端历史可查原提交 b05253c），当前[原始日志](verification/C-registration-http-first/maven-output.txt)与[摘要](verification/C-registration-http-first/summary.json)来自本次真实执行。原stash中的13743c8复测证据没有恢复或覆盖，仍保留。多轮相同专项复测仍是42项，不累计测试数量；本地验证非CI。独立增量复核未发现明确阻塞，未发现须修改生产业务代码的问题。

PR33继续Draft，本轮未提交推送、未转Ready或发布评论。2.5/2.6/2.7/2.8剩余故事验收仍由B协调；完整故事完成不能由适配器共存和42项推导。未执行新的容量/关闭/取消入口与本人HTTP跨模块联合矩阵，也不把既有状态SQL夹具或body丢弃恢复当真实断网。无重报、页面、取消学生入口或请求体上限扩展，完整Story3.1不标完成。
## 原交付基线与实现（历史）

基线 `4580ebcef28ec655d534eda98238d80dc22339b7`，分支 `feat/C-registration-http-first`。最新main通过PR #29包含最终契约 `e6eac5c`（祖先检查通过），实施依据为[已合并HTTP契约](design/registration-http-first-draft.md)。当前改动未提交、未推送，待用户查看及A正式评审。

- POST `/api/events/{eventId}/registrations`：真实 `AccessAuthorizer.requireRole(STUDENT)` 提供CurrentUser，输入仅requestId与expectedState=ABSENT；整个JSON文档完整解析和校验后才进入事务。拒绝空对象、缺失/未知/重复键、错误类型、多个顶层值、尾随垃圾、伪造身份及用户选择参数；不修改全局Jackson配置。POST继续沿用Session及CSRF。
- `RegistrationHttpService.register` 是READ_COMMITTED外层事务，已有写服务加入该事务；活动锁及社团共享锁保持到提交。根据 `Result.outcome` 显式映射，CREATED才201，合法EXISTING为200；内部CREATE意图不等于成功。首次结果及候补位置在持有活动锁的同一事务中读出并构造，投影异常整体回滚。控制器在事务代理成功返回后发送响应，响应仍可能在网络中丢失。
- GET `/api/events/{eventId}/registrations/me`：真实当前学生＋活动限定的一条SQL读快照，不取业务写锁、不调用报名写入、不检查新增资格；无本人记录始终200 REGISTRATION_ABSENT/data=null，包括不存在的合法活动ID。关闭/截止/社团停用不拒绝已有结果。活动取消只做本人失效展示投影，保留公开原因，不冒充取消写事务已完成。
- 公开ID/轮次/版本为十进制字符串，UTC时间固定毫秒格式；waitlistPosition只统计该活动当前WAITLISTED的排序位置，不暴露持久键，不把历史或取消记录计入。POST/GET响应字段一致，位置仅是本次读取时快照。专用no-store过滤器覆盖正常响应及到达控制器前的安全错误，身份相关全局机制保持不变。
- 错误映射、冲突码顺序和恢复语义沿用契约；局部错误处理不输出SQL、凭据或内部决策对象；未知生命周期及其他500在服务端记录随机diagnosticId、异常类型及代码栈，不记录异常message/SQL参数/请求体/requestId。请求恢复仅在同一学生、同一活动条件下用原请求确认；客户端换账号后的停止自动恢复/用户确认不在本无页面切片实现。

## 原V1–V7验证（历史）

```powershell
./scripts/Test-RegistrationHttp.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4' -Offline
```

本轮2026-11-11，MySQL8.4.13全新实例/库 `c_registration_http_2d137be21bce`（端口54100），Spring Boot真实随机HTTP端口54162，真实数据库账号/BCrypt/Session Cookie/CSRF，未mock身份或业务。启动时从空库**实际应用V1–V7**，数据库迁移历史断言7项成功及版本7。

**42项通过，0失败、0错误、0跳过，BUILD SUCCESS，完整脚本退出0。** [原始日志](verification/C-registration-http-first/maven-output.txt)、[摘要及运行前后源码哈希](verification/C-registration-http-first/summary.json)。独立测试实例已停止，进程环境完整恢复，清理检查通过；真实应用及连接池在日志中正常关闭。没有操作本机既有开发库，没有导出密码、Cookie、token或含系统属性的测试XML。这是本地隔离验证，不是CI或完整Story/NFR验收。

| 验收组 | 本轮实际覆盖 |
| --- | --- |
| 身份、安全、公开字段 | 数据库学生登录及auth/me真实主键；非学生/匿名拒绝；缺/错误CSRF拒绝；公开字段集合、字符串ID、UTC毫秒、Location及no-store |
| 首次有效与候补 | 有空位有效；满额候补；取消前序候补的受控夹具造成持久键空洞，动态位置仍从当前候补计数 |
| 严格JSON | 18个非法文档场景均400/data=null/四表不变，含空体、空对象、缺失/未知/重复键、错误类型、多个顶层值、尾随垃圾、非法代理字符；单对象后JSON空白为成功对照；查询参数伪造身份拒绝 |
| 重复及限制 | 同/异requestId合法重复返回同一结果且不写；关闭、now=deadline、now>deadline、停用拒绝新增但本人读及原请求重复仍允许 |
| 本人结果与错误 | 两学生隔离，存在活动无本人记录与不存在活动响应相同；取消公开原因/失效投影，不回放旧成功；已知未开放/未知状态、过期及组合冲突、415/404/非法路径 |
| 恢复 | 客户端正常完成POST但丢弃响应体，再GET及原请求重试，只保留一份记录；同学生重新登录、换新Session/CSRF再重试仍只读。此方法验证“结果未消费”的恢复，不声称注入真实断网或证明响应必达 |
| 事务与必要并发 | 测试专用Primary投影子类先执行真实SQL再抛异常；确认同连接事务已存在未提交请求关联，HTTP500后四表恢复，原请求随后可成功；有效/候补均覆盖。两个真实学生HTTP并发竞争最后名额，恰有有效/候补各一 |

原49项内部事务/锁等待证据及测试继续保留，本轮未复制全部锁等待或写入阶段故障矩阵。原49项专项只迁移至V5，不能与本次实际V1–V7混称；本次复用既有服务，将验证集中在新增HTTP接线和投影事务。未运行无关前端/性能测试。

首轮 `e9ab8a68502b` 42项中37失败、1错误：路径变量未显式命名，当前编译配置不保留参数名，导致请求进入业务前500；另非JSON请求在映射匹配阶段未进入局部415包络。显式命名路径变量、局部处理媒体类型后，以全新实例复测为上述42项通过；失败原始诊断保留 `.local/registration-http-tests/e9ab8a68502b`，没有将失败当通过发布。中间7d5c81dcb852轮次42项已通过；独立复核补服务端安全诊断后最终2d137be21bce轮次42项再次通过，上一轮证据在最终运行previous-evidence中保留。最终原始目录 `.local/registration-http-tests/2d137be21bce`。

## 剩余边界

不实现页面、客户端自动恢复、真实重报、取消/递补写入、完整我的报名或活动取消批量失效协调。不保证中断已在途请求、不保证HTTP响应必达，不把GET快照当requestId成败证明。合法重报仍为Story 3.1 AC-7后续要求，Story 3.1及冲刺状态不标done。既有Flyway对MySQL8.4支持版本提示保留，未据此扩大兼容结论。后续提交及PR标题使用本文件标题。

独立复核确认安全诊断缺失问题已补并回看通过，未发现剩余阻塞项；不替代A正式评审。请求体体积上限目前沿用应用/部署环境限制，本轮未引入新阈值或压力测试，避免擅自改变已批准的合法请求协议。
