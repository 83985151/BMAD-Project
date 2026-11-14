---
title: 'C｜Story 3.1｜首次报名HTTP入口及本人结果查询'
type: 'feature'
created: '2026-11-11'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
---
<frozen-after-approval>
## Intent
以4580ebcef28ec655d534eda98238d80dc22339b7为基线，已确认包含最终契约e6eac5c。用户已批准实施docs/design/registration-http-first-draft.md的首次POST及本人GET切片。身份使用真实AccessAuthorizer.requireRole(STUDENT)返回的CurrentUser；Session与CSRF沿用。POST严格完整JSON解析，空/缺/未知/重复键、多个顶层值、尾随垃圾、类型及前置条件错误400且无写入。只有ABSENT首次，无重报。
复用RegistrationWriteService及真实活动锁/ClubService，按Result.outcome显式公开映射；写入与首次结果及当前候补位置投影在同一READ_COMMITTED外层事务/活动锁内，投影失败整体回滚、提交后响应。GET仅当前学生与活动单语句快照，无记录200/null且不泄露活动存在性，不检查新增资格、不写入。公开字段、错误码、no-store、取消投影及恢复遵从最终契约；候补位置只统计当前WAITLISTED，不暴露排序键。响应丢失用本人GET及原身份/活动/原requestId原请求重试，不保证响应必达；账号切换不自动提交，客户端确认保护不在无页面本切片实现。
使用全新隔离MySQL及最新V1–V7真实Session/CSRF HTTP验证，复用49项内部事务测试而不复制复杂故障矩阵，新增必要接线/严格解析/隔离/恢复/首次投影回滚。保存源码哈希、原始无秘密日志、实际结果及实例/环境清理记录。不改既有迁移，不扩展页面/重报/取消/递补，不将Story3.1或完整NFR标完成。不提交推送；后续提交/PR标题为本文件title。
</frozen-after-approval>
## Implementation Notes
采用窄适配oneshot：契约已合并且用户明确授权，无意图缺口，无不可逆变更；沿用现有事务/安全模块，仅新增HTTP解析和映射、外层编排及只读投影。计划生产文件集中registration/http的输入、控制器、错误处理及no-store过滤器，application的HTTP编排/公开读DTO，persistence的单语句读投影；测试独立RegistrationHttpMySqlTest与隔离脚本，接入说明及证据。输入先完全校验再事务，GET单语句保证READ_COMMITTED下同次快照。控制器在外层代理返回后发送；公开DTO在事务中构造完成。仅本切片规格跟踪，不同步完整故事完成状态。


已完成7个生产适配类、真实HTTP集成专项及独立隔离脚本，README和接入说明已补充。原内部写服务、活动/社团服务、安全配置及既有迁移均未改动。Epic3上下文按流程刷新；此处done仅为本HTTP切片本地实施/验证结束，不修改Story3.1或冲刺完成状态。原49项内部测试保留，未重新复制其复杂故障矩阵。

本地隔离MySQL8.4.13最终2d137be21bce实例，实际从空库迁移V1–V7，真实Spring随机HTTP端口54162、数据库学生Principal/Session/CSRF，42项通过、0失败/错误/跳过、BUILD SUCCESS、脚本退出0。74个源码/配置/迁移运行前后哈希一致；实例停止、进程环境恢复、清理检查均true，未操作既有开发库。证据在docs/verification/C-registration-http-first，说明在docs/registration-http-first-integration.md，结果为本地验证非CI。

首轮e9ab8a68502b为42项中37失败、1错误，修正显式PathVariable参数名及415局部错误包络后7d5c81dcb852轮次42项通过；独立复核补安全诊断后在最终实例复测42项通过。失败诊断及中间证据保留.local隔离目录。独立blind-hunter回看确认诊断问题已解决，无剩余阻塞，不替代A正式评审。按用户指令未暂存、提交、推送；后续提交/PR标题使用本文件title。

## Review Triage Log
| 独立复核项 | 判定与处置 |
| --- | --- |
| 500异常缺少服务端诊断 | medium，patch：固定公开500包络不变，增加随机diagnosticId、最多4层异常类型和代码栈，过滤message/SQL参数/原requestId/请求体；未知生命周期亦记录。复核人回看通过，最终42项复测通过 |
| byte[]完整缓冲但无本端点体积上限 | low，拒绝本轮扩展：为已登录恶意大体积请求的部署建议，当前契约未定阈值；增加应用/代理配置或新拒绝码会改变合法文档协议，不属于本轮核心接线必要改动。不追加极限测试，在接入说明记录边界 |
