---
title: '首次报名接入真实社团状态服务'
type: 'feature'
created: '2026-11-10'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
---
<frozen-after-approval>
## Intent
依据用户已批准最小方案及A对PR #19的APPROVE，在最新main的6f856491d8cc50a61c272a2ee73ccaf948c3708e上新建feat/C-registration-club-integration。首次报名直接调用B的ClubService.requireActiveClub，移除临时ClubEligibility；仅新增路径、四表写入前使用活动锁返回clubId，在同一READ_COMMITTED事务保持活动锁→社团共享锁。合法同轮重复只读返回。停用、不存在不写报名数据；V5外键不允许的悬空活动不得关闭约束伪造。
在全新隔离MySQL验证真实启用、停用、社团不存在的合适层次、停用后的重复、停用与新增两个提交顺序的真实锁等待；补同一学生同一requestId并发重试，核对同一完整记录、一次历史/请求及候补游标。保存独立证据与接入说明，明确调用方以Result.outcome判断、失败抛ClubFailure，本地隔离验证不称CI。不扩展重报/取消/递补/HTTP/页面，不改既有迁移或故事/冲刺状态，不提交推送。
</frozen-after-approval>
## Implementation Notes
本次是首次写入切片的单一依赖接入，非整篇故事3.1。无用户意图缺口、无不可逆操作；仅一次性隔离测试库数据写入。生产变更集中RegistrationWriteService；更新RegistrationWriteMySqlTest真实V1→V5夹具与并发测试、Test-RegistrationWrite.ps1独立证据目录和哈希范围，新增接入说明及摘要/日志。不引入公开API，复用B已有MANDATORY服务、FOR SHARE及disable排他锁。A评审提交06a9836a6f53fa33aef2d23e30ff17ba550503db，PR已合并；本轮改动另待A评审。

已完成真实服务强依赖接入，合法重复仍先只读返回，社团异常传播回滚。自查新增资格锁可能跨截止，取得社团锁后重读BusinessTime并重跑纯策略；活动锁始终持有，活动/报名事实不需释放后重读。V5不允许合法悬空活动，使用真实服务层404及外键拒绝插入验证，没有关闭约束。

独立调查代理只读核对B契约及锁顺序；oneshot启用blind-hunter独立复核，无额外评审层。复核补强满额候补的两个提交顺序、社团锁等到截止及真实1205超时后非零游标恢复。复核人回看后未发现阻塞项，不替代A正式交叉评审。

本地隔离MySQL8.4.13最终d99bc50c3d6a实例49项通过，失败/错误/跳过均0，完整脚本退出0；V1→V5从空库执行并校验。运行后源码哈希全部匹配，既有迁移无差异，实例停止、进程环境恢复及清理检查均true。原始Maven日志及摘要在docs/verification/C-registration-club-integration，说明在docs/registration-club-integration.md。首轮d7e4c1c72695因Maven缓存权限未执行测试，中间6e17b2eb6a54为44项、f2176da415c1为45项成功，历史诊断及上一轮证据保留本地隔离目录。本次证据是本地验证，非CI或完整NFR。

此处done只表示本接入切片本地实施/验证结束；没有修改故事或冲刺状态，仍待A正式评审。遵守用户指令，未暂存、提交、推送。

## Review Triage Log
| 独立复核发现 | 判定及证据/处置 |
| --- | --- |
| 正文仍44项和旧实例 | false：反馈前已同步45项，复核人撤回；最终又同步49项、d99bc50c3d6a及计数公式 |
| 正文未记社团锁后时间重检 | false：反馈前已补事务第4步和跨截止行，复核人撤回 |
| 社团锁跨截止仅有效场景 | medium，patch：参数化有空位/满额，等待确认后推进Clock，四表快照不变，最终两项通过 |
| 停用两个提交顺序仅有效场景 | medium，patch：两个顺序均参数化有空位/满额，队列及记录断言，最终四项通过 |
| 缺跨社团并发测试 | low，拒绝额外扩展：B未改的查询按PRIMARY精确clubId加共享锁，无跨社团阻塞缺陷证据；测试夹具另有停用社团，真实新增只检查活动归属 |
| 社团锁失败无回滚验证 | medium，patch：实际1205等待超时、四表快照不变、原游标1后续取2、失败请求不存在，最终通过 |
| 手工测试上下文可能掩盖生产装配 | false：ClubService/Repository和报名服务均生产Spring组件，构造器强依赖，无其他调用方或可达装配失败证据；复核人确认不是缺陷，不声称完整应用启动验证 |
| 脚本未做运行后哈希检查 | false：原有foreach verificationSources在发布前重算比较，不匹配即throw；复核人承认漏读并撤回，最终哈希差异0 |
