---
title: Story3.5负责人本社团名单集中交付
type: feature
created: 2026-11-16
status: in-review
route: dispatch
baseline_commit: fc5c85a7160b3252d94a89dadc1f5ad8842e21d2
context:
  - F:/BMAD-C-registration-reapply/AGENTS.md
  - F:/BMAD-C-registration-reapply/project-context.md
  - F:/BMAD-C-registration-reapply/.local/story35/S35-D1.md
  - F:/BMAD-C-registration-reapply/_bmad-output/planning-artifacts/club-event-registration/stories/3-5-view-registration-roster.md
  - F:/BMAD-C-registration-reapply/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md
---

<frozen-after-approval>

## Intent

按用户启动授权及A/B批准S35-D1@6bb5de2实现一个负责人名单GET及页面，集中完成定向隔离验证。A来源PR62#issuecomment-6915487885，B来源PR62#issuecomment-6915723859。两者同版批准，不再请求确认。C实现测试，A正式评审，B仅实际接口/数据库依赖。

## Boundaries & Constraints

始终遵守S35-D1的参数、DTO白名单、排序及RR单响应快照；学生标识username标签“学生账号”，当前有效含PROMOTED，当前候补动态位置，历史不计人数。每请求非加锁查当前归属，停用仍读。复用ID-D1与no-store，保留旧范围。

不新增迁移或改旧迁移，不调用带业务写锁的活动服务，不做Excel或写动作，不提交/推送/创建PR/发布评论，不改故事/sprint状态。Q14保持暂停NOT_RUN。保护S32-P1、其他文件、证据、方案分支、stash。不得重跑原容量/取消全套或3.4AC3既有证据。所有操作显式F:/BMAD-C-registration-reapply，写入/运行工具请求require_escalated，不用默认C目录。

## I/O & Edge-Case Matrix

| 场景 | 输入 | 预期 |
| --- | --- | --- |
| 授权查询 | 当前CLUB_MANAGER本社团 | 200 REGISTRATION_ROSTER，3视图严格字段及同快照统计 |
| 权限拒绝 | 匿名/错误角色/跨club或未分配 | 401/403/404，不泄漏私有名单，全部no-store |
| 输入非法 | 未知/重复query、非法page/size/view/ID或offset溢出 | 400 INVALID_ROSTER_INPUT |
| 关闭及活动取消 | 真实业务提交后读 | 关闭保留，活动取消当前零、历史保留失效和公开原因 |
| 页面响应 | 正常、迟到、换号/重登/ABA、缺标记 | 前响应后同context才展示，旧响应不可覆盖，错误不是空 |
| 静态多页 | 混合状态、多轮并列时间、空/越界 | 稳定顺序全遍历无重复遗漏，跨页不宣称冻结 |

</frozen-after-approval>

## Code Map

- backend/src/main/java/cn/edu/club/security/AccessAuthorizer.java、club/ClubService.findMembership：复用无锁归属；不复用lockMembership及EventCreationService RC写锁。
- registration/application/MyRegistrationsService.java、persistence/MyRegistrationsRepository.java：RR/DTO/动态位次/历史查询模式；新增ManagerRosterRepository/Service/Controller/局部异常处理。
- security/AuthContextFilter.java、registration/http/RegistrationNoStoreFilter.java、frontend/src/auth-context.js：新增名单GET匹配，保留既有本人GET/取消POST。
- frontend/src/components/EventCreation.vue：现有活动列表，新增名单入口；ManagerRoster.vue独立面板，复用request前后认证标记，详情/分页/刷新/异步保护。
- scripts/Test-StudentCancellationHttp.ps1及StudentCancellationHttpMySqlTest.java：真实隔离Boot/Session/MySQL运行与业务动作参考，不修改其历史证据，复制成独立ManagerRoster专项并去掉多余旧测试。
- V2 username、V4 current/history索引及V5归属、V8公开原因、V9/V10保留。历史roundRegisteredAt取本轮REGISTER/REAPPLY，不取当前registered_at。

## Tasks & Acceptance

- [x] backend registration下新名单只读Repository/Service/Controller/handler：单GET、三view分页、白名单、实时归属、独立RR，拒绝外层事务避免沿用非RR。
- [x] 三个共享安全/请求匹配文件仅增范围，组件与EventCreation接线。
- [x] ManagerRoster组件测试、受影响旧范围回归和生产构建，日志保存在docs/verification/C-story35-manager-roster/。
- [x] 新ManagerRosterHttpMySqlTest及Test-ManagerRosterHttp.ps1：真实Boot/Session/MySQL权限/白名单/读取零写入、静态多页、历史/动态位次/RR、真实取消/递补/重报/容量/关闭/活动取消后读；实际Principal与上下文，包括ABA/重登。EXPLAIN保存为必要证据，现有索引不足先报不擅迁移。
- [x] docs/story35-manager-roster-local-results.md、README、必要证据/source-hashes：AC1–5与3.3AC8、3.4AC5/AC6名单子项映射，真实方法/执行次数区分，哈希/清理/边界；3.6导出未验收、Q14 NOT_RUN、非真实浏览器E2E。
- [x] 审查diff并修复发现，留下未提交本地完整交付供独立复核。

AC：给定真实混合数据与负责人，查询则当前/历史/人数及字段均符合固定契约；给定真实写入动作完成，刷新则与数据库提交结果一致；给定账号/归属变化，后续查询拒绝旧资源/不显示错归属响应；给定隔离验证结束，所属进程与端口清理且日常库不动。

## Implementation Notes

用户已批准S35-D1并要求持续完整本地交付，覆盖默认中间审批/提交/故事状态流程；不再重复审批。spec不更改正式故事状态。Maven必须项目-gs/-s。验证用真实MySQL8.4.13，不用mock冒充数据库事务/快照。原3.4AC3目录只读保留，不归档本轮。

## Review Triage Log

内部工作流审查，不替代随后C独立复核或A正式评审。每项分别核对：
1. medium / patch：ManagerRoster identity-changed未接入父层。已补EventCreation清理与App既有清理入口，新增App集成断言且保留pending意图。
2. false：需要新应用logout信号总线。App既有identity改变通过v-if/key卸载EventCreation/ManagerRoster，组件卸载与props代际保护已经覆盖；无现成遗漏总线，不另造机制。
3. low / patch：evaluatedAt在查询末尾取时。已改快照工作开始捕获，不承诺MySQL精确提交时间。
4. low / patch：空名单1/0页。totalPages=0时隐藏分页，组件断言通过。
5. low / patch：取消活动仅见“未手动关闭”可能误解。新增参与已失效提示，保留独立关闭标志，不改变规则。
6. low / patch：动态位置子查询缺完整计划。已以305当前记录保存完整生产SELECT关联COUNT的真实EXPLAIN，不扩大NFR或新增迁移。
7. low / patch：轮次时间子查询计划不足。同上保存完整history关联MIN查询；规模性能仍是未验证边界。
8. low / rejected：建议将List<?>及Map全部重构为typed projection。当前分视图输出record、HTTP精确白名单覆盖，不存在已证实字段泄漏或错误映射；大幅重写不增加本轮已批准行为，保持最小变更。
9. low / rejected：长行排版建议。无具体行为缺陷，不在验证后机械格式化生产代码，避免无效哈希变化。
10. medium / patch：运行器只要求至少1项可能漏覆盖。已固定本专项最终15执行、0跳过/错误/失败，不能残缺执行生成成功摘要。
11. medium / patch：多轮历史起始时间没有区分样本。已补不同REGISTER/REAPPLY/取消/当前时间，真实HTTP逐行精确断言，缺旧起始仍为null。

## Verification

作者最终执行：真实MySQL8.4.13/Boot/Session HTTP 11方法15执行，0失败错误跳过；116被测文件哈希一致，进程端口和环境恢复通过。前端7文件98项、构建通过。全量8个历史测试失败在精确基线副本原两文件复现，单列证据；不称全量通过。
当前状态in-review是技术交付待独立复核，不变更正式故事/sprint。未提交推送。
