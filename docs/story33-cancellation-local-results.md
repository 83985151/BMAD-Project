# Story3.3 学生取消与递补：本地技术交付

状态：实现、作者技术验证及独立技术复核完成，无技术交付阻断；待 A 正式评审。本轮获授权集中提交推送，不创建 PR 或发布消息。未修改故事或 sprint 状态，不代表完整故事验收通过。

## 基线与决定来源

工作区 F:/BMAD-C-registration-reapply，分支 codex/C-story33-cancel-and-promote。HEAD 与获取的 origin/main：db0716aca42cd79e79b03adc5c5ce53667008610。证据针对此基线上的未提交工作树，非 CI。
[S33-D3固定方案](https://github.com/83985151/BMAD-Project/blob/bd6a7248fecfe1a7b96b61e235b0004f1b1237f6/docs/design/student-registration-cancellation-draft.md)；
[A最终批准与接线/恢复要求](https://github.com/83985151/BMAD-Project/pull/60#issuecomment-6908780180)；
[B同版确认](https://github.com/83985151/BMAD-Project/pull/60#issuecomment-6910858555)；
[B原反馈及V10分配](https://github.com/83985151/BMAD-Project/pull/60#issuecomment-6907958210)。
C集中实现和测试，A正式评审；B仅迁移协调及实际接口依赖，不安排额外代码评审。方案分支与PR60不混入实现。Q-13、D2、ID-D1复用已确认机制；Q-14暂停NOT_RUN。

## 实现与约束

V10仅新增registration_cancellation_request成功receipt表；本人+requestId、报名+round、history分别唯一，必要结果字段NOT NULL，规范化原因允许NULL。组合身份外键、历史外键与应用同事务/读取完整性检查共同保证归属、动作、状态、轮次、版本、时间及原因一致。V1–V9无修改，不升级日常数据库。

服务先以只读RR查receipt；未命中进入RC，取得活动锁后二查receipt，优先于生命周期、截止及轮次版本拒绝。仍不存在才新取消。相关当前记录按主键稳定顺序锁定，等锁后重新取服务器时间；原记录version+1，恰追加一条STUDENT_CANCEL，保留ID、round、wait_seq、REGISTER关联及既有历史。

有效/已转正取消仅在开放且截止前至多递补一个FIFO首位；候补取消、手动关闭不递补；社团停用不阻止退出。递补使用SYSTEM、真实学生触发者、STUDENT_CANCEL来源。容量路径保留负责人门禁、批量及CAPACITY_INCREASE语义；队列高水位不推进或重置。

RC完成释放锁后才启动独立只读RR确认；入口Propagation.NEVER拒绝已有事务，避免普通嵌套沿用RC或挂起持锁外层后等待自身锁。原requestResult与最新current分开；同键异参冲突、同参确认零业务写入。取消后重报、活动随后取消或截止后确认，均不执行新取消。receipt损坏不退化为新写入。

取消POST使用真实STUDENT、Session/CSRF、严格JSON及既定业务码，纳入AuthContextFilter、内部响应元数据及no-store，控制器前认证/CSRF/媒体类型失败同样不缓存。响应标记绑定处理请求时捕获的Principal，不在发送时重读共享Session。

页面接入活动详情及我的报名详情：明确确认、原因、未知结果、原请求恢复及明确放弃。前/响应/后核对身份、上下文及代际；在途换号、ABA、同账号重登不能展示错归属结果。意图按原userId/eventId隔离，仅保存原体及UNCONFIRMED不可执行状态，不保存认证标记、Session或CSRF。拒绝展示不代表取消未发生，不自动换ID或重放；只允许原账号重新认证并明确确认恢复，确认receipt或明确放弃才清理。

## 作者执行结果

各类计数分开，不能累计为新增验收用例数，断言数不等于用例数。

| 验证 | 实际结果 | 证据 |
| --- | --- | --- |
| 隔离MySQL8.4.13、V1–V10、真实Boot/Session/CSRF HTTP | 17方法、34次执行，0失败/错误/跳过 | [日志](verification/C-student-cancellation-http/maven-output.txt)、[摘要/哈希/清理](verification/C-student-cancellation-http/summary.json) |
| 两次独立生产Boot JAR进程启动、receipt重启确认 | 1方法、1次执行，0失败/错误/跳过 | [日志](verification/C-student-cancellation-restart/maven-output.txt)、[摘要](verification/C-student-cancellation-restart/summary.json)、[重启证明](verification/C-student-cancellation-restart/restart-proof.txt)、[补充清理](verification/C-student-cancellation-restart/restart-cleanup-proof.json) |
| 5文件定向Vitest/jsdom | 66/66通过 | [输出](verification/C-story33-cancellation/frontend-tests.txt) |
| Vite生产构建 | 通过 | [输出](verification/C-story33-cancellation/frontend-build.txt) |

主专项覆盖三状态、FIFO、关闭、停用、截止、真实取消→重报、跨轮旧receipt、严格输入/身份/CSRF及no-store。通过performance_schema.data_lock_waits观察真实活动锁等待；覆盖与新增/重报/容量/活动取消的竞争，另补活动取消先及新增先的反向顺序，不声称穷举所有排列。

同键竞争使两请求初查都未命中，前者receipt写入后暂停、后者真实等锁；前者提交后推进测试时钟至截止，后者同参仍确认、异参仍MISMATCH，八表不重复写。时间用受控BusinessTime，数据库锁和连接真实。

故障注入覆盖当前记录、取消历史、receipt、递补以及首次投影后失败，核对八表整体回滚。真实容量HTTP扩容批量转正两人，审计来源与关联/队列不变。确认事务核对RC结束、实际RR/read-only及同连接快照。真实重启中首Boot退出后第二Boot确认相同requestResult，八表零变化，认证标记更新。

真实HTTP本人列表/详情历史及公开活动详情联动：有候补取消人数保持；无候补人数下降、剩余增加；真实重报round2及人数回升，包含STUDENT_CANCEL/PROMOTE/REAPPLY历史。组件另验证StudentRegistration.changed触发详情人数刷新，为模拟组件响应，不冒充浏览器HTTP。

Principal测试先捕获处理身份，再执行换号/同账号重登/ABA，核对响应标记与该次实际Principal一致；组件拒绝不匹配显示。响应丢失以丢弃已完成响应后恢复验证，非实际断网。普通网络失败保留意图，不自动重放。跨标签行为由Session HTTP及组件模拟覆盖，非真实浏览器完整E2E。

## AC映射及剩余边界

| AC | 本轮技术证据 | 剩余 |
| --- | --- | --- |
| 1 | 无候补取消、人数下降/剩余增加、关闭不重开、历史 | 真实浏览器人工联合验收未执行 |
| 2 | FIFO仅首位、二候补、队列序号/版本/历史/审计 | 不将断言数当用例数 |
| 3 | 候补取消不占额、动态位置、队列高水位 | 不另造Q-13规则 |
| 4 | 真实Session本人、截止边界、等锁跨截止、活动取消竞争 | 受控时间非自然等待 |
| 5 | 同键同/异参、跨活动/轮、旧请求、真实锁竞争 | 非穷举全部方向 |
| 6 | 当前/历史/receipt/递补/首次投影失败八表回滚 | 无日常库改动 |
| 7 | 真实取消→重报有空位/满额队尾、轮次版本/关联/历史与重复保护 | 非真人流程计时 |
| 8 | 关闭不递补、不允许新增、本人及详情刷新、重复零写入 | 负责人名单刷新子项BLOCKED，待名单能力联合验收，不扩展名单 |

## 清理、哈希和过程

各专项全新隔离实例应用V1–V10，不禁用外键。SQL TRIGGER故障注入仅隔离库，隔离实例skip-log-bin避免要求全局SUPER；不改机器或日常库设置。Maven沿用项目-gs/-s。摘要记录隔离端口关闭、精确配置进程残留0、环境恢复；重启证明两个Java进程与Boot端口均无残留。

[最终源码/测试/配置哈希及变更清单](verification/C-story33-cancellation/source-hashes.json)固定工作树；后端两摘要各枚举被测112文件。哈希不包含本文自身，避免自引用；前端.log按原字节复制为可交付.txt。

初次开发运行曾因未显式指定PathVariable名而500，及隔离binlog下TRIGGER权限不足；已分别修正参数名与隔离实例配置，最终通过见上表。中间运行仅留本地，不累计数量，不作为独立复核。

S32-P1未跟踪材料、方案分支、其他工作区及PR33 stash保留，不纳入本任务。上述原始执行为作者验证；本次独立复核已通过，无技术交付阻断，见[独立摘要](verification/C-story33-cancellation/independent-summary.md)。独立HTTP/MySQL为17方法34次执行，组件3文件45项通过；开发重启确认、66项及构建本次未独立重跑。独立测试/Maven通过，但运行器在无Git元数据副本的基线归档退出，整体不得称通过；清理另核实进程残留0及MySQL端口关闭。后续交A正式评审。Q-14材料保留暂停NOT_RUN，不标Story3.2/3.3 done。本轮仅获授权提交推送原实现分支，不创建PR、评论、Approve或合并。
