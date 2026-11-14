---
title: C｜Story 3.1｜报名页面与合法重报HTTP接线
status: in-progress
route: oneshot
created: 2026-11-14
---
<frozen-after-approval>
## Intent
以72db280436d005403474c6f661c972a81bfedeeb为共同main基线（PR33/49已合并），完成Story3.1剩余HTTP及页面接线和必要真实验证。不增加学生取消/完整我的报名/新迁移，不提交推送、不自行标故事完成。
</frozen-after-approval>
## Implementation Notes
后端仅扩展RegistrationInput精确CANCELLED四字段，round/version为正BIGINT十进制字符串；既有HttpService依Result.outcome映射及投影外事务可直接复用，不修改内部重报服务。增量说明见docs/design/registration-http-reapply-contract.md。前端和专项测试并行实施；已确认规则不重问，HTTP字段表示是本轮可逆技术选择而非虚构团队决定。

AC跟踪：AC1/2详情操作与结果反馈由页面接线覆盖；AC3重报幂等复用PR49并补HTTP；AC4最后名额复用既有证据不新增压力矩阵；AC5关闭/截止/取消拒绝与页面反馈；AC6真实身份/CSRF及首次、重报投影回滚；AC7已取消夹具重报HTTP/页面，真实学生取消→重报保留Story3.3边界。实际测试和用户验收结论另录，不将计划写通过。

## Story3.1 AC1–AC7验收映射（本地切片，不修改故事状态）

| AC | 可复用证据 | 本轮新增/待验证 | 边界 |
| --- | --- | --- | --- |
| AC1有名额有效 | 首次HTTP42项及内部首次事务49项 | 详情页提交、有效反馈、刷新名额 | 页面/集成结果以实际执行记录为准 |
| AC2满额候补 | 首次HTTP42项候补/动态位置 | 页面候补反馈、当前结果刷新 | 位置是快照，不暴露持久排序键 |
| AC3同人重复 | 首次内部49项并发及重报内部14项 | 重报HTTP同/异requestId重复及恢复交互 | 不扩大并发压力矩阵 |
| AC4最后名额竞争 | 首次HTTP42项及内部49项现有竞争证据 | 仅整合影响时补验 | 不把复用证据称本轮重跑 |
| AC5状态限制 | 首次HTTP42项及真实活动/社团服务 | 页面关闭/截止/取消反馈、重报HTTP拒绝 | 不新增取消能力 |
| AC6身份/异常 | 首次HTTP42项Session/CSRF与投影回滚、重报内部14项原子回滚 | 重报HTTP身份/严格输入/投影回滚、页面未知结果 | 不将模拟前端测试称真实HTTP |
| AC7合法重报 | 已合并PR49内部14项、原49项复用 | 已取消合法夹具下重报HTTP、详情操作 | fixture不等于真实学生取消；3.3仍需真实取消→重报 |

上述数量是历史套件规模与复用来源，不相加作为本轮验收数量。新增HTTP及前端实际结果后填，当前编译通过不能替代验收；本地技术完成不代表完整Story3.1完成或交叉评审已完成。

实际本地交付：新增真实BootHTTP10/0/0/0，前端4文件25项及build通过；独立复核两项状态竞态已修回看。最终变更清单、AC结果、证据及剩余边界见docs/story31-registration-local-results.md。保持仅本地，不改故事状态。
