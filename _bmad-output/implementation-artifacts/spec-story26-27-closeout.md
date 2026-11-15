---
title: 'Story2.6/2.7 主线贯通与集中收尾'
type: 'chore'
created: '2026-11-14'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
context: []
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

在当前已合并主线上，集中补齐容量调整、FIFO、学生详情与手动关闭的真实登录 HTTP/MySQL 贯通证据，复用已签认的并发及回滚证据。修正过期当前说明并提交一个联合收尾 PR 供 C 评审，避免拆分重复核对。不改 V1–V9，不扩大到学生主动取消及后续故事，不自动合并或提前宣称完整故事完成。

</frozen-after-approval>

## Implementation Notes

- 无意图缺口；仅独立测试实例写入及可撤销的脚本、证据、文档变更。固定主线 f71beeed881e59abfd43eed4a1422f8adb606a16，分支 codex/b-story26-27-closeout。
- 复用 Test-EventCancellationMainAcceptance.ps1 的全新构建、UTF-8 SQL、Session/CSRF、七表原值比较、独立进程与环境清理；新脚本单独维护，不改旧历史运行。
- EventCapacityService/RegistrationCapacityService 已真实接入，EventRegistrationClosureService 已合并；无需重写生产代码。既有 PR34/35/40/46/50 审核与锁/回滚材料复用。
- 当前 RegistrationInput 仅接受 FIRST/ABSENT；重报没有 HTTP 输入。本轮验证真实 FIRST 关闭拒绝及合法同轮重试，重报拒绝复用已签认内部策略证据，绝不声称已执行重报 HTTP。
- 故事及 sprint 收尾送审前保持 in-progress；最终 done 需要 C 的集中签认。
- 首轮 bfe680fe67ac 为116条内部断言通过；独立盲审后补强并定向复跑同一批，不累计为额外用例。
- 复核原关闭专项发现：学生取消侧仅有规则和共享活动快照，不存在独立取消资格执行服务。本批 AC2 对该分支明确未实现/未验证，不将关闭标志保留伪装成取消资格判断通过；未来3.3不提前完成。
- 最终 eb1b2a779bb0：120条内部断言全部通过，独立 JVM/MySQL 已退出、残留0、环境精确恢复。只计同一批次，不累计首轮116条。
- 导出器3项负向核验通过：空断言、原始文件被改、哈希匹配但JSON损坏均拒绝，已发布包全文件字节保持不变。定向导出包使用 -text 属性并核对 Git 暂存字节，避免换行规范化破坏哈希。
- 初次提交28cd490时，本 spec 的 done 仅表示集中证据/文档工作完成；当时2.6/2.7均为in-progress。未修改产品源码或旧迁移，无延后评审发现。

## Review Triage Log

- medium / patch：原夹具 ID 与 wait_seq 同序，无法排除按 ID 误排序；改为序号9的 ID 大于序号40并断言逆序。
- medium / patch：原当前行投影漏 user_id/event_id且未核对精确集合；现覆盖全部列并核对行数和 ID 集合。
- medium / patch：原对照活动投影漏容量/关闭标记；现单独比较对照完整行。
- medium / patch：原新增历史仅检查时间非空；现检查数据库 UTC 操作开始/结束区间及截止上限并导出时间证明。
- low / patch：既存非初始轮次历史属于压力夹具而非完整生命周期，README明确区分，完整历史只指新增历史字段和既存行保留。
- medium / patch：原导出没有执行时证据文件哈希；现成功收尾记录原始文件 SHA256/字节数，导出逐一验证。
- medium / patch：原导出逐步覆盖会留下混合包；现暂存全部解析/脱敏成功后再切换目录，切换失败恢复旧目录，旧包保留在.local。
- medium / patch：原目录自动遍历会吸收旧文件；现生成材料与维护的 README/评审来源分别使用显式白名单并标注类型。
- medium / patch：原空断言数组可通过导出门禁；现验证单一预期验收批次、非空/类型/唯一名称/必需断言集合。
- low / patch：原身份文件只含学生，审计负责人无法从共享包核对；现增加真实 admin/manager 登录身份映射，不共享认证凭据。

## 2026-11-15：PR52 评审反馈同步

C 已接受28cd490证据并确认2.6具备done条件；本次单独同步2.6为done，2.7保留in-progress及AC2本人取消资格判断实现/证据缺口。仅修正文档和索引，不改生产代码、运行器、导出器或旧迁移，不重跑业务测试。原始summary/results及历史评审记录不改写；当前结论与原评审链接另记docs/verification/story26-27-closeout-status.json。状态增量仍待C核对，不自动合并。
