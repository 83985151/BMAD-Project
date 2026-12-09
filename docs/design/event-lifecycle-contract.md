---
status: user-approved-pending-team-review
maintainer: 谭园园（角色B）
updated: 2026-11-10
---
# 报名入口的活动生命周期最小映射

## 确认来源与交付边界

我按C对PR11的补充意见整理并采用本轮最小映射，现提交A/C核对；本文件不表示两位成员已批准。PR11社团管理对接文档现已合并；本补充独立处理，不表示其代码或状态映射也已获A/C批准。

本地分支为 `feat/B-event-lifecycle`，基于 `07b615d052ae2e2827b97ed3e0471bcb913af011`，只含本次活动状态补充；不夹带另一个尚未推送的社团功能分支。本次交付是代码常量、显式识别门禁及纯策略组合测试，不是活动创建、审核、下架或C生产报名写入口已实现。

## 1. 精确代码与报名含义

| 代码 | 含义 | 新增及重新报名 | 门禁结果 |
| --- | --- | --- | --- |
| `PENDING_REVIEW` | 提交后待管理员审核 | 禁止 | 抛出EventRegistrationStateException |
| `REJECTED` | 管理员已驳回、未发布 | 禁止 | 同上 |
| `PUBLISHED` | 已审核发布，未由活动取消动作取消 | 继续检查其他条件，不直接放行 | 返回false：仅表示活动未取消 |
| `CANCELLED` | 管理员下架，即活动取消 | 禁止 | 返回true：交既有U3/BR-06处理 |
| 其他、未知、暂不支持代码 | 本轮无正式映射 | 停止报名入口处理 | 抛出EventRegistrationStateException，保留原始代码供服务端诊断 |

活动生命周期的CANCELLED表示活动取消；C报名记录中的CANCELLED表示学生主动取消，两者不能混用。

表中“其他代码”的识别异常针对已成功构造的非空EventLifecycle。null、空串、纯空白在构造时即抛IllegalArgumentException，不会进入该识别方法；两类失败均不得转换为开放状态。

代码严格区分大小写，不trim或转大写后放行。`DRAFT`、`ENDED` 等也走拒绝分支，不因测试中出现就变成已支持状态。草稿入口、结束触发、驳回重提、过去时间/过期审核、截止后的容量动作仍属于Q-06待补部分。本文件没有定义这些转换，也不自动把活动取消理解为可恢复的临时隐藏。

## 2. C的最小调用方式

代码位置（相对仓库根目录）：

- `backend/src/main/java/cn/edu/club/event/EventLifecycle.java`：四个常量及 `boolean cancelledForRegistration()`。
- `backend/src/main/java/cn/edu/club/event/EventRegistrationStateException.java`：内部拒绝类型，可通过 `lifecycleCode()` 获取原始代码；不是固定HTTP或业务错误码。
- `backend/src/main/java/cn/edu/club/event/EventRegistrationAccess.java`、`JdbcEventRegistrationAccess.java`：既有加锁读取，方法签名与事务要求不变。

调用方先完成A的认证/权限，在同一数据源非只读READ_COMMITTED事务中锁活动，再识别：

```java
LockedEvent event = eventRegistrationAccess.lockForRegistration(eventId);
boolean cancelled = event.lifecycle().cancelledForRegistration();
```

识别成功后，C才可将cancelled与最新关闭标记、截止、容量及锁内统计等组成自己的报名事实。不能捕获该异常后继续按cancelled=false构造事实，也不能直接用“code不是CANCELLED”代替门禁。

本方法用于报名提交/重试入口的状态识别，不是所有查询、学生取消或名单操作的通用权限门禁。它不执行SQL、保存请求关联、修改报名/历史、进行活动取消或取得社团锁。

## 3. 既有业务条件分别检查

- `PUBLISHED`仍需检查手动关闭、锁后服务器 `now < deadline`、真实社团状态及首次/重报的轮次版本前置条件。有空位有效，满额候补；不能把满额当成活动不可报名。
- 关闭由 `registrationClosed` 表达，截止按服务器时间计算，社团停用查真实社团状态；这三项不自动改写生命周期，也不等于活动取消。
- 识别生命周期后，先区分合法同轮只读重试与产生新轮次。已关闭或已截止时，合法当前同轮有效/候补重试仍返回已有结果，不重复占额或重排；新增和重报拒绝。
- 已有有效/候补/已转正记录的合法同轮重试，在社团停用后仍只读返回本人当前结果；应先区分这类重试与产生新轮次，再对新增/重报检查社团启用状态。
- 社团停用仅阻止新增/重报及负责人写操作，不自动取消已有报名；学生取消和已有候补递补遵循Q-11、BR-03/04/06的各自条件，不能共用新增社团启用检查而误拒绝。
- 活动取消按既有U3/BR-06返回取消及本人当前结果，不回放历史有效成功。B活动取消与C持久化失效/历史仍须同事务实施；纯策略的失效展示不等于数据库已更新。
- 主动取消后或跨轮次的旧请求按已有U4过期保护处理；不以旧请求触发重报。本次不改同键异参及复合错误的既有未决优先级。

本分支不包含社团功能。社团真实服务位于独立的B功能分支 `feat/B-club-management`（本地提交 `a65ff5ae446d24dd4517abc428b4d5932356c2cc`），其未推送/未合并不等于C已可在远程使用；正式报名接入前仍须取得该依赖并共同验证。

## 4. 实际验证与未完成项

修复后针对性执行99项，全部通过、无跳过：EventLifecycleTest 18项，EventLifecycleRegistrationPolicyTest 14项，原RegistrationDecisionPolicyTest 67项。包含精确/未知代码、满额候补、关闭/等于截止限制、合法同轮只读返回及取消不回放旧成功。后两种C纯策略组合未修改C生产源码。

复现（仓库backend目录）：

```powershell
mvn -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml '-Dtest=EventLifecycleTest,EventLifecycleRegistrationPolicyTest,RegistrationDecisionPolicyTest' test
```

证据见 `docs/verification/event-lifecycle-mapping-checks.json`。这是纯Java测试，不是MySQL、HTTP、真实报名/取消事务或完整NFR验收。未改已执行迁移，未预占迁移编号，未修改日常数据库，未将任何活动/报名故事标完成。

现有活动表可以保存非空原始代码，门禁负责显式识别。活动模块后续写入口也须使用正式常量及合法转换；目前不虚构该入口或通过数据库更新假装已有真实活动。


## Q-11确认溯源与旧条款说明

本文件的社团停用边界来自 [PR11中A的Q-11决定及C的核对](https://github.com/83985151/BMAD-Project/pull/11)，对应B文档提交 `0b3875f82045cb8af918e4fa5a2d05bd05658e0d`，并由本人在聊天中提供确认。其含义是禁止新报名/重报，保留已有记录及合规取消/递补，而非停用账号或取消活动。

本分支基线中报名契约U5及项目规则旧章节仍有“社团停用待确认”的历史表述；Q-11社团停用部分以本轮明确来源为准，已在报名契约末尾追加对应说明。账号Q-12既有Session撤销时机及其余生命周期问题不因此关闭。


## 2026-11-10：同步已合并主分支

本分支已同步main提交90f3f735f7eca5538bc3bc08650853902b90c003，包含PR11对接文档及PR13身份权限实现。上文07b615d为创建分支时的历史基线；状态识别接口、四个常量和C策略保持原样。社团功能仍在独立本地分支，未因本次同步加入当前分支。

## Q-06 结项核对 · 2026-12-09

本文前部为 11 月 10 日报名入口最小映射的历史记录。后续已合并的规则及验证按下表核对。

| 生命周期事项 | 已确认、已实现的边界 | 依据 |
| --- | --- | --- |
| 驳回与重提 | 启用社团的现任负责人可修改被驳回活动并重提，保留活动 ID、创建信息和审核历史，回到 `PENDING_REVIEW`。用快照检查避免旧审核请求应用到新版本。 | [确认规则](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md) · [审核及重提验证](../verification/event-review-checks.md) |
| 过去时间与过期审核 | 创建及驳回重提要求报名截止晚于服务器当前时间，且早于活动开始。审核通过在锁内重新检查，过期的待审核活动仍可按规则驳回。V12 若提供报名开始时间，还须早于截止。 | [确认规则](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md) · [审核验证](../verification/event-review-checks.md) · [V12 回归](../verification/B-final-v12-regression-20261204.md) |
| 手动关闭与自然截止后的容量 | 截止前手动关闭仍允许符合条件的容量调整，扩容不递补。服务器时间达到截止时拒绝容量调整。重复手动关闭的只读幂等处理按原规则。 | [容量和关闭验收](../verification/B-story26-27-closeout/README.md) |
| 草稿保存与独立结束状态 | 当前创建入口直接进入待审核。学生端按已发布且已截止展示，首版查询契约未引入独立「已结束」状态。独立草稿保存入口、独立结束触发及相应状态转换明确不纳入本期交付，留待后续迭代。 | [确认规则](../../_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md) · [学生活动查询契约](student-event-query-contract.md) |

上述结项核对沿用已有验收。2026-12-09 结项确认：独立草稿保存与独立「已结束」状态均不纳入本期交付，列为后续迭代候选。本期创建直接提交待审核；不新增 DRAFT/ENDED 状态、入口或结束触发，报名截止由服务端时间判定，不改既有生命周期、驳回重提、审核、关闭、容量和报名规则。Q-06 按本期范围关闭（closed），不再阻塞交付；不宣称延期功能已实现或测试。 见 [Sprint 中央台账](../../_bmad-output/implementation-artifacts/sprint-status.yaml)。
