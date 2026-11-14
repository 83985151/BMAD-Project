---
title: C｜Story 3.1｜合法重报内部事务
status: in-progress
route: oneshot
created: 2026-11-14
---
<frozen-after-approval>
## Intent
以b468371b810d51adca5665023e19b035185a9738为基线，仅完成合法主动取消后内部重报事务，不新增HTTP、页面、学生取消、迁移或改变故事状态，不提交推送。沿用既有DecisionPolicy、同活动锁、社团共享锁后重新取时、Result.outcome判断。
</frozen-after-approval>
## Implementation Notes
复用registration-contract U4及BR05，非新业务许可。原记录保留ID，更新轮次、版本、本轮时间和候补键；round/version各Math.addExact加1是本轮内部单调计数实施选择，不定义新的HTTP协议。当前记录、REAPPLY历史、REGISTER动作下REAPPLY意图关联与队列游标同事务，旧关联保留。满额新序号排队尾；重复及旧意图继续由现有决策策略只读处理。Result.CREATED表示真实已写入，保留OUTSIDE_FIRST_SLICE枚举兼容现有调用方，不再以其拒绝合法重报。

生产文件：RegistrationWriteService、JdbcRegistrationRepository。历史审计沿V4既有字段，操作者为调用层可信学生；不套用PROMOTE新结构化字段。本内部服务仍要求上游完成真实身份授权，不新建公开入口。实际MySQL测试和故障回滚结果由专项证据记录，不将单纯代码实现标为完整Story3.1完成。

验证结束：重报14/0/0/0（V1–V9）及首次回归49/0/0/0（V1–V5）通过，证据与边界见docs/registration-reapply-internal.md。独立复核建议的真实三轮迟到REAPPLY保护已补证；未提交推送，不改故事状态。

用户后续授权：补强成功REAPPLY历史/新请求全字段与旧数据逐行不变，相关14项复测通过后提交推送；不创建PR或改变完整故事状态。冻结Intent保留为起始来源。
