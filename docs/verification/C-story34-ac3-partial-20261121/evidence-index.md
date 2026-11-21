# 证据索引

## 原始输出 → 断言

以下路径均相对本包，可在未来固定归档提交中直接访问；当前尚未提交，不虚构归档commit URL。

| 路径（historical-package/下） | 来源 / 用途 |
|---|---|
| author-ac3/EXPAND.json | 首轮EXPAND：before/after八表、HTTP响应、同活动锁观察、原PASS |
| author-ac3/SHRINK.json | 首轮SHRINK：原FAIL、200/400/201、前后快照与锁 |
| author-ac3/first-run-preserved/ac3-run.txt | 首轮runId、数据库名、Maven原输出、2执行1断言失败 |
| author-ac3/first-run-preserved/surefire-reports/cn.edu.club.registration.Story34Ac3HttpMySqlTest.txt | 首轮断言失败位置及堆栈 |
| author-ac3/first-run-preserved/Story34Ac3HttpMySqlTest.java | 首轮真实HTTP/夹具/并发/原断言；SHA见manifest及binding说明 |
| author-ac3/first-run-preserved/Test-Story34Ac3.ps1 | 首轮隔离运行脚本，保存两场景选择；仅归档，不执行 |
| author-ac3/shrink-59c59847b4e4/SHRINK.json | 后轮SHRINK：before/capacityLockedBefore/after、HTTP、锁与限定PASS |
| author-ac3/shrink-59c59847b4e4/shrink-rerun.txt | 后轮仅1次/0失败错误跳过的原输出 |
| author-ac3/shrink-59c59847b4e4/runtime-summary.json | 后轮源码/配置哈希、suite/执行数及清理结果；scope旧文字不覆盖实际suite |
| author-ac3/shrink-59c59847b4e4/Story34Ac3HttpMySqlTest.java | 修正断言、super.read预取锁包装、400下限与八表不变断言 |
| author-ac3/shrink-59c59847b4e4/Test-Story34Ac3.ps1 | 后轮执行数由2改1的保存脚本，未执行EXPAND |
| author-ac3/source-hashes.json | 首轮保存108项清单；不是首轮完整同期运行树证明 |
| author-ac3/cleanup.json | 首轮失败后辅助清理记录，不是成功运行摘要或独立实测 |
| binding.json | 111已跟踪文件Git blob/CRLF绑定与未提交测试说明 |
| provenance.json / manifest.json | 旧脱敏源字节/归档字节映射及20条清单（不含manifest自身） |
| historical-pr63/summary.json | PR63作者HTTP历史引用，11方法/15执行 |
| historical-pr63/independent-http-summary.json | PR63历史独立HTTP，11方法/15执行，不与作者累加 |
| historical-pr63/independent-review-result.json | PR63历史技术独立结论，不是AC3新实测 |
| historical-pr63/story35-manager-roster-local-results.md | PR63名单交付范围和旧前端基线8失败边界 |

historical-review-20261117.md 是原包之外的历史静态复核；与本次self-check.md的作者自查严格区分。delivery-provenance.json绑定22份原材料到本包的字节；SHA256SUMS.txt绑定新增摘要及所有交付内容。

## 固定仓库来源（不依赖私人目录）

- [正式Story3.4及AC3/责任](https://github.com/83985151/BMAD-Project/blob/24757f6b55213d379eac2460d62c9d9b41501a54/_bmad-output/planning-artifacts/club-event-registration/stories/3-4-capacity-waitlist-integration.md)
- [正式已确认规则](https://github.com/83985151/BMAD-Project/blob/24757f6b55213d379eac2460d62c9d9b41501a54/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md)
- [AC3声明基线树](https://github.com/83985151/BMAD-Project/tree/233950940ee256a81f2403b944d4f84a17072241)；[基线容量入口](https://github.com/83985151/BMAD-Project/blob/233950940ee256a81f2403b944d4f84a17072241/backend/src/main/java/cn/edu/club/event/EventCapacityService.java)。完整逐文件绑定路径见binding.json，未提交测试不伪造仓库链接。
- [PR63固定交付记录](https://github.com/83985151/BMAD-Project/blob/063eac43349ee415a4b9cffce7905277ab70211a/docs/story35-manager-roster-local-results.md)
- [PR63作者HTTP](https://github.com/83985151/BMAD-Project/blob/063eac43349ee415a4b9cffce7905277ab70211a/docs/verification/C-story35-manager-roster-http/summary.json)
- [PR63历史独立HTTP](https://github.com/83985151/BMAD-Project/blob/063eac43349ee415a4b9cffce7905277ab70211a/docs/verification/C-story35-manager-roster/independent-http-summary.json)
- [PR63历史独立结论](https://github.com/83985151/BMAD-Project/blob/063eac43349ee415a4b9cffce7905277ab70211a/docs/verification/C-story35-manager-roster/independent-review-result.json)
- [PR65取消导出技术专项](https://github.com/83985151/BMAD-Project/tree/689124fc934696112d4a22fed18b6682e31b1d60/docs/verification/C-story36-export-http)；该切片替代旧“等待3.6”，不关闭整AC6。
- [Q14固定真人批次摘要](https://github.com/83985151/BMAD-Project/blob/bf6576ed70d83dec2725596a410d65955a4e3fd0/docs/verification/C-story32-q14-formal-20261121/README.md)；[PR75实际合并24757f6](https://github.com/83985151/BMAD-Project/commit/24757f6b55213d379eac2460d62c9d9b41501a54)。只作最新边界引用，不纳入AC3执行数。

新共享包未提交，故现阶段仅提供本包相对链接；将来提交后应返回实际固定SHA的README链接，不用浮动分支冒充固定提交。本次未提交。
