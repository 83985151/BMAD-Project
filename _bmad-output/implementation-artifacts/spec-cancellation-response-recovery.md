---
title: '取消提交后响应丢失的真实浏览器定向补证'
type: 'chore'
created: '2026-11-14'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
---

<frozen-after-approval>

## Intent

为B补齐U01真实链路的缺口：独立MySQL和真实Boot/C生产适配器，浏览器通过真实登录及CSRF提交取消，测试层在服务器200且独立读取确认已提交后丢弃响应。验证页面显示未知结果、不自动重放、保留恢复标记，刷新后显式读取权威结果及原原因，人工确认后清理标记；数据库实际失效和审计只提交一次。

仅新增测试执行器、浏览器测试和脱敏证据。不修改生产代码、迁移、PR46或旧证据；不声称U02、本人查询或完整Story2.8完成。测试数据仅在随机端口新隔离库，认证秘密仅经子进程标准输入传递，不写公开证据。该任务本地实现、复测、独立评审和提交，不自动推送。

</frozen-after-approval>

## Implementation Notes

- 无未决业务选择，无不可逆变更；使用已获准的A规则，测试层故障不提供生产入口。
- scripts/Test-EventCancellationBrowser.ps1：复用既有本地生产HTTP执行器的全新源码构建、隔离数据库、真实账号初始化和进程/环境清理方式，保留混合报名夹具及逐条数据库断言，仅运行U01。
- scripts/verification/event-cancellation-response-recovery.cjs：启动实际Vite/App，使用本机Playwright与Edge，转发真实请求后丢弃响应；直接UTF-8写结果，截图不含秘密。
- 本地已有Playwright模块路径作为参数传入，不下载新依赖；源码、脚本及配置前后哈希固定。生产代码基线与本次测试增量分别记录。
- 独立任务分支codex/b-story28-response-recovery以main 889d2a3106130657631090c0d4d5689ea9c6921c起步，PR46保持独立。

## Verification

- 最终隔离轮次f9e5044f4e24，2026-11-14：U01已提交后响应丢失分支PASS，18浏览器断言、55准备/数据库/清理断言。不是73个验收用例，调试轮次不累加。
- 固定中文emoji原文在浏览器输入、真实响应、数据库历史及页面中一致；直接UTF-8证据无替换字符。源码前后SHA一致，实例停止、环境恢复、独立进程残留0。
- 仅任务切片完成；正式C复核PENDING_C；U01等待超时未确定分支、U02、本人查询及完整Story2.8未完成。

## Review Triage Log

- medium / patch / fixed：刷新后及读取后缺少marker中间断言，可能提前清理仍通过；已补两阶段检查。
- medium / patch / fixed：不能区分自动与显式详情读取；已计数刷新前后GET，捕获显式点击触发的真实响应。
- medium / patch / fixed：复用初始化器覆盖日常backend/target JAR；已改为直接初始化隔离JAR，不再覆盖。
- medium / patch / fixed：浏览器关闭挂起时只有Node退出而子进程可能残留；已设置Node硬期限，父finally按独立profile及创建时间回收浏览器树并验证残留。
- medium / patch / fixed（自检）：通用子进程编码使中文损失后仍可能自比较通过；本执行器固定UTF-8输入输出，SQL显式utf8mb4，双方增加与固定中文emoji原文比较。修复后全链路重跑通过，前轮结果不归档为PASS。
- 独立复核确认上述源码修复，无新增实质问题，无延期项；不替代C正式签认。
