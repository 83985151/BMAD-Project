---
title: C｜Story 2.6／3.4｜容量协作内部服务契约
status: B-collaboration-confirmed-audit-and-version-proposals-pending
updated: 2026-11-13
---
# C容量协作内部服务契约

## 基线、用途与确认来源

文档分支基于 main `2b31b1413b0f834ba67132075017e09932e41465`。2026-11-13远程核对：PR #34仍open、未合并，HEAD为`c03922328acc671e9cbd307d20e0649efca2f3f3`。本文件仅引用该固定提交，不合入其代码。

本文件补充C内部协作及审计空缺，不重复维护B的容量方案。来源：

- [已确认业务规则](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md)、[报名契约](registration-contract.md)：模块写入权、占额、同活动锁、事务、持久队列及轮次规则。
- [B容量方案（固定提交）](https://github.com/83985151/BMAD-Project/blob/c03922328acc671e9cbd307d20e0649efca2f3f3/docs/design/capacity-adjustment-plan.md)：含后续状态更正；截止前关闭可调额但不递补，截止禁止调额已有用户确认，不能引用旧待定句重开讨论。
- [B候选端口](https://github.com/83985151/BMAD-Project/blob/c03922328acc671e9cbd307d20e0649efca2f3f3/backend/src/main/java/cn/edu/club/event/RegistrationCapacitySupport.java)与同提交EventCapacityService、ClubService、ClubRepository：B代码侧协作依据。端口源码仍写pending C review，不能据此声称三方已批准。
- [B在PR34的协作回复](https://github.com/83985151/BMAD-Project/pull/34#issuecomment-6829425215)（作者Ran0615）：第1项确认端口基础、完整锁序、同数据源同连接非只读READ_COMMITTED及整体回滚；第2项确认完成全部校验后的同容量只读no-op；第3项确认持久wait_seq转正、保留轮次与原REGISTER关联、状态与历史同事务；第4项确认额外等锁后重新取时、重检资格和跨截止整体回滚。以下相关约定的确认来源为该回复，不仅是代码或本聊天建议。审计语义仍待A确认，版本与历史对应仍待B/C固定并交A核对；不将其他候选细节一并视为已确认。

## 已确认约定与B侧实现依据

占额仅统计当前EFFECTIVE和PROMOTED，复用JdbcRegistrationRepository.occupied；不计候补、取消、失效及历史。容量正整数且不得低于锁内占额。开放报名期扩容按持久候补顺序转正；关闭后不递补、不重开；截止或取消拒绝调额，社团停用拒绝负责人调额。

B侧端口为`int occupied(long eventId)`和`int promoteWaitlisted(long eventId, Instant decisionTime)`。B开启非只读READ_COMMITTED事务；C必须加入同数据源、事务管理器和物理连接，不另开事务、不异步。容量、当前报名及历史失败整体回滚，死锁/锁超时不局部重试。B只写活动，C只写报名和历史。

固定提交中完整负责人路径锁序为：活动club_event行锁 → app_user负责人行锁 → club_organizer归属行锁 → club社团共享锁 → C所需报名行锁（按持久队列顺序）。前四步由B的authorized/lockMembership实现；最后一步是C接入约束，尚未生产实现。B可重复取得同一社团共享锁；C若重读活动不得形成反向取得新的活动锁路径。不得把传入eventId或时间当成已持锁的证明，接入需校验事务边界并验证实际锁序。

B当前仅在恰有一个适配器时认为就绪；缺失/多个时写入拒绝，未知占额不得默认零。不能注册只有统计、转正为空操作的适配器冒充整体就绪。

## B在PR34协作回复已确认的约定（C生产接入未完成）

同容量请求必须完成身份、归属、社团、生命周期、截止、If-Match、适配器就绪和真实占额校验后，才只读no-op：不更新容量、不递补、不写历史、不增版本。这里“只读”指无业务写入，仍允许必要行锁，并非readOnly事务。

递补只选当前WAITLISTED，按持久wait_seq升序转为PROMOTED，数量不超过最新空位和实际候补人数。保留registrationId、round及原REGISTER关联，不新建报名轮次或成功请求关联；不推进、回收或重置队列高水位。动态候补位置仅为读取时快照，不能作为更新排序键。

B在必要锁后取服务器UTC毫秒时间。C若额外等待报名锁等锁，取得锁后必须重新读取服务器时间、最新活动状态/关闭标记及容量占额，并重检资格；跨截止抛错，使包括已更新容量在内的整个外层事务回滚。传入decisionTime不免除重检，不接受浏览器时间。不得给学生取消套用“社团启用才允许新增”的门禁；本契约仅处理负责人容量触发。

## 待确认提案：审计与版本

A待确认语义：系统是执行转正的动作主体，实际触发者是已认证负责人，触发来源是容量扩容；后续学生取消触发属于另一个来源。建议保留三者的区别，但尚未确定持久化编码，不能把任一主体静默替代另一主体。

B/C待固定、交A核对的建议：每次实际WAITLISTED→PROMOTED，原round不变、version递增1，并恰追加一条同round、version_after为新版本的PROMOTE历史；无实际转正则不写历史、不增版本。更新条件包含原state/round/version，更新数量异常整体回滚。上述对应关系是提案，不声称既有DDL已保证。

语义与V4映射分开：current已有state/round_no/version_no/wait_seq，history已有action/from_state/to_state/round_no/version_after/occurred_at/operator_user_id/reason。operator_user_id允许NULL仅是结构空间，绝不代表系统操作者方案已确认；现有字段也未明确分别承载执行主体、真实触发者和触发来源。待A确认语义后再判断字段是否足够，不将自由文本reason擅定为审计协议。本轮不新增或修改迁移；若确需结构变化由B协调追加版本，禁止回写V4。

## 接入依赖、验收与未完成范围

B在上述回复第5项已给出接入基础c039223、正式合入依赖PR34先合并、PR33同步同一集成主线、2.7独立PR35及2.8本地准备的安排。实施前仍需核对届时实际集成基线，完成待A确认的审计语义及待B/C固定并交A核对的版本约定；已确认的端口基础和时间重检责任不重复列为待定。PR34未合并期间不能把其测试适配器当成C生产能力。独立统计验证不得解除生产就绪门禁；真实递补原语须另获实施授权，随后再与容量事务接线。

必要隔离MySQL验收：混合状态占额；缩容至占额/低于占额；扩容FIFO、候补不足及序号空洞；轮次和REGISTER关联不变；版本/历史按最终确认协议对应；关闭不递补及截止/取消/停用拒绝；额外等锁跨截止整体回滚；容量/当前更新/历史异常原子回滚；首次报名与扩容竞争不超额、不绕过原队列；本人结果和A详情查询反映提交结果。保存实际迁移链、源码哈希、原始结果和清理记录，未执行不得写通过。

技术切片独立验证不等于完整故事完成：2.6仍需真实生产接入及查询联调；3.1合法重报仍未完成；3.3还需真实本人取消、幂等和取消递补；3.4还需取消/容量竞争及活动取消原子失效等集成。不得绕过3.3依赖声称3.4完成。本文件不实现HTTP、页面、取消、重报、递补或迁移，不修改故事状态。B已提供上述分支隔离安排；具体实施排期和后续基线变化仍按实际协调记录核对。
