# Story 4.2：管理员审计查询契约

版本：2026-11-19  
状态：已冻结，作为 Story 4.2 实现与评审基线  
适用仓库：`83985151/BMAD-Project`

## 1. 目标与边界

为管理员提供跨社团、只读的审核、驳回和下架历史查询。当前数据来源仅为 Flyway V7/V8 已存在的 `event_review_history` 与 `event_cancellation_history`。

本契约不改变 Story 2.3/2.8 的审计写入责任，不新增或回填历史记录，不改变其事务、锁、If-Match 或幂等语义；不读取学生主动报名/取消历史来伪装管理员处置；不实现 Story 4.3 未批准的异常报名动作。

## 2. 数据来源与当前支持的动作

| 来源 | 对象类型 | 动作 | 原因字段 |
| --- | --- | --- | --- |
| `event_review_history` | EVENT | APPROVE、REJECT | `opinion` |
| `event_cancellation_history` | EVENT | CANCEL | `public_reason` |

只查询已真实写入的历史。V7/V8 迁移前没有审计记录的旧活动不补造记录。当前支持的对象类型只有 EVENT；REGISTRATION 是未来扩展保留值，不代表当前已有管理员报名处置数据。

## 3. 统一记录结构

列表返回 `records` 和 `nextCursor`。每条记录至少包含：

| 字段 | 类型/规则 |
| --- | --- |
| recordId | 字符串复合键：`REVIEW:<reviewId>` 或 `CANCELLATION:<cancellationId>` |
| objectType | 当前固定 EVENT；为未来 REGISTRATION 预留 |
| objectId | 活动 ID，十进制字符串 |
| objectTitle | 当前活动标题 |
| clubId | 社团 ID，十进制字符串 |
| clubName | 当前社团名称 |
| action | APPROVE、REJECT、CANCEL 原始动作码 |
| actorUserId | 历史行中的可信操作者 ID，十进制字符串 |
| actorUsername | 当前账号用户名；ID 是稳定身份依据，用户名不是历史快照 |
| occurredAt | 服务端历史时间，UTC ISO-8601，毫秒精度 |
| reason | 审核意见或下架公开原因 |

详情额外提供来源专属字段：审核记录提供 `opinion`；下架记录提供 `publicReason`。不返回原始 snapshot、密码摘要、Session/CSRF 信息、编辑令牌或报名人个人信息。V7/V8 的 snapshot 仅用于内部既有业务，不对外暴露。

操作者账号即使停用，其历史仍可查询；操作者 ID 取自审计行，不能由客户端指定。用户名取当前 app_user 关联值，不声称是操作发生时的用户名快照。

## 4. 列表 API 与筛选

`GET /api/admin/audit-records`

可选参数：

| 参数 | 规则 |
| --- | --- |
| objectType | EVENT 或预留 REGISTRATION；当前 REGISTRATION 返回空 records |
| objectId | 规范正整数；必须同时提供 objectType。EVENT 下精确匹配 event_id |
| action | 当前仅 APPROVE、REJECT、CANCEL，精确匹配 |
| actorUserId | 规范正整数，精确匹配审计行 actor_user_id |
| from | 带时区 ISO-8601，包含起点 |
| to | 带时区 ISO-8601，排除终点 |
| after | 服务端生成的不透明复合游标；首屏省略 |

所有筛选条件 AND 组合。时间区间为半开区间 `[from,to)`；from/to 可单独使用，同时提供时必须 from < to。时间按 DATETIME(3) 毫秒精度归一化到 UTC 后比较。

ID 拒绝正号、前导零、零、负数、非数字和超出有符号 64 位范围的值。objectId 缺少 objectType、未知 objectType/action、非法时间、from >= to 或非法游标均返回 400。不得忽略非法条件后扩大查询范围。无匹配返回 200 和空 records，不返回 404。

不提供关键词、社团筛选、动态排序、客户端 page/size/limit、总数统计或任意 SQL 排序参数。

## 5. 排序与游标

- 每页固定最多 50 条，不开放客户端 pageSize。
- 全部来源合并后固定按 `occurredAt DESC`、来源类型（CANCELLATION 在 REVIEW 之前）和来源表内记录 ID `DESC` 排序。
- 复合唯一排序键为 occurredAt、sourceType、sourceRecordId；跨表相同时间记录也有确定顺序。
- after 是服务端编码的复合游标，至少包含最后一条记录的 occurredAt、sourceType、sourceRecordId。不能只用单表自增 ID 分页。
- 修改筛选或主动刷新时清空游标；翻页和失败重试沿用同一组已提交筛选及游标。
- 不返回总数，不承诺跨多次 HTTP 请求的数据库快照。

## 6. 详情 API

`GET /api/admin/audit-records/{recordId}`

recordId 仅接受 `REVIEW:<正整数>` 或 `CANCELLATION:<正整数>`。未知来源、非法 ID 或不存在记录统一 404。详情返回统一公共字段及来源专属意见/原因，不返回原始 snapshot。

不提供任何审计记录编辑、删除、覆盖或补写接口。

## 7. 权限与事务

- 列表与详情均在服务端执行 ADMIN 角色校验。
- 未登录 401；STUDENT、CLUB_MANAGER 403。
- 鉴权先于 recordId 解析和数据库读取。
- 查询使用只读事务；操作者、动作和时间均来自历史表。
- 不修改 Story 2.3/2.8 的写入服务与事务。

## 8. REGISTRATION 的未来扩展

REGISTRATION 作为 objectType 预留；当前查询返回空 records。不得把 `registration_history` 中学生主动报名或主动取消记录映射为管理员异常处置。4.3 明确并实现真实异常动作后，才能扩展数据来源、动作白名单、详情字段和 MySQL 验收；受控夹具仅验证映射兼容，不能作为真实业务动作证据。

## 9. 对应验收

1. 真实审核通过、驳回和下架记录均能被查到，包含时间、操作者、对象、动作及意见/原因。
2. 同一活动多次审核保留多条历史。
3. objectType/objectId、action、actorUserId 和 from/to 筛选按 AND 组合。
4. 半开时间边界和相同时刻跨表排序有明确测试。
5. 复合游标连续翻页无重复、无遗漏；失败重试沿用同一游标。
6. 匿名 401、学生/负责人 403；详情鉴权先于记录 ID 解析。
7. 查询只读，不暴露 snapshot 或敏感字段。
8. 成功事务有对应记录，回滚和竞争失败不留下虚假成功记录。
9. REGISTRATION 当前为空；4.3 后以真实管理员处置记录补测。

## 10. 需求未决项

本契约关闭 Q-16 中属于 Story 4.2 的审计查询筛选口径。Q-16 对 Story 4.3 的异常报名类型、允许动作、原因要求、状态转换、截止/下架边界、名额及候补影响仍保持开放。Q-05 团队工作量/领取确认也不因本契约而关闭。
