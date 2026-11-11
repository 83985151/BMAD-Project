# 后续工作

- source_spec: `_bmad-output/implementation-artifacts/spec-1-3-club-management.md`
  summary: 请A核对既有AuthenticatedUser在登录成功后的凭据擦除策略。
  evidence: Principal持有BCrypt摘要字段，尚未发现HTTP泄露；服务端会话是否需要擦除及实现影响未验证，属于接入前A代码，不由Story1.3扩大认证改造范围。

- source_spec: `_bmad-output/implementation-artifacts/spec-2-7-close-registration.md`
  summary: 核对自动编译Epic 2上下文中被精简的社团停用与禁止恢复约束，保持权威规则可追溯。
  evidence: 内部B5审阅确认epic-2-context精简了这些叙述；原confirmed-business-rules、社团契约及实现仍保留，属于代理上下文维护，不改变本故事业务规则或验收边界。
