# C｜Story 3.1｜合法重报内部事务接入

基线b468371b810d51adca5665023e19b035185a9738；分支feat/C-registration-reapply。依据已确认BR05、报名契约U4、既有决策策略及V4结构；未发现独立重报契约文件，不虚构其存在。

合法CANCELLED前置条件及新requestId经活动锁内比对，社团启用检查及额外等锁后重取服务器时间。原registration_id保持，round与version各加1（溢出整体回滚），本轮registered_at更新；满额通过既有高水位分配全新wait_seq，不恢复旧优先权。追加一条REAPPLY历史，并在REGISTER动作命名空间保存REAPPLY创建意图和原取消前置轮次/版本；旧成功关联及历史不删改。

合法同轮重复继续只读返回；旧首次/跨轮次/同键异参由现有策略拒绝或提示刷新，不自动转成新报名。调用方仍必须先检查Result.outcome，不仅看decision.kind。未混入PR33 HTTP代码；客户端参数/错误包络/页面恢复仍按后续公共协议实施，不由内部方法决定。

未新增迁移、学生取消或递补接口。3.3真实取消→重报及PR33统一HTTP/页面链路仍待后续；不将完整Story3.1标完成。测试结果仅按实际专项日志填写；本地保留，不提交推送。

## 实际本地验证（2026-11-14）

- 重报专项RegistrationReapplyMySqlTest：14项，0失败/错误/跳过，BUILD SUCCESS；全新隔离MySQL8.4.13实际应用V1–V9。包括有空位有效/满额新队尾、关闭/截止/停用/活动取消拒绝、同键异参、同/异requestId双连接竞争、三轮真实关联保留与旧REAPPLY迟到保护，以及queue/current/history/request各阶段异常回滚。非零游标77回滚恢复后下一合法重报取得78。
- 原首次及社团接入回归RegistrationWriteMySqlTest：49项，0失败/错误/跳过，BUILD SUCCESS；该历史套件实际迁移至V5，V6–V9仅校验，不能称其已执行V1–V9。旧“重报不实施”断言按新增能力改为成功，首次路径仍回归通过。
- 两轮为不同套件，不与早前诊断复测累计；每份摘要28项源码/配置/迁移运行前后哈希一致，实例停止、环境恢复及清理检查均通过，未触碰日常库。原始目录与早期诊断保留.local，不上传凭据。

证据：[重报日志](verification/C-registration-reapply/maven-output.txt)、[重报摘要](verification/C-registration-reapply/summary.json)、[首次回归日志](verification/C-registration-reapply-first-regression/maven-output.txt)、[首次回归摘要](verification/C-registration-reapply-first-regression/summary.json)。独立复核未发现明确实现阻断，提出的多轮REAPPLY迟到证据缺口已补入最终14项。非HTTP、非CI、非真实学生取消链路验收。

本轮沿用已有报名契约和内部类型，round/version各加1为本次内部单调计数实现选择，不把它扩写为新HTTP字段协议。未找到另一个已提交的专门重报内部契约，不虚构来源；未新增字段、共享端口或迁移。后续HTTP/页面契约及3.3真实取消→重报集成仍需独立推进，不构成本内部切片循环依赖。

提交前独立复核增量：成功有效及满额候补共用逐字段断言，核对REAPPLY历史、完整新请求关联（request_id按HEX）、旧历史和旧请求逐行不变。2026-11-14T16:43:03+08:00仅重跑重报14项，0失败/错误/跳过，实例7673dfe254ea，哈希及清理检查通过；49项仍为上轮回归记录，本轮未重跑。用户已授权提交推送本切片，先前仅本地描述为历史阶段限制；HTTP、页面及真实取消链路边界不变。
