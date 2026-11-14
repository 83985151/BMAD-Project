---
title: Story2.8 合并主线最终验收与集中收尾
type: chore
created: '2026-11-14'
status: done
route: oneshot
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

修复技能启动环境后，继续用户已授权的Story2.8集中收尾。在PR33与PR50均已合并的固定main上，以全新源码构建和独立MySQL执行一次真实管理员取消、公开隐藏、学生本人失效结果及公开原因、他人无法读取的HTTP贯通验收。复用已签认的并发和回滚材料，不重复整组测试。登记PR50正式批准，按六条故事AC整理当前证据及后续故事边界；历史执行记录不改写，未获最终增量复核前不将完整故事标done。不新增迁移或生产接口，不混入PR48实验，不使用日常数据库；准备阶段未推送；用户后续已明确授权推送并创建一个集中收尾PR，不自动合并。

</frozen-after-approval>

## Implementation Notes

- 无业务口径缺口、无不可逆生产操作；仅新增主线HTTP定向运行器、证据和最终AC映射，更新故事/清单的当前记录。
- 固定主线e2b5e22eac5a2c20a8ab02f7d404ce48c5de1e15；PR50的C正式批准为5903466335，对应8cc3f56c24745e518489c65b3ef87210052451c2。
- scripts/Test-EventCancellationMainAcceptance.ps1复用已提交在B-story28-closeout/rejected-reads/runner.ps1.txt的隔离运行器：真实Boot、V1–V9、Session/CSRF、混合报名夹具、七表前后及读取零写入；增加公开列表/搜索的目标隐藏和控制活动保留断言。不把夹具称为真实学生取消。
- docs/verification/B-story28-main-acceptance保存脱敏HTTP、SQL、原因UTF-8/HEX、源码和制品哈希、清理及逐文件索引；原归档不重写。
- docs/verification/story28-closeout-audit.md/.json登记已签认结果，保留U01/U02分支范围及跨社团名单后续故事边界；故事卡和sprint当前状态由正式最终评审决定。

- 独立审查初轮10项均为medium并已修复；新增末次CIM异常归档边界亦修复。补强后同一批次最终eb8afb71f637通过195条内部断言，0失败；不累计初轮与诊断复测。运行器强制生产输入匹配固定基线，输出执行时状态。
- 新增scripts/Export-EventCancellationMainEvidence.ps1提供可审阅的脱敏/打包及manifest步骤，原始私密运行目录不改写。安全前置失败路径已核验会生成failure.json且无success摘要，清理阶段错误按stage/errorType保留。

## Review Triage Log

11项均判medium并修复，无延期：固定基线绑定、死Session分支、搜索total、详情字段、本人时间、活动审计、失败摘要、分阶段清理诊断、可重现脱敏打包、执行时状态，以及最终残留异常归档。逐项依据见docs/verification/B-story28-main-acceptance/internal-review.md；独立静态最终复核未发现新增阻断。done仅指本次验收/收尾材料工作项，C已在PR51确认完整Story2.8具备done条件，现统一同步done；状态增量待正式批准合并，不自动合并。完成依据：https://github.com/83985151/BMAD-Project/pull/51#issuecomment-6878474688。
