---
title: '3.1 内部报名请求判断子任务'
type: 'feature'
created: '2026-11-07'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
context: ['F:/BMAD-Project/AGENTS.md', 'F:/BMAD-Project/project-context.md']
contract_commit: '017a7ce46052a846f8ea1acf5df1b2ed19aa52fe'
code_baseline: 'f5d2037528b2346691bedcd29da11e2db7ee091f'
scope: '仅内部判断子任务，不代表故事3.1整体状态'
---

<frozen-after-approval reason="用户已授权的内部判断及局部测试范围">

## Intent

根据 `git show 017a7ce46052a846f8ea1acf5df1b2ed19aa52fe:docs/design/registration-contract.md` 的 §3～6、EX-01～06/09/12～15 实施 C 的纯报名判断。契约只读，不复制或合并文档分支。普通不可变事实输入，业务决策输出，不实施认证、活动服务、数据库、事务、HTTP或页面，不建立规则框架。

文件限定为 `backend/src/main/java/cn/edu/club/registration/domain/` 下 RegistrationFacts.java、RegistrationDecision.java、RegistrationDecisionPolicy.java，及 `backend/src/test/java/cn/edu/club/registration/domain/RegistrationDecisionPolicyTest.java`。现有 Maven/JUnit 足够，不改 pom 或配置。

Given 已经由未来调用层完成身份/资源资格检查并在活动锁下读取同用户同活动事实，When 判断，Then：
- 首次无当前记录且正常开放，有空位输出创建有效、满额创建候补；合法重报要求新标识及当前主动取消轮次/版本，不恢复旧优先权。
- 同标识先匹配成功意图，合法同轮有效/候补返回当前结果，不重新检查已过期的创建前置版本；已转正属于有效占额。
- 未命中标识但匹配本轮创建意图/前置条件且仍有效/候补，返回当前结果，不建议任何关联或历史写入。
- 同键不同意图/条件拒绝；主动取消后旧请求、跨轮次请求、迟到首次均不得创建新轮次，输出过期。活动取消按U3输出取消和本人当前结果的失效展示，保留原主动取消，不回放旧有效状态。
- 关闭/截止仍允许合法重复只读返回，但拒绝新增。now 与 deadline 按 UTC Instant 毫秒截断比较，等于截止拒绝。
- 同键异参与活动取消/关闭/截止并存，或未匹配前置条件与关闭/截止并存，及关闭与截止同时限制新增时，输出内部待确认及命中原因集合，不选择错误优先级。待确认永不建议写入。

Given 局部输入结构损坏（缺少本轮来源、非法轮次或矛盾关联），When 构造事实，Then 明确拒绝非法调用，不伪装为已确认业务拒绝。内部枚举不作为最终公共枚举；其他生命周期和停用规则不在范围，调用方需先处理。

Given 全部测试，When 执行现有 JUnit，Then 验证上述业务分支、版本变化、当前结果替代旧回执、毫秒边界、未决组合及输入不可变。测试不启动 Spring/MySQL，无锁/事务/NFR结论。定向命令：在 backend 执行 `mvn.cmd -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml -Dtest=RegistrationDecisionPolicyTest test`（PowerShell 中将 -D 参数加引号）。不提交、不推送，不改故事或 sprint 状态。

</frozen-after-approval>

## Implementation Notes

- 路径选择：四文件小变更、无不可逆操作；未决业务优先级已由用户要求保留为内部结果，故走 oneshot。仅子任务规格跟踪，不对整个故事执行状态同步。
- 工作流缓存由标准 render_skill.py 生成；史诗上下文作为必要流程产物。Java 17 record/enum 可用于内部值对象；不依赖 A/B 类型。
- 已实现三个生产文件，输入快照不含身份/活动模块类型；关联读取范围由未来调用层保证。返回创建决策不分配轮次、版本或队列号，不替持久化确定起始/递增算法。活动取消只产生失效展示投影，不表示执行了数据库失效动作。
- 初次定向 Maven 在沙箱内因不能创建 `C:\.m2\repository` 失败；获准在沙箱外重试后生产代码编译成功，但测试文件尚在编写，Surefire 报无匹配测试（失败，非通过证据）。完成测试文件后须按原命令重新执行，真实结果另追加。
- 2026-11-07 测试文件完成后重新执行上述定向命令：BUILD SUCCESS；Tests run: 61, Failures: 0, Errors: 0, Skipped: 0。已核验编译产物晚于测试源码，Surefire XML 与文本报告均为本次结果。报告位于 `backend/target/surefire-reports/`（构建产物，未纳入 Git）。未启动 Spring、MySQL 或前端，只能证明内部决策分支。
- 独立 Blind Hunter 为本次 oneshot 唯一配置的评审层，未跳过该层。修复后由同一评审代理只读复核，确认五项修改已落实，并撤回一项无实际调用路径的结果类型建议；这不是团队 A 的正式代码评审。
- 复核补强后按同一定向命令重跑：BUILD SUCCESS；Tests run: 67, Failures: 0, Errors: 0, Skipped: 0（2026-11-07）。仅内部逻辑证据；未运行 MySQL、事务、真实登录或完整 NFR 验收。最终测试报告在上述 Surefire 目录。
- 本规格的 done 只代表本次内部判断子任务在本地完成；原故事文档及 sprint-status.yaml 未修改。用户明确禁止提交/推送，覆盖工作流默认提交步骤，本轮没有执行 Git 提交、推送或合并。

## Review Triage Log

| 发现 | 判定及证据 | 处理与复核 |
| --- | --- | --- |
| 1：占额超过容量被视为普通满额 | medium：Activity 可构造违反容量不低于占额约束的损坏快照 | patch：拒绝该非法内部调用，增加构造边界测试；评审人复核已落实 |
| 2：重报来源轮次不早于成功轮次 | medium：可构造与轮次前后关系矛盾的已保存意图并参与匹配 | patch：校验来源轮次早于成功轮次，不规定起始或 +1 步长；增加同轮/未来来源拒绝及非连续轮次可用测试；复核已落实 |
| 3：结果构造器可手工构造矛盾组合 | false：逐一核查策略返回点，创建和拒绝不携当前结果，合法重复携当前参与结果，取消输出失效投影；没有其他实际生产调用者构造该非法组合 | 不因假设未来误用扩大范围；原评审人接受反证并撤回 |
| 4：缺少无当前记录的重报测试 | medium：属于真实独立业务分支，需防把记录缺失当首次 | patch：新增正常开放过期、关闭/截止未决组合三项测试；复核已落实 |
| 5：缺少仅同键异参与活动取消的二项组合 | medium：原四原因组合不足以单独锁定该未决边界 | patch：添加精确两原因集合断言，不选错误优先级；复核已落实 |
| 6：关联 ID、轮次及请求标识校验缺少测试 | low：已有校验防止错误关联，但边界回归覆盖不足 | patch：补错误记录ID、本轮来源轮次、未来关联及错误requestId的非法调用断言；复核已落实 |
