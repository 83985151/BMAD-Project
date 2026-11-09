---
title: PR9 成功等待场景的数据库锁等待证据补强
type: bugfix
created: 2026-11-09
status: done
route: oneshot
---

<frozen-after-approval>

## Intent

我按C对PR9的审查意见修订成功等待测试：原线程启动信号和200ms超时不能证明等待连接已进入MySQL行锁等待。在feat/B-event-access原分支、bf89df1aaf1f1562b48bdf1b40f2ff7696f4ab87基础上，仅改测试、隔离脚本和证据说明，保留活动生产接口、V1/V2/V3及C的判断代码，不另开PR、不合并。

成功等待测试取得实际持锁和等待连接ID，通过独立只读观测连接查询performance_schema.data_lock_waits、data_locks及threads，匹配当前测试库、club_event主键记录1、本次两个连接、WAITING与GRANTED状态。只有观测到该依赖、等待Future仍未完成，才更新容量及可控时钟并提交持锁事务，之后验证等待者读到最新容量，锁后时间到达截止，由C纯判断拒绝新增。观测轮询有明确上限，超时或等待者提前结束必须失败，不能退回固定延迟推断成功。保存实际依赖行到日志和summary。

测试脚本在全新隔离实例显式启用Performance Schema，新增仅可读本次库及三张观测表的临时观测账号，随机密码只传进程环境并在结束恢复；不授予业务账号全局PROCESS或观测权限，不改原开发库。重跑12项活动MySQL、67项C纯判断、3项MVC和1项时钟；9项账号测试按本脚本既有隔离范围跳过，不记为通过。

更新C反馈处理、V4留给C且排在V3之后的编号协调、报名引用club_event.event_id并采用ON DELETE RESTRICT的B侧同意；不代C创建V4，不宣称A已确认或未推送分支已检查，不解决生命周期映射等未决规则。独立复核并按真实结果更新证据后提交、推送到原PR9，向用户交付合并后的回复文字，C再正式复核。

</frozen-after-approval>

## Implementation Notes

- 第一轮实测通过，已捕获本次记录的WAITING/GRANTED依赖。独立复核进一步收紧观测权限：默认连接Performance Schema，仅授权三张锁观测表，无业务库SELECT；增加实际拒绝读app_user的断言。等待线程在连接ID交付前异常时，CompletableFuture同步传播原始异常，避免仅报10秒超时。

## Review Triage Log

- low / patch：原只读观测账号获授整库SELECT，虽仅在全新测试实例内，仍超出锁观测所需。改为只读三张Performance Schema表，默认连接该schema，查询按已验证的测试库名参数匹配；测试验证不能读app_user。
- low / patch：工作线程若在提供CONNECTION_ID前失败，主线程只会看到超时。现捕获工作线程RuntimeException/Error并将连接ID future完成为异常，使原始原因可见；锁等待阶段仍检查工作Future是否提前结束。

- 最终MySQL8.4.13复测通过，实际等待连接53由持锁连接52阻塞；当前隔离库/club_event/PRIMARY/记录1状态WAITING/GRANTED。83项通过、9项账号专项跳过，无失败或错误。两项复核建议均已复核关闭；此done只指本次技术修订，C最终Approve仍待其本人复核。
