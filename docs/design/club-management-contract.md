---
status: storage-implemented-integration-pending
updated: '2026-11-09'
maintainer: 谭园园（角色B）
baseline: e504c5d578e9ce16fdf9b609b80e94a4e7ebb37f
---
# Story 1.3 社团管理对接契约

## 决策来源与实际状态

我根据用户在本聊天转述的 A 对 [PR #11](https://github.com/83985151/BMAD-Project/pull/11) 的明确回复更新本文件：A 认可对接方向，正式确认 Q-11，确认我负责 Story 1.3、优先级 P1，C 负责评审及报名侧集成核对，不重新发起业务规则确认。此处记录的是本次收到的决定，不声称 PR 已经合并或代码已经完成。

主分支已有 PR #8/#9/#10 的 V1/V2/V3、账号数据库、登录和活动加锁能力。当前 `AuthController.Identity` 仅返回 username/role，`DatabaseUserDetailsService` 未保留 userId；A 承诺的 Story 1.2 身份/授权能力尚待接入。本文件确认业务规则，不把依赖接口当成已实现。

## Q-11 正式业务规则

| 事项 | 执行规则 |
| --- | --- |
| 负责人归属 | 一个 ORGANIZER 最多归属一个社团，一个社团可有多位负责人；允许未分配，但未分配者不得执行任何社团范围业务操作；归属从数据库读取 |
| 字段与重名 | 名称保存前去除首尾空格，必填、1–100字符；全局不区分大小写唯一，停用名称仍占用；简介选填、最多1000字符 |
| 软停用 | 只改社团状态，不删除社团、归属、账号、活动、报名和历史；不等同禁用账号或取消活动 |
| 新业务 | 停用后禁止新建活动，以及已有活动的新报名和取消后重报 |
| 已有活动与报名 | 已发布活动保持学生可见，有效/候补记录保留；学生仍可按既定截止规则取消；候补按既定规则继续递补，手动关闭或活动取消时按 BR-03/BR-06 禁止递补 |
| 停用后的负责人权限 | 对已有活动保留查看、名单查看和导出；禁止新建/修改活动、调整容量及其他业务写操作；必要处置由管理员执行 |
| 恢复 | 首版无恢复入口；停用记录和名称永久保留，后续恢复须另立需求 |
| 归属变更 | 数据库事务提交后从下一请求生效，不依赖注销或重建 Session；原归属权限失效，新归属权限生效；历史活动所属社团不随负责人迁移 |

“停用社团禁止负责人操作”的一般表述按上表区分读写：明确保留已有活动查看/名单导出，不把停用等同全部读权限撤销。并发操作的鉴权与写入必须在同一业务事务中再次核对归属及社团状态，不能依赖页面缓存。

## 身份、权限及模块交接

- A 提供 `CurrentUserProvider.requireCurrentUser()`；CurrentUser 包含 `long userId`、`String username`、`UserRole role`、`AccountStatus accountStatus`。内部主键来自数据库 BIGINT，对外 JSON 为字符串。
- A 提供统一角色校验、`requireSameUser(long ownerUserId)` 与 `requireSameClub(long resourceClubId, long currentClubId)`。Session 不缓存社团归属，B/C 不自行解析 Session 或采信请求体身份。
- 我负责社团/归属持久化和按当前 userId 查询 clubId、社团状态的服务；每次受保护操作从数据库读取，由业务服务调用统一范围校验。管理员社团维护页面/API、输入校验和真实 MySQL 测试也由我负责。
- C 按正式停用规则实现报名侧准入及递补；社团模块不直接修改报名状态，也不在本故事提前实现活动创建或名单导出。
- 角色统一 `STUDENT`、`ORGANIZER`、`ADMIN`。现有 V2/开发工具使用 CLUB_MANAGER 属于待迁移的历史实现，不修改 V2，不把仅改文档当成角色已统一；需追加迁移、更新初始化工具、回归测试，并与 A 的身份代码接续。
- 未登录、失效会话或无效凭据：401 `AUTH_REQUIRED`；角色不足：403 `ACCESS_DENIED`；不存在和越权资源统一404 `RESOURCE_NOT_FOUND`；停用阻止动作返回明确业务状态错误。现有登录无效凭据响应仍为 `INVALID_CREDENTIALS`，由 A 在 Story 1.2 对齐，不宣称本次文档已修复。

## 迁移与实施安排

1. V1/V2/V3保持不变。已核对 `origin/docs/C-registration-storage` 有 V4__registration_storage.sql，不占用或改写 C 的 V4。
2. 社团/角色兼容迁移拟为 V5，当前暂存 `backend/src/main/resources/db/pending/`，普通启动不扫描；上线前再次核对所有协作分支。只有 V4 先进入正式迁移链，才对长期开发库应用 V5，避免先执行 V5 后把 V4 变成乱序迁移；不以开启 outOfOrder 掩盖冲突。
3. 可先完成 B 的表结构、事务服务、归属查询和隔离测试；待 A 提供身份/权限实现后接管理员 API/页面并完成真实登录联调。不构造虚假 CurrentUser，不抢写 A 的认证实现。
4. 名称/归属限制、软停用、权限、事务回滚及并发变更需真实 MySQL 和接口检查；C 复核及修复闭环后再判断故事完成，不因 Q-11 关闭而直接标 done。

## 追踪入口

- [Story 1.3](../../_bmad-output/planning-artifacts/club-event-registration/stories/1-3-club-management.md)
- [Story 1.2](../../_bmad-output/planning-artifacts/club-event-registration/stories/1-2-access-control.md)
- [实施规格](../../_bmad-output/implementation-artifacts/spec-1-3-club-management.md)
- [活动锁接入](../event-lock-integration.md)、[报名契约](registration-contract.md)

Q-11 已按本次 A 的决定解决；其余故事的问题及账号停用 Q-12 不因此自动关闭。上游 PRD/架构由 A 同步，本文件不冒称已修改 A 的文档。


## 本轮实际实现进度

我已实现内部 ClubService 的社团创建/修改/软停用、负责人分配/调离、实时归属查询及事务内归属/社团状态锁；V5目前待启用，隔离测试显式加载。A 的身份接口缺失，因此尚未开放HTTP入口或管理员页面，真实权限联调与C正式评审仍待完成。调用内部服务不能替代A的角色/资源校验，不把任意传入的userId当作已认证身份。


### 供 A/C 接续的 B 内部接口

`cn.edu.club.club.ClubService` 已提供：

- `findMembership(long userId)`：返回 Optional<ClubRepository.Membership>，其中为服务端内部 userId、clubId、status；无归属为空，不缓存至Session。调用者先用A的CurrentUser取得可信userId并检查角色，不从请求体取身份。
- `lockMembership(long userId, boolean write)`：必须位于调用方同一数据源的非只读业务事务中；如有关联活动，先取得活动锁，再锁用户/归属与社团，锁持有至外层提交/回滚。返回后还需执行A的same-club检查，不能只按“有归属”放行任意活动。write=true时停用返回409 CLUB_DISABLED，false时保留既有读权限；未分配返回404 RESOURCE_NOT_FOUND。
- `requireActiveClub(long clubId)`：用于新建活动、新报名和重报的事务内准入，停用时拒绝。学生合法取消和既有队列递补不调用此新业务准入门禁，仍按活动关闭/取消及截止规则处理。
- 管理员存储操作 `create/update/disable/assign` 是内部业务方法，未自带HTTP鉴权；将来由A统一授权后的管理员适配层调用。停用后不能改名释放原名称，但可保留原名称修改简介；无恢复或物理删除入口。

内部记录不是HTTP DTO，未来对外clubId/userId需转换字符串。上述接口已做存储验证，尚未接入A的CurrentUserProvider、C报名HTTP事务或管理员页面；不能据此声称跨模块验收通过。

待启用V5对已有旧活动的数据库直接拒绝，避免按同号新社团误认领；存量归属迁移需另行核实并评审，不能删除旧活动绕过。社团状态采用共享锁，停用/修改独占；锁定归属时先用户、再归属行、再社团状态，持有至业务事务结束。
