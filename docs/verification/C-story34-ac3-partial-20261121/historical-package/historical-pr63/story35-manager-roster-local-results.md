# Story3.5 负责人名单：本地技术交付

状态：集中实现及作者定向验证完成，待C-评审与证据独立复核，修复后交A正式评审。本轮无提交、推送或GitHub写操作，不修改任何故事/sprint状态。

## 基线与确认

- 工作区F盘既有任务目录，分支codex/C-story35-manager-roster。HEAD和实施origin/main为fc5c85a7160b3252d94a89dadc1f5ad8842e21d2。
- 本轮fetch增量为PR60取消契约合并；PR61取消生产交付已在祖先233950940ee256a81f2403b944d4f84a17072241，原实现4f86694f64ea26eb9d0424cc86a0cb756fbe1066可达；没有混入其他未合并生产分支。
- 方案固定[S35-D1@6bb5de2](https://github.com/83985151/BMAD-Project/blob/6bb5de2d51528e94baf90e385dc247e7d1232845/docs/design/story35-roster-contract-draft.md)；[A最终决定](https://github.com/83985151/BMAD-Project/pull/62#issuecomment-6915487885)；[B同版确认](https://github.com/83985151/BMAD-Project/pull/62#issuecomment-6915723859)。Q-15在本故事范围内已经确认，不再当未决或征求旧字段来源。
- PR62保持方案范围，本轮不将方案文档混入实现。C统一实现测试，A正式评审，B仅实际接口/数据库依赖及联合状态登记，无B额外代码评审。
- S32-P1、原方案分支、PR33 stash及其他工作区保留。3.4 AC3目录未改动/重跑/归档，后续由C集中归档首次失败与修正后EXPAND/SHRINK，B不负责提供C本机入口。

## 实现

新增一个GET /api/manager/events/{eventId}/registrations，view=EFFECTIVE（默认）/WAITLISTED/HISTORY，page默认0、size默认20且1–100，严格拒绝重复/未知参数、非法枚举/ID/数字及offset溢出，非法输入400 INVALID_ROSTER_INPUT。成功200 REGISTRATION_ROSTER，空或越界页200，保留真实总数。401/403/404及无内部详情500按既定契约。

ManagerRosterService在无外层事务时建立独立只读RR；已有外层事务直接拒绝，避免继承RC或持锁上下文。每请求通过ClubService.findMembership无锁读取当前数据库归属，并校验CLUB_MANAGER及同社团；停用仍允许读取，未分配/跨社团/不存在统一404。SQL带event_id和club_id，不调用EventCreationService、lockMembership、requireActiveClub或报名活动写锁。

同一RR响应取得活动、全组人数、分页、历史和动态位置。有效含EFFECTIVE/PROMOTED，按registered_at/registration_id ASC；候补按wait_seq/registration_id ASC，位置只统计当前WAITLISTED；取消活动当前两组强制零。HISTORY按history_id DESC，逐动作/轮次，不计当前人数。roundRegisteredAt从同轮REGISTER/REAPPLY取时间，缺旧起始历史返回null，不伪造。最新轮次不代表仍参与；学生主动取消与EVENT_INVALIDATED明确区分。evaluatedAt在快照工作开始捕获，是服务器评估时刻，不宣称MySQL精确commit水位；翻页为新快照，不承诺跨页冻结。

DTO精确白名单见固定方案。学生标识只从username映射studentIdentifier，UI标签“学生账号”；不返回内部user_id、姓名/联系方式、学生私密取消原因、操作者、审计来源、requestId、receipt、内部审核、editToken或凭据。仅EVENT_CANCEL历史公开原因可返回，旧缺历史不补造。

负责人现有活动列表增加名单入口和三视图面板，包含加载、空、错误、翻页、回第一页刷新、取消公开原因及历史身份提示。新GET加入AuthContextFilter、前端内部元数据及前置no-store范围，保留本人GET及取消POST。页面前/响应/后核对身份上下文、请求代际、活动切换和卸载；身份变化清空私有结果并逐层清理App旧身份，保留原待确认业务意图。普通网络错误不冒充空名单，不触发写动作。

## 实际作者验证

以下是本地隔离验证，非CI。方法数、参数化执行、组件测试与验收场景不相加。

| 验证 | 实际结果 | 证据 |
| --- | --- | --- |
| MySQL8.4.13、全新V1–V10、真实Boot/Session/网络HTTP | 11方法、15次执行；0 failures/errors/skipped；BUILD SUCCESS | [日志](verification/C-story35-manager-roster-http/maven-output.txt)、[摘要/116被测文件哈希/清理](verification/C-story35-manager-roster-http/summary.json) |
| 最终受影响前端7文件 | 98/98通过；包含新名单15项、原负责人活动/本人查询/取消及App接线回归 | [最终输出](verification/C-story35-manager-roster/frontend-final-tests.txt) |
| 最终前端生产构建 | 通过 | [构建输出](verification/C-story35-manager-roster/frontend-build.txt) |
| 完整生产查询EXPLAIN | 305当前记录及多轮历史；包含动态位置与轮次时间关联子查询；现有索引可用，部分filesort保留 | [执行计划](verification/C-story35-manager-roster-http/explain.json) |

HTTP逐项覆盖：精确字段、历史隐私、多轮不同起始/取消时间、动态位置空洞；三view静态多页ID集合无遗漏重复、空/越界；匿名/学生/ADMIN/跨社团/未分配/资源不存在、实时改归属及停用社团仍读、撤销Session；严格参数及控制器前错误no-store。读取前后比较11张业务表完整快照零写入，不拿mock替代事务证据。

RR测试使用真实连接核对readonly、RR及非autocommit；首读取建立快照后阻塞测试探针，另一真实连接提交改变，原响应仍为旧一致快照，随后新请求看到新状态。没有业务锁服务；该测试并发提交无需等待名单读取释放写锁。

响应归属测试捕获实际请求Principal后暂停，利用真实登录HTTP切换负责人、同账号重登及A→B→A，再释放原请求；核对旧响应名单和X-Auth-Context仍属于该次捕获Principal，而新会话标记不同。组件另核对不匹配/缺失标记、迟到成功/错误、卸载与活动变化，拒绝显示错误归属结果。jsdom不冒充真实浏览器跨标签E2E。

真实业务联动只补名单侧，不重跑原容量/取消全套：
- 首次报名→候补→真实本人取消→FIFO首位转正，名单原取消者移除、次位动态位置更新；
- 真实取消→重报新轮进入队尾，历史REAPPLY/原取消保留；
- 实际负责人扩容后两人转正，名单有效与DB占额相同；
- 实际手动关闭后本人取消不递补，候补保留、新增拒绝；
- 实际管理员取消后，名单当前为零，历史保留失效及公开原因；
- 补充真实EFFECTIVE/PROMOTED/WAITLISTED/学生已取消混合记录活动取消，历史EVENT_CANCEL的fromState集合正确，旧主动取消记录完整不变，后续读取零写入。

### 开发失败与基线差异

首次HTTP专项14执行中1项失败：测试错误地把查询evaluatedAt等同测试业务时钟常量，而实现返回服务器实际时刻；改为UTC毫秒格式及服务器时间范围断言后通过。后来审查又将捕获时刻移到快照工作开始，最终15次执行覆盖最终源码。中间轮不累计为验收数量，原失败日志留本地隔离目录。

曾做一次前端全量检查276项，268通过、8失败。随后把相关生产文件以Git原始字节提取到独立基线副本，原两个失败文件重跑11项，仍同名8失败/3通过；3份关键基线文件blob与fc5c85a完全相同。失败源于旧App测试的认证标记模拟，与本轮定向通过结果分开，不声称全量通过，不为本故事修改这两套历史测试。参见[基线对比摘要](verification/C-story35-manager-roster/baseline-failure-summary.json)、[基线窄复现原始输出](verification/C-story35-manager-roster/frontend-baseline-final.txt)。最终新增/受影响范围98项已通过，未再次全量跑276。

## AC与联合验收映射

| 范围 | 本轮证据与结论 |
| --- | --- |
| 3.5 AC1 | 当前有效含PROMOTED、学生账号白名单、候补动态位置、历史隐私，真实HTTP/DB及组件 |
| 3.5 AC2 | 3个view各7行/size2静态遍历、排序并列/空洞、空页和越界；总数不等于当前页；跨页新快照边界明确 |
| 3.5 AC3 | 真实Session角色/社团隔离、未分配/归属变化、停用可读及撤销；页面上下文拒绝错误身份显示 |
| 3.5 AC4 | 真实关闭保留候补/学生主动取消，真实活动取消混合失效，公开原因/历史轮次与原状态准确；旧残留防御只读、不治理 |
| 3.5 AC5 | 真实取消/递补/重报/扩容提交后新读，人数与DB一致，独立RR并发快照；组件刷新与父App身份清理 |
| 3.3 AC8名单子项 | 关闭后实际取消、有效减少/候补不转正、新增拒绝，负责人名单与本人写入结果一致；不重定故事状态 |
| 3.4 AC5名单子项 | 关闭/活动取消后的管理名单读取覆盖；资格/回滚等原动作证据复用，不声称本轮重验完整AC |
| 3.4 AC6名单子项 | 真实混合参与失效的历史名单及公开原因、旧主动取消保持；原竞争/失败回滚证据复用 |
| 3.4 AC6导出 | 未实现/未验证，留Story3.6，不能因名单通过改成PASS |
| 3.4 AC3 | 既有EXPAND/SHRINK和首次失败未重跑，留原F盘目录，由C后续集中归档 |
| Q-14 | 暂停NOT_RUN；不以技术测试替代、不标Story3.2 done |

## 清理、文件和后续

最终摘要记录Boot进程3932已退出，Boot端口与隔离MySQL端口关闭，精确配置MySQL进程残留0，环境变量恢复，未操作日常库。仅创建/停止本脚本隔离实例；Maven使用项目-gs/-s。V1–V10均未修改，无新迁移和日常数据库升级。

完整变更文件及物理文件SHA256见[最终清单](verification/C-story35-manager-roster/source-hashes.json)。后端116文件与最终证据逐一一致；前端测试/构建日志对应最终文件，之后只整理文档。内部bmad-build审查修复了身份事件接线、空页和取消提示、时间捕获，并补历史时间与完整EXPLAIN；不当作用户要求的下一阶段独立复核。无需B额外代码评审。

尚未执行：真实浏览器跨标签E2E、真人Q-14、Excel、完整规模NFR。方案批准不是实施验收，作者定向验证也不是A正式批准。下一步交C-评审与证据独立复核，修复后交A正式评审；本阶段继续保留本地，不提交推送、不创建PR、不发布消息，不标任何故事done。

## 独立复核及发布授权更新

用户确认独立复核无阻断，授权集中提交推送原分支，待A正式评审；不创建PR或发布消息。独立HTTP为11方法15次执行、新名单组件15项通过，清理恢复通过。开发HTTP11方法15次、前端98项及构建为作者证据，分别记录不累加。旧失败两文件当前及精确基线均8失败/3通过，名称一致，未发现本次引入或加重，不修历史测试。
独立原始结果见[independent-review-result.json](verification/C-story35-manager-roster/independent-review-result.json)，独立HTTP源码哈希/清理见[independent-http-summary.json](verification/C-story35-manager-roster/independent-http-summary.json)。摘要原baseline保留，不因最新main仅新增方案文档而改写或重测。
3.3 AC8、3.4 AC5/AC6仅补名单子项，不宣称整条AC或故事完成；导出待3.6，Q14暂停NOT_RUN，真实浏览器跨标签E2E未执行。
