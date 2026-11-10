---
title: '社团管理开工前对接准备'
type: 'chore'
created: '2026-11-09'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
context: []
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** PR #10 合并后，需要明确我作为 B 的下一步，以及 Story 1.3 仍欠缺的身份接口和业务决定，避免直接按未经确认的假设实施。

**Approach:** 在独立分支整理一份第一人称对接草案并加入现有文档导航，列明当前代码事实、A/B/C 交付边界、待确认规则和迁移协调。该任务仅交付准备材料，不实施社团业务、不改变团队决定或故事完成状态。

</frozen-after-approval>

## Implementation Notes

- 维护人：谭园园（角色B）。基线 df4c3aaf23890b1df226a3ed1aaed2329dd11c40；分支 docs/B-club-handoff。
- 已核对 Story 1.3 的 Q-11、当前身份代码及主分支迁移状态；新增 docs/design/club-management-contract.md，更新 docs/README.md 导航。
- 待确认规则保留在对接草案中，不据此编写迁移或业务代码；未更改 sprint-status 中的故事状态。本次也不全面清理既有冲刺历史状态，后续应根据逐故事验收依据单独更新。
- 仅文档修改，跳过应用运行、界面和业务测试；验证导航链接、差异格式及事实表述，并进行独立内容审查。

- 用户确认：社团规则尚未与 A/C 确认，本次先整理对接提案。独立审查完成，三项发现均已修正；文档相对链接全部存在，差异格式检查通过。未运行应用测试。

## Review Triage Log

- medium / patch：遗漏 Q-05 的领取与团队容量确认，原故事 owner_confirmed 为 false；现已将 B 标为拟领取，并补齐开工前确认条件。
- medium / patch：仅提身份接口可能误作 Story 1.2 完整就绪；现补充权限表、拒绝语义、资源检查和验证依据，仍需逐项核验依赖。
- medium / patch：统一授权责任可能被理解为业务服务不必校验资源；现明确 A 提供通用能力、B 在业务服务执行具体资源检查。

- 2026-11-09：用户确认 Q-11 建议符合本人想法，并授权推送提案、创建 PR 和邀请 A/C；同步已合并 PR #9 的最新主分支 e504c5d，更新提案事实。团队业务规则仍待 A/C 确认。


## 2026-11-10：根据 PR #11 最新回复修订

我已按用户提供的 A/C 补充及用户授权更新原文档分支：Q-11 和 B/P1 分工已明确；以 A 最新“请以本条为准”的约束统一正式代码 STUDENT/CLUB_MANAGER/ADMIN，ORGANIZER 仅作概念名称，不安排角色重命名、不回写 V2。CurrentUser 的角色和账号状态来自认证 Principal，Q-12 仍待；归属从当前 userId 每请求查库，不存 Session、不采信客户端当前归属。

本次只修改对接文档、导航和本准备记录；业务实现分支继续暂停，不复制其源码、迁移、测试或实施规格到 PR #11。旧日期下“待确认”记录保留为历史，以本次正式约定为当前口径。验证仅限文档链接、格式、决策一致性及 PR 差异，不声称运行测试或正式功能通过。
