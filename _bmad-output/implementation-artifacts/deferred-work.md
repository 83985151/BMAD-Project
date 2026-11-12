# 后续工作

- source_spec: `_bmad-output/implementation-artifacts/spec-1-3-club-management.md`
  summary: 请A核对既有AuthenticatedUser在登录成功后的凭据擦除策略。
  evidence: Principal持有BCrypt摘要字段，尚未发现HTTP泄露；服务端会话是否需要擦除及实现影响未验证，属于接入前A代码，不由Story1.3扩大认证改造范围。

- source_spec: `_bmad-output/implementation-artifacts/spec-2-7-close-registration.md`
  summary: 核对自动编译Epic 2上下文中被精简的社团停用与禁止恢复约束，保持权威规则可追溯。
  evidence: 内部B5审阅确认epic-2-context精简了这些叙述；原confirmed-business-rules、社团契约及实现仍保留，属于代理上下文维护，不改变本故事业务规则或验收边界。
- source_spec: `_bmad-output/implementation-artifacts/spec-2-5-student-event-detail.md`
  summary: 为详情真实 MySQL 测试补齐每个必填展示字段独立为 NULL 的防回归夹具。
  evidence: 当前真实库测试只覆盖 content 为 NULL；title、location、startsAt 等过滤条件由实现存在但未逐项通过真实库夹具证明，本次评审要求仅修订环境恢复脚本。

- source_spec: `_bmad-output/implementation-artifacts/spec-2-5-student-event-detail.md`
  summary: 在后续联合验收中评估是否需要把真实 MySQL 与完整 HTTP/Security 链路合并为单一集成测试。
  evidence: 当前 MVC 覆盖 HTTP、安全和序列化，隔离 MySQL 覆盖真实聚合，但两者不是同一测试进程；本轮没有发现功能错误且不扩大 PR #32 脚本修订范围。
