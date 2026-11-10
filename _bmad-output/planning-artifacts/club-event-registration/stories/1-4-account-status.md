---
story_id: '1.4'
epic: 1
title: 管理员维护三类账号状态
status: done
structure_approved: true
structure_approved_by: user
structure_approved_date: 2026-10-28
owner: A
owner_confirmed: true
reviewer: B
priority: P1
priority_confirmed: false
depends_on: ['1.1', '1.2']
requirements: [FR-001, FR-009, NFR-004, NFR-005]
architecture: [ADR-001, ADR-002, ADR-004]
open_questions: []
updated: 2026-11-11
---
# Story 1.4: 管理员维护三类账号状态

As a 系统管理员，
I want 查看和管理学生、负责人及管理员账号的可用状态，
So that 无效或被停用的身份不能继续取得不应拥有的访问权限。

## 范围与责任

负责人 A（已确认），评审人 B。账号状态管理页面、接口及测试已完成；复用 1.1 的账号数据和 1.2 的认证授权能力，不扩展注册、重置密码和任意提权功能。PR #18 已通过 B 的 APPROVED 评审并于 2026-11-10 合并到 main。

## 前置依赖与准备条件

依赖 1.1、1.2，不依赖 1.3。Q-12 已于 2026-11-10 按 [BR-09](../confirmed-business-rules.md#br-09-账号状态管理员保护与会话撤销) 确认；本故事按 ACTIVE/DISABLED 两种状态、管理员保护和 SessionRegistry 会话撤销规则实施。Q-05 仍是跨故事的全局职责/团队容量问题，不改变本故事已明确的账号管理范围。

**Acceptance Criteria:**

### AC-1 管理三类账号

**Given** 管理员已登录，数据库存在三类开发账号，
**When** 打开账号管理页面并查看账号，
**Then** 可识别账号身份和当前可用状态，
**And** 响应不包含密码、密码摘要或登录凭据。

### AC-2 合法状态变更持久化

**Given** 管理员已登录，目标账号状态为 ACTIVE 或 DISABLED，
**When** 管理员将 ACTIVE 改为 DISABLED，或将 DISABLED 改为 ACTIVE，
**Then** 数据库和页面显示一致的新状态，
**And** 将状态改为当前已有状态时按幂等 no-op 成功处理；不存在账号和其他非法状态值被拒绝，账号角色不能借此修改。

### AC-3 停用对认证访问生效

**Given** 测试账号至少拥有两个有效 Session，
**When** 管理员停用该账号且状态变更事务成功提交，
**Then** 该账号全部已登记 Session 均被标记为过期；每个旧 Session 的下一次受保护请求均返回 401 AUTH_REQUIRED 并使 Session 失效，新登录被拒绝，
**And** 旧 Session 的 GET 请求，以及携带停用前旧 CSRF token 的受保护写请求（至少覆盖 POST），均返回 401 AUTH_REQUIRED，而不是 403 CSRF 错误，
**And** 若停用事务回滚，账号仍为 ACTIVE，原有 Session 不得被撤销；若登录与停用并发，登录创建的 Session 必须被拒绝或在停用提交后撤销，两操作结束后不得残留可用 Session，
**And** 停用提交前已经通过安全过滤器的在途请求允许完成；账号重新启用后旧 Session 仍然失效，必须重新登录。自动化测试分别覆盖多 Session 全部撤销、事务回滚、登录/停用并发、旧 Session GET、旧 CSRF 写请求和重新启用后的旧 Session。

### AC-4 管理入口防越权

**Given** 学生或负责人已登录，
**When** 直接调用账号状态修改接口，
**Then** 请求被服务端拒绝，目标账号状态不变，
**And** 请求体携带 ADMIN 角色或其他用户标识不能越权。

### AC-5 管理员自操作保护

**Given** ADMIN 已登录，且系统存在一名或多名 ACTIVE ADMIN，
**When** 管理员尝试停用自己的账号、停用其他管理员或并发停用管理员账号，
**Then** 自停用一律拒绝；停用其他 ADMIN 后必须至少保留一名 ACTIVE ADMIN，最后一名有效管理员不得被停用，
**And** 管理员保护在数据库事务内并发安全；至少两名有效管理员时允许停用其中一名，另一名仍可管理和重新启用账号。

## 实现约束

停用必须由后端授权并持久化，不能靠前端隐藏按钮生效。仅使用现有 ACTIVE/DISABLED 状态，不增加数据库迁移或 session_version。成功停用事务提交后，通过 Spring Security SessionRegistry 将目标账号全部 Session 标记过期；下一次受保护请求返回 401 AUTH_REQUIRED，重新启用不恢复旧 Session。登录创建 Session 时先登记再复核账号状态；若已 DISABLED，立即使新 Session 失效并拒绝登录，避免登录/停用并发留下可用 Session。登出和 Session 销毁时清理登记；事务回滚不得撤销会话。旧 Session 的 GET 和携带旧 CSRF token 的受保护 POST 均按未认证返回 401 AUTH_REQUIRED，不返回 403。最后一个 ACTIVE ADMIN 的保护须通过事务锁定和重读保证并发安全。保持现有 CSRF、HttpOnly Session Cookie 和 BCrypt 配置。

## 工作拆解

- [x] A 已按 BR-09 确认 Q-12，并记录状态转换、管理员保护和 Session 撤销规则。
- [x] 实现管理员账号列表、状态动作及错误反馈。
- [x] 接入账号状态检查和已确认的会话失效策略，并确保仅在停用事务提交后撤销 Session。
- [x] 覆盖多 Session 撤销、事务回滚、登录/停用并发、旧 Session GET/旧 CSRF POST 的 401、重新启用不恢复旧 Session，以及三类账号、越权和管理员保护测试；验证结果见 `docs/verification/A-story-1.4-review-fixes.md`。
- [x] B 完成最终 APPROVED 评审；A 根据评审意见修复并更新开发说明，PR #18 已合并。
## 交付与评审要求

- 故事结构已由用户确认，Q-12 已由 BR-09 关闭；Story 1.4 的 AC、自动化测试、B 最终评审及修复复核均已完成，PR #18 于 2026-11-10 合并到 main。测试证据见 `docs/verification/A-story-1.4-review-fixes.md`。Story 1.4 标记为 done 不代表整个项目的 NFR 验收已完成。
- 交付包含该功能的页面、后端、所需数据库迁移及自动化测试；仅创建当前故事需要的实体。
- 同步 README 中受影响的环境、初始化、启动和测试命令；证据记录实际执行命令、输入和输出，不预填通过结果。
- 按原分工：A 的代码由 B 评审，B 的代码由 C 评审，C 的代码由 A 评审；作者修复后由评审人复核。
- 必需输入：用户提供的 product-brief.md、prd.md、architecture.md、分工.md，路径详见上级 epics.md 的 inputDocuments。技术版本与未定业务规则必须按实际确认结果补充。
