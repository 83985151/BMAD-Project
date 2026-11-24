---
story_id: '4.2'
epic: 4
title: 管理员查询审核下架及处理记录
status: in-progress
structure_approved: true
structure_approved_by: user
structure_approved_date: 2026-10-28
owner: A
owner_confirmed: false
reviewer: B
priority: P1
priority_confirmed: false
depends_on: ['1.2', '2.3', '2.8', '4.1']
requirements: ['FR-009', 'NFR-004', 'NFR-005', 'NFR-006']
architecture: ['ADR-002', 'ADR-004', 'ADR-006']
open_questions: ['Q-05', 'Q-16']
---
# Story 4.2: 管理员查询审核下架及处理记录

## 当前交付与验收登记（2026-11-25）

PR72实现 `3628231795443b988fcbf17d785246f40189f341` 已获B正式APPROVED并合并；55条同来源同毫秒跨页及to排除边界已集中补证，不要求重跑该专项。PR79/80后续已交付并正式接受真实REGISTRATION来源与v2游标的4.3对应范围；因此下方2026-11-19原契约摘要中的“仅EVENT/REGISTRATION为空”是PR72阶段基线，不是当前产品状态。当前增量按既有[管理员报名处置共享契约](../../../../docs/design/admin-registration-remediation-contract.md)执行，不改写本故事正式依赖4.1。

B已完成[逐AC静态盘点](../../../../docs/verification/B-final-acceptance-audit-20261125/story41-42-matrix.md)。A优先整理既有审核/驳回/下架写服务成功及回滚记录到审计查询的映射（AC1/AC4），并引用PR79/80增量完成AC5映射；B核对后作整故事验收，不由C重做原4.2。状态与Sprint对齐为in-progress，本次新增产品测试0，不把代码批准或4.3局部签收自动当作本故事全部ACCEPT。Q-05及中央问题状态分开治理，已冻结规则不重复确认。

As a 系统管理员，
I want 查询关键管理操作的历史记录，
So that 能查明谁在何时因何原因处理过哪个对象。

## 范围与责任

负责人建议 A，代码评审人 B。优先级 P1 为计划建议，未进行团队估算或排入冲刺。

交付只读操作记录列表、筛选与详情，覆盖已由 2.3/2.8 保存的审核、驳回和下架记录，预留同一记录模型对异常报名处置的查询。4.3 落地后用真实异常动作补验收；当前不依赖未来动作才能查询既有记录。建议 A 领取，尚需团队确认。

## 前置依赖与准备条件

依赖：1.2、2.3、2.8、4.1。未决项：Q-05、Q-16。本故事不能以“按默认规则”替代业务确认。

## 已冻结的查询契约（2026-11-19）

完整接口契约见 [docs/design/admin-audit-query-contract.md](../../../../docs/design/admin-audit-query-contract.md)。本节摘要作为 Story 实现基线：

- 当前仅查询 `event_review_history` 与 `event_cancellation_history` 两张既有表；动作分别为 APPROVE、REJECT、CANCEL；对象类型当前为 EVENT。
- 统一记录字段：`recordId`（REVIEW:/CANCELLATION: 复合字符串）、`objectType`、`objectId`、`objectTitle`、`clubId`、`clubName`、`action`、`actorUserId`、`actorUsername`、`occurredAt`、`reason`。详情另含来源专属 `opinion` 或 `publicReason`。
- 列表接口：`GET /api/admin/audit-records`。可选筛选：`objectType`、`objectId`、`action`、`actorUserId`、`from`、`to`、`after`；多个条件 AND 组合。
- 时间范围采用半开区间 `[from,to)`，from 包含、to 排除；时间必须带时区并按 UTC 毫秒精度比较。
- 固定每页 50 条；按 `occurredAt DESC`、来源类型（CANCELLATION 在 REVIEW 前）、来源记录 ID DESC 排序。游标必须包含时间、来源类型和来源记录 ID，不能复用单表 afterId。
- 详情接口：`GET /api/admin/audit-records/{recordId}`；非法或不存在记录统一 404。非法筛选/游标返回 400；空结果返回 200 空 records。
- 仅 ADMIN 可访问；匿名 401，其他角色 403；先鉴权再解析记录 ID。查询只读，不暴露原始 snapshot、凭据或报名人个人信息。
- `REGISTRATION` 仅作为未来对象类型预留，当前返回空结果；不从学生报名历史推导管理员处置。4.3 的异常类型、允许动作和业务影响仍由 Q-16 管理。
- 复用 V7/V8 记录，不新增迁移、不改变 Story 2.3/2.8 的写入事务。Q-05 团队容量确认不因本次契约冻结而关闭。

**Acceptance Criteria:**

### AC-1 关键字段可追踪

**Given** 通过真实审核、驳回和下架动作产生记录，
**When** 管理员打开记录列表和详情，
**Then** 能读取各次成功操作的服务端时间、操作者、对象、动作和原因/处理意见，
**And** 多次记录保留各自内容，不只返回对象最后一次状态；字段为空的合法性与上游动作规则一致。

### AC-2 记录定位与稳定遍历

**Given** 管理员按本故事冻结的 objectType/objectId、action、actorUserId、from/to 条件查询，
**When** 执行组合筛选、复合游标翻页或无匹配查询，
**Then** 所有条件按 AND 组合，时间范围采用 [from,to)，结果按 occurredAt、来源类型和来源记录 ID 稳定排序，
**And** 非法参数返回 400、无匹配返回 200 空 records，连续翻页无遗漏或重复。

### AC-3 普通角色不能读取或伪造

**Given** 学生、负责人或未登录请求访问管理审计入口，
**When** 直接请求记录或试图通过 API 编辑、删除既有记录，
**Then** 后端拒绝无权限读取，并且不存在面向客户端任意覆盖历史的入口，
**And** 不因知道活动或记录标识而泄露管理原因；普通管理查询不返回密码或登录凭据。

### AC-4 记录与事务结果对应

**Given** 审核或下架存在成功、回滚和竞争失败等真实测试结果，
**When** 查询操作记录并对照各次数据库提交，
**Then** 每次成功动作对应正确记录，失败回滚不留下虚假的成功记录，
**And** 同一重复请求不制造互相矛盾的成功历史；数据库与界面记录逐项可核对。

### AC-5 异常记录查询兼容且不依赖未来动作

**Given** 当前存在 EVENT 类型审核/下架记录，且 REGISTRATION 作为未来对象类型预留，
**When** 管理员查询 EVENT 或 REGISTRATION，
**Then** EVENT 返回真实审核/下架历史，REGISTRATION 在 4.3 尚未接入真实处置记录前返回空结果，
**And** 不得将学生主动报名/取消历史伪装成管理员异常处置；4.3 完成后必须以真实处置记录补充验收。

## 实现约束

本故事补充只读查询，不把审核/下架审计写入责任从 Epic 2 移到这里。记录以服务端可信身份与时间写入，查询接口不得允许自由指定或覆盖操作者；审计保留时长等新策略未经需求确认不擅自添加。

## 工作拆解

- [x] 明确记录筛选、对象类型和字段契约；详见 [审计查询契约](../../../../docs/design/admin-audit-query-contract.md)。
- [x] 实现只读管理页面、接口与稳定排序。
- [x] 用真实审核/下架记录验证数据完整性和回滚一致性。
- [ ] 执行越权与字段泄露检查，B 评审并复核。

## 交付与评审要求

- 本故事结构已由用户确认；具体新增职责尚待团队领取确认，结构确认不等于代码实现、测试通过或业务待定项解决。
- 交付本功能页面、后端、必要数据迁移和自动化测试；复用已有活动、报名及审计能力，只增加本故事需要的结构。
- 测试证据写明环境、输入、执行命令/步骤、预期、实际输出与结论，失败修复后保存复测结果，不预填成功数据。
- A 的代码由 B 评审，C 的代码由 A 评审；B 协调公共契约，自己修改的代码交 C 评审。
- README 同步新增管理入口和验证方法；实际技术取舍交 A 汇总 decision-log.md，不伪造讨论或测试经历。
- 上游来源与未决项详见 [epics.md](../epics.md)。未决条款转成精确验收并完成必要准备前，保持 draft。
