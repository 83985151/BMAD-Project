# 后续工作

- source_spec: `_bmad-output/implementation-artifacts/spec-1-3-club-management.md`
  summary: 请A核对既有AuthenticatedUser在登录成功后的凭据擦除策略。
  evidence: Principal持有BCrypt摘要字段，尚未发现HTTP泄露；服务端会话是否需要擦除及实现影响未验证，属于接入前A代码，不由Story1.3扩大认证改造范围。
