<!-- bmad:context -->
<!-- Verified 2026-10-30 against fbd7eb7eda5e1f2d3d88d686a95a24c1a4c96c74. User-approved rules installed with the foundation changes; managed by bmad-project-context. -->

## 社团活动系统

社团活动报名与名额管理项目。工程入口见 frontend/package.json、backend/pom.xml，实施约定见 project-context.md。业务规则和故事在 _bmad-output/planning-artifacts/club-event-registration/；业务规则细化优先于其注明的旧待定条款。

## Policy

- 遵守 GIT_WORKFLOW.md：使用独立任务分支，个人修改不直接提交 main，按 PR 和交叉评审流程合并；明确选择提交文件，不随意 git add .。

- 沿用已确认六项业务规则；其他未决方案不得写成已发生的团队决定或测试结果。
- 按 A→B、B→C、C→A 安排代码评审；作者修复后由评审人复核，不把草稿故事标为完成。

## Where things are

- 修改活动、报名、名单、时间或权限时，读取 _bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md 与对应 stories/ 文件。
- 实施接口、迁移或测试时，读取 project-context.md，未决条款不自行变成业务决定。

## Running and verifying

- 本机全局镜像超时且仅传 -s 未解决；使用 scripts/verify.ps1 中同时指定 -gs/-s 的可审阅项目配置，不擅改机器全局 Maven 设置。
- 当前 MVC 测试模拟数据库健康结果；真实事务、队列和并发须在 MySQL 上验证，不能拿这3项基础测试当业务或NFR通过证据。

## Conventions that differ from defaults

- 活动状态仅活动模块写，报名/候补仅报名服务写；跨模块经服务在同一事务协调。
- 名额相关动作与活动取消锁同一活动记录，锁内重检状态、人数和服务器时间；关联状态和审计原子提交。
- 当前学生+活动记录唯一，历史追加保存；重试不重复占额、不重置已排队位置，再报名不恢复旧优先权。
- now≥deadline 拒绝新增及学生取消；手动关闭禁止新增和自动转正，但截止前可取消，首版不重开。
- 下架等于活动取消：当前有效/候补统一失效，保留历史及本人可见公开原因，禁止恢复参与。
- 资源权限在后端校验角色和归属；Session 写操作保留 CSRF，身份不取自请求体。
- Excel 由后端生成完整授权数据；当前页不得冒充完整名单，取消历史不得冒充当前有效参与。

<!-- /bmad:context -->
