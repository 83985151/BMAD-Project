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
- source_spec: `_bmad-output/implementation-artifacts/spec-2-8-take-down-event-preparation.md`
  summary: 复核编译Epic2上下文，恢复社团停用可见性、保留报名和负责人只读权限的完整约束。
  evidence: 本轮context刷新丢失旧段落；业务权威规则未变，实际取消不按社团启停限制；工作流规定agent-context维护延后。

- source_spec: `_bmad-output/implementation-artifacts/spec-2-8-take-down-event-preparation.md`
  summary: 未验证medium候选：统一评估项目请求体资源限制，防止超大无效JSON导致资源压力。
  evidence: 当前控制器最终按1000码点拒绝，尚无大请求资源耗尽实测；需核对容器/代理限额及内存测量后判断，不将其记为已确认漏洞。

- source_spec: `spec-2-8-take-down-event-preparation.md`
  summary: 已合并2.6容量端点的重复JSON键及尾随值解析需专项核实并统一严格请求协议。
  evidence: S1：默认JsonNode解析不能保留重复键信息，尾随对象缺显式拒绝；系PR34既有行为，本轮仅整合主线，后续补请求级验证并处理。
- source_spec: `spec-2-8-take-down-event-preparation.md`
  summary: C取消生产接入时验证适配器不修改B活动字段，必要时增加最终取消快照完整性守卫（medium影响未验证）。
  evidence: S2：当前没有生产实现且首次409，无法认定未来C会越权；需实际实现评审及注入活动字段异常变更，验证全事务回滚。
- source_spec: `_bmad-output/implementation-artifacts/spec-event-ui-focus-wrap.md`
  summary: 评估关闭报名提交开始及会话存储失败时的焦点安置。
  evidence: 原有 perform 路径会删除确认按钮；本次修复仅涉及打开和主动退出确认，提交路径仍可能使焦点落在 BODY，未影响请求与恢复标记语义。
