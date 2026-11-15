---
title: C｜Story 2.6／3.4｜容量协作内部服务契约
status: production-integrated-story26-done-story34-pending
updated: 2026-11-15
---
# C容量协作内部服务契约

## 当前实施状态（2026-11-15）

PR37 契约已合并，PR40 的 RegistrationCapacityService、FIFO 及结构化 PROMOTE 审计已生产接入，并获 A/B 批准。新增字段已由 V9 承接，V8 用于活动取消；V1–V9 均不可回写，本批不新增迁移。主线 f71beee 的真实 Session/CSRF 容量与关闭贯通见[联合证据](../verification/B-story26-27-closeout/README.md)，C 已在 PR52 确认2.6具备完成条件，本次单独同步为 done；PR52已合并，原AC2缺口保留为历史；PR54已补齐资格服务和真实MySQL专项，C复核7eb4aa0后确认2.7具备done条件，当前同步done，见[AC2证据](../verification/B-story27-cancellation-eligibility/README.md)。3.4及完整NFR不随2.6完成，本PR状态文字增量待 C 核对批准，无需补测。

以下 PR34/37 的固定提交、提案编号冲突及当时未生产接入描述属于历史来源；不再表示当前仍缺适配器或 V9 未分配。学生取消来源为后续3.3/3.4预留，本轮未实测真实学生取消/递补，完整后续故事和 NFR 状态不变。

## PR37 冻结契约与历史来源（保留原文）

## 基线、用途与确认来源

文档最初起点为main `2b31b14`；当前PR #37实际base与远程main均为`4791e6ce19d0ebb70751589c09508bfebaba2c0e`，本次修订前head为`55049fbfe60b61648e15c7503f075dd8ffb968f3`。PR #34已于2026-11-12合并，合并提交为上述4791e6c。`c03922328acc671e9cbd307d20e0649efca2f3f3`仅保留为原评审源码快照，不是当前main。此为文档核对基线，未来生产接入须重新同步并固定届时最新集成基线。

本文件补充C内部协作及审计空缺，不重复维护B的容量方案。来源：

- [已确认业务规则](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md)、[报名契约](registration-contract.md)：模块写入权、占额、同活动锁、事务、持久队列及轮次规则。
- [B容量方案（固定提交）](https://github.com/83985151/BMAD-Project/blob/c03922328acc671e9cbd307d20e0649efca2f3f3/docs/design/capacity-adjustment-plan.md)：含后续状态更正；截止前关闭可调额但不递补，截止禁止调额已有用户确认，不能引用旧待定句重开讨论。
- [B候选端口](https://github.com/83985151/BMAD-Project/blob/c03922328acc671e9cbd307d20e0649efca2f3f3/backend/src/main/java/cn/edu/club/event/RegistrationCapacitySupport.java)与同提交EventCapacityService、ClubService、ClubRepository：B代码侧协作依据。端口源码仍写pending C review，不能据此声称三方已批准。
- [B在PR34的协作回复](https://github.com/83985151/BMAD-Project/pull/34#issuecomment-6829425215)（作者Ran0615）：第1项确认端口基础、完整锁序、同数据源同连接非只读READ_COMMITTED及整体回滚；第2项确认完成全部校验后的同容量只读no-op；第3项确认持久wait_seq转正、保留轮次与原REGISTER关联、状态与历史同事务；第4项确认额外等锁后重新取时、重检资格和跨截止整体回滚。以下相关约定的确认来源为该回复，不仅是代码或本聊天建议。后续审计及版本决定见下列PR37实际回复，不扩大其他候选细节的确认范围。


- [B在PR37的回复](https://github.com/83985151/BMAD-Project/pull/37#issuecomment-6843029549)：确认版本与历史对应，澄清无候补合法扩容仍可保存，并确认PR34已合并。
- [A在PR37的最终决定](https://github.com/83985151/BMAD-Project/pull/37#pullrequestreview-5885946882)：确定审计字段语义及版本历史约定。迁移技术编号与故事状态按下文仓库核对结果说明。

## 已确认约定与B侧实现依据

占额仅统计当前EFFECTIVE和PROMOTED，复用JdbcRegistrationRepository.occupied；不计候补、取消、失效及历史。容量正整数且不得低于锁内占额。开放报名期扩容按持久候补顺序转正；关闭后不递补、不重开；截止或取消拒绝调额，社团停用拒绝负责人调额。

B侧端口为`int occupied(long eventId)`和`int promoteWaitlisted(long eventId, Instant decisionTime)`。B开启非只读READ_COMMITTED事务；C必须加入同数据源、事务管理器和物理连接，不另开事务、不异步。容量、当前报名及历史失败整体回滚，死锁/锁超时不局部重试。B只写活动，C只写报名和历史。

固定提交中完整负责人路径锁序为：活动club_event行锁 → app_user负责人行锁 → club_organizer归属行锁 → club社团共享锁 → C所需报名行锁（按持久队列顺序）。前四步由B的authorized/lockMembership实现；最后一步是C接入约束，尚未生产实现。B可重复取得同一社团共享锁；C若重读活动不得形成反向取得新的活动锁路径。不得把传入eventId或时间当成已持锁的证明，接入需校验事务边界并验证实际锁序。

B当前仅在恰有一个适配器时认为就绪；缺失/多个时写入拒绝，未知占额不得默认零。不能注册只有统计、转正为空操作的适配器冒充整体就绪。

## B在PR34协作回复已确认的约定（当时 C 生产接入未完成）

同容量请求必须完成身份、归属、社团、生命周期、截止、If-Match、适配器就绪和真实占额校验后，才只读no-op：不更新容量、不递补、不写历史、不增版本。这里“只读”指无业务写入，仍允许必要行锁，并非readOnly事务。

递补只选当前WAITLISTED，按持久wait_seq升序转为PROMOTED，数量不超过最新空位和实际候补人数。保留registrationId、round及原REGISTER关联，不新建报名轮次或成功请求关联；不推进、回收或重置队列高水位。动态候补位置仅为读取时快照，不能作为更新排序键。

B在必要锁后取服务器UTC毫秒时间。C若额外等待报名锁等锁，取得锁后必须重新读取服务器时间、最新活动状态/关闭标记及容量占额，并重检资格；跨截止抛错，使包括已更新容量在内的整个外层事务回滚。传入decisionTime不免除重检，不接受浏览器时间。不得给学生取消套用“社团启用才允许新增”的门禁；本契约仅处理负责人容量触发。

## 已确认约定：审计、版本与历史

自动转正action=PROMOTE，executor_type=SYSTEM。operator_user_id保存发起上游操作的已认证用户ID：扩容为负责人，学生取消为该学生，二者不得NULL。新增独立结构化trigger_source，分别为CAPACITY_INCREASE或STUDENT_CANCEL。reason仅为可选人类说明，不承载执行主体、触发者或来源。仅真正无已认证自然人触发的系统自主动作允许operator_user_id=NULL。本切片只实现容量来源，学生取消来源是契约预留，不代表取消能力已实现。

每次真实WAITLISTED→PROMOTED保留registration_id、round和原REGISTER关联，报名version加1，同事务恰追加一条PROMOTE历史，记录from_state、to_state、round_no、version_after。无实际转正不增加的是报名记录版本及PROMOTE历史；没有候补时合法扩容仍可保存。同容量请求只有完成全部校验后才no-op。回滚不得留下容量、报名状态、版本或历史的部分变化。

语义与结构映射分开：V4的current已有state/round_no/version_no/wait_seq，history已有action/from_state/to_state/round_no/version_after/occurred_at/operator_user_id/reason；executor_type、trigger_source及相应约束由后续新增迁移补充，具体未占用版本由B协调。V4不得回写，字段允许NULL本身不构成审计协议依据。

A回复中的“新增V5”编号与仓库现状冲突：当前V1–V7已存在，V5为V5__club_management.sql，V6为活动创建、V7为审核历史。仅调整技术编号，不改变A确定的语义；本PR不创建迁移或生产代码，也不预占下一编号。

## 接入依赖、验收与未完成范围

B在上述回复第5项已给出接入基础c039223、正式合入依赖PR34先合并、PR33同步同一集成主线、2.7独立PR35及2.8本地准备的安排。实施前仍需核对届时实际集成基线，落实上述已确认审计及版本约定；已确认的端口基础和时间重检责任不重复列为待定。PR34虽已合并，其测试适配器仍不能当成C生产能力。独立统计验证不得解除生产就绪门禁；真实递补原语须另获实施授权，随后再与容量事务接线。

必要隔离MySQL验收：混合状态占额；缩容至占额/低于占额；扩容FIFO、候补不足及序号空洞；轮次和REGISTER关联不变；版本/历史按最终确认协议对应；关闭不递补及截止/取消/停用拒绝；额外等锁跨截止整体回滚；容量/当前更新/历史异常原子回滚；首次报名与扩容竞争不超额、不绕过原队列；本人结果和A详情查询反映提交结果。保存实际迁移链、源码哈希、原始结果和清理记录，未执行不得写通过。

技术切片独立验证不等于完整故事完成：2.6仍需真实生产接入及查询联调；3.1合法重报仍未完成；3.3还需真实本人取消、幂等和取消递补；3.4还需取消/容量竞争及活动取消原子失效等集成。不得绕过3.3依赖声称3.4完成。本文件不实现HTTP、页面、取消、重报、递补或迁移，不修改故事状态。B已提供上述分支隔离安排；具体实施排期和后续基线变化仍按实际协调记录核对。

PR37 当时远程main的sprint-status.yaml记录：2.6为in-progress，3.1、3.3、3.4为backlog。A/B回复中的完整故事未完成边界予以保留，但不将其泛称in-progress用于覆盖尚未开工的故事；本PR不修改状态文件。
