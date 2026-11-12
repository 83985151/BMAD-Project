---
status: implementation-contract
owner: A
reviewer: B
updated: 2026-11-11
stories: ['2.4', '2.5']
---

# 学生活动列表、搜索与详情接口契约

本文是 Story 2.4、2.5 的实现契约，依据 main 当前的 Spring Boot、活动表、社团表、报名存储和安全代码确定。它冻结本故事的 HTTP 路径、查询参数、响应字段、可见性、报名状态计算及性能范围。列表和搜索已随 Story 2.4 实现；详情在 `feat/A-student-event-detail` 实现。功能实现不等于性能或正式评审已经通过。

## 1. 当前代码依据与实现边界

- 活动数据：`club_event`，V3 建表，V6 增加 `title`、`content`、`location`、`starts_at`、`created_at`。
- 社团名称及状态：V5 的 `club` 表。BR-11/社团管理契约明确：社团软停用不取消已有发布活动，学生仍可查看。
- 当前报名：V4 的 `registration_current`，由 C 的 `JdbcRegistrationRepository.occupied(eventId)` 采用 `EFFECTIVE`、`PROMOTED` 两种状态计数。
- 已知活动生命周期：`EventLifecycle` 当前只正式识别 `PENDING_REVIEW`、`REJECTED`、`PUBLISHED`、`CANCELLED`。学生公开查询只读取 `PUBLISHED`。
- 身份：`CurrentUserProvider` 从 Spring Security 的 `AuthenticatedUser` 获取可信 userId 和 `UserRole`；学生接口只允许 `UserRole.STUDENT`。
- 时间：`BusinessTime.now()` 使用 UTC `Instant` 并截断至毫秒；活动时间在 MySQL 中按 UTC `DATETIME(3)` 显式转换。
- 当前仓库没有学生公开列表、搜索或详情 Controller；本契约新增只读查询，不修改 B 的活动写入/审核服务，不修改 C 的报名写入服务，也不新增数据库迁移。

## 2. HTTP 接口

### 2.1 活动列表与搜索

`GET /api/student/events`

| 参数 | 必填 | 默认值 | 规则 |
|---|---|---|---|
| `keyword` | 否 | 空 | 去除首尾空白；空字符串等同于不搜索；最多100个Unicode字符 |
| `page` | 否 | `0` | 从0开始的非负整数 |
| `size` | 否 | `20` | 1–50 |

搜索是单关键词的**包含匹配**，同时匹配活动标题或社团名称，大小写不敏感、重音敏感。查询层对两个字段显式使用MySQL `utf8mb4_0900_as_ci` collation，保证匹配规则一致。首尾空格不参与匹配，`%`、`_` 和反斜杠按普通字符处理，不作为用户可控的 SQL 通配符。不得搜索活动正文、地点或内部审核字段。

默认排序为 `startsAt ASC, eventId ASC`，不接受客户端指定状态、社团ID或排序字段。分页使用0基页码，超出最后一页时返回空 `items`，不报错。

成功响应（字段固定如下）：

```json
{
  "items": [
    {
      "eventId": "123",
      "title": "活动标题",
      "clubName": "社团名称",
      "startsAt": "2026-12-01T09:00:00.000Z",
      "location": "活动地点",
      "deadline": "2026-11-30T16:00:00.000Z",
      "eventStatus": "PUBLISHED",
      "registrationStatus": "OPEN"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "evaluatedAt": "2026-11-11T12:00:00.000Z"
}
```

无匹配结果返回 HTTP 200、空 `items`、`totalElements: 0`、`totalPages: 0`。

### 2.2 活动详情

`GET /api/student/events/{eventId}`

`eventId` 必须为正十进制整数路径段；无效、不存在或学生不可见的活动统一返回相同的404，避免通过接口探测隐藏活动。

成功响应：

```json
{
  "eventId": "123",
  "title": "活动标题",
  "content": "活动完整内容",
  "clubName": "社团名称",
  "startsAt": "2026-12-01T09:00:00.000Z",
  "location": "活动地点",
  "deadline": "2026-11-30T16:00:00.000Z",
  "eventStatus": "PUBLISHED",
  "capacity": 40,
  "occupiedCount": 12,
  "remainingCapacity": 28,
  "registrationStatus": "OPEN",
  "evaluatedAt": "2026-11-11T12:00:00.000Z"
}
```

字段约定：

- `eventId`：十进制字符串，不使用 JSON 数字，避免 JavaScript 对大整数精度丢失；与现有 `ManagerEventController.EventView` 一致。
- `startsAt`、`deadline`、`evaluatedAt`：UTC ISO-8601 字符串，带 `Z`，精度为毫秒。前端只格式化显示，不自行判定截止状态。
- `capacity`：活动人数上限。
- `occupiedCount`：当前占用有效名额人数，严格等于 `EFFECTIVE + PROMOTED`。不计 `WAITLISTED`、`CANCELLED`、`EVENT_INVALIDATED`。
- `remainingCapacity`：`max(0, capacity - occupiedCount)`。
- 不返回候补名单、其他学生身份、报名历史、审核意见、审核历史或内部审计字段。
- 不返回公开取消原因：已下架活动的公开详情不可访问；本人取消/失效结果及公开原因由 Epic 3 的本人报名功能承接。

## 3. 可见性与权限

1. 列表只返回 `club_event.lifecycle = 'PUBLISHED'` 且公开展示所需字段完整的活动；待审核、驳回、已下架/取消、未知生命周期代码及缺少必要展示字段的旧记录均不返回。
2. 详情仅对同一可见集合开放；隐藏或不存在的活动统一404。
3. 不以 `club.status = 'ACTIVE'` 过滤公开活动。已停用社团的既有已发布活动仍对学生可见，遵循已确认 Q-11 社团停用规则。
4. 两个接口均要求已登录的 `STUDENT`。身份只从服务端 Session Principal 读取；不接受 `studentId`、`userId`、`clubId` 或客户端状态字段作为授权依据。
5. GET 请求不需要 CSRF token；继续使用现有 Session 认证机制。

## 4. 后端状态计算

`eventStatus` 是活动生命周期字段，公开查询中固定为 `PUBLISHED`。`registrationStatus` 是后端按一次请求的同一个 `evaluatedAt = BusinessTime.now()` 计算的报名展示状态，按以下优先级：

| 优先级 | 条件 | `registrationStatus` | 页面文案 |
|---|---|---|---|
| 1 | `evaluatedAt >= deadline` | `DEADLINE_REACHED` | 已截止 |
| 2 | 尚未截止且 `registration_closed = true` | `MANUALLY_CLOSED` | 已关闭 |
| 3 | 尚未截止、未手动关闭且 `occupiedCount >= capacity` | `FULL` | 名额已满 |
| 4 | 其他公开发布活动 | `OPEN` | 报名中 |

截止优先于手动关闭，确保 `now >= deadline` 时总是显示“已截止”，符合 BR-04 与 Story 2.5 AC-3。手动关闭不等于活动取消；已关闭但尚未截止的活动仍可查看。名额已满只表示当前没有空位，不代表活动下架或详情不可见。

当前完整生命周期的 Q-06 仍在项目层面开放，但不阻塞本故事：2.4/2.5 只读取已发布活动及上述报名状态，不新增草稿、驳回、结束、恢复、自然截止后的容量写入或新的生命周期转换。首版不单独生成“已结束”状态；由于创建规则要求 `deadline < startsAt`，活动开始时截止时间已经过去，按“已截止”展示。若未来要求独立的“已结束”语义，应另行确认 Q-06 并更新契约，不在本故事猜测。

## 5. 数据访问约束

- 列表、搜索、详情都只读，不开启写操作，不取得活动排他锁。
- 报名统计基于 `registration_current`，只统计 `state IN ('EFFECTIVE','PROMOTED')`。列表为计算 `FULL` 状态也需要该汇总，但列表 DTO 不暴露人数。
- 应通过一次聚合/关联查询取得活动、社团名和有效占额，避免对每条活动逐项查询报名人数造成 N+1。
- 社团名来自 `club` 表；不读取负责人或社团管理权限作为公开过滤条件。
- 现有 V3–V7 已提供所需数据，不新增迁移、不回写历史记录、不更改 C 的表结构。

## 6. 错误响应

| HTTP | code | 场景 |
|---|---|---|
| 400 | `INVALID_EVENT_QUERY` | 页码、页长、关键词格式或长度不合法；响应包含 `message` 和 `fieldErrors` |
| 401 | `AUTH_REQUIRED` | 未登录、Session 失效 |
| 403 | `ACCESS_DENIED` | 已登录但角色不是 STUDENT |
| 404 | `RESOURCE_NOT_FOUND` | 详情不存在、不可见或路径ID无效 |

列表无结果不是错误，返回200。详情不可见与不存在不能用不同响应区分。

## 7. 性能验收

遵循已合并 PR #28 的简化方案，并将搜索纳入与列表、详情同等的 P95 阈值：

- 使用真实后端 HTTP 接口和真实 MySQL；约1000条活动，包含可见与不可见数据。
- 列表、搜索、详情分别执行100次串行请求，不并发、不专门预热、不重试。
- 固定列表参数为 `page=0&size=20`；搜索使用一个固定关键词；详情使用一个真实可见、当前无报名记录的活动ID。
- 三组各自计算 P95，均须不超过2000ms；从 HTTP 请求发起计至完整响应接收。
- 使用最近秩法 `ceil(0.95 × N)`，N=100时取排序后的第95项。错误、超时按失败保留，不能用快速失败拉低分位数；失败数单独报告。
- 浏览器只做基本功能检查，不建立页面性能门槛。空报名详情的性能结果不能替代 Epic 3 接入真实报名后的非空详情集成复测。

## 8. 实现文件建议与职责

A 新增学生查询 Controller、只读 Query Service、Repository/DTO 及前端列表和详情组件。建议接口入口为 `StudentEventController`，路径前缀 `/api/student/events`。查询层复用现有身份、安全和时间组件；不修改 `EventCreationService`、`EventReviewService`、`RegistrationWriteService` 的写入职责。B 按 A→B 分工评审，C 配合真实 MySQL 性能验收与 Epic 3 报名数据集成复测。

本文件冻结的是本次只读接口及其响应。Story 2.5 已在 PR #32 提交详情接口、页面、MVC 与隔离 MySQL 功能测试，当前等待 B 复核；约1000条数据下三组真实 HTTP P95 仍由 A、B、C 联合验收，且尚未执行，不得以构建或 PREPARE 结果替代。
