# 登录契约与失败恢复最终交付

作者验证：完整前端27文件、336次测试执行通过，0失败；生产构建通过。定向结果见 targeted-final.txt；计数为测试执行次数，不是断言数。

登录POST成功后由同Session GET /api/auth/me建立身份；POST不依赖X-Auth-Context。当前登录失败清理身份、账号数据及CSRF，恢复busy并提示错误。清理自身造成的代际变化与被新登录取代分别处理；过期响应不得修改新身份、提示或busy。保持启动、403代际保护与精确allowlist。

被测基线及工作树源码SHA256、最终原始输出SHA256见 delivery-manifest.json。被测工作树尚未提交时以源码哈希绑定，不能将基线HEAD冒充修复提交。

历史真实HTTP证据复用：../C-login-contract-20261119/http/summary.json 和 maven-output.txt，仅证明登录POST无上下文header、同Session GET me提供上下文的真实后端契约；本次前端失败恢复未改变HTTP契约或后端，未重跑HTTP。baseline-real-contract-failure.txt保留原始失败。

独立复核：用户已确认通过；本记录不扩大为故事验收。D真实双标签复验、StudentEventBrowser真实浏览器时序均NOT_RUN。未修改故事状态。

## 2026-11-20 PARTIAL增量

[Session恢复交付及独立复核整理](../C-login-session-recovery-20261120/report.md)：ADMIN401限定阻断闭合；本标签失败收尾通过，跨标签协议风险未闭合，不能据此合并或宣称完整修复。内含A/B待协调事项和仓库证据入口。
