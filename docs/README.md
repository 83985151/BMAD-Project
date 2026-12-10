# 文档索引与上传范围

维护人：谭园园（角色B）  
更新日期：2026-11-25

## 平时从哪里看

| 我需要做什么 | 打开哪里 |
| --- | --- |
| 启动项目、了解目录 | [根README](../README.md) |
| 阅读技术版本和实现约束 | [project-context.md](../project-context.md) |
| A决策日志、C复盘及A录屏需要B提供的事实 | [B技术收尾交接包](handoff/B-technical-closeout-20261125/README.md)（非新测试、非整项目签收） |
| 阅读A的需求/架构、B的史诗/故事与冲刺安排 | [规划目录](../_bmad-output/planning-artifacts/club-event-registration/) |
| 更新实际开发进度 | [sprint-status.yaml](../_bmad-output/implementation-artifacts/sprint-status.yaml) |
| 确认社团管理开工条件 | [社团管理对接约定](design/club-management-contract.md)（Q-11 已确认，实施与验证另行跟踪） |
| 查看B对A的审阅意见 | [B-review-A-documents.md](reviews/B-review-A-documents.md) |
| 查看B如何处理C的意见 | [B-response-to-C-review.md](reviews/B-response-to-C-review.md) |
| 复现基础工程联调 | [database-integration-report.md](database-integration-report.md)与[verification/](verification/) |

## 本目录的分工

```text
docs/
├─ README.md                         本索引
├─ design/                          跨模块对接契约与待确认草案
├─ reviews/                          审查意见和处理记录
├─ verification/                     已执行检查的脱敏原始摘要
├─ database-integration-report.md     当前基础工程联调说明
├─ technology-sources.md              工程选型参考资料
└─ archive/                          已过时的准备/接入过程记录
```

课程规划文档统一在_bmad-output，不在docs中复制第二套。代码在frontend/backend；本机数据库和日志在.local。目录按用途分组，不把源码、工具安装文件和课程文档混为同一类材料。

## 哪些是必需，哪些只是辅助

| 类别 | 内容 | 上传与保留建议 |
| --- | --- | --- |
| 课程明确要求的现阶段核心产物 | 产品简报、PRD、架构、epics及stories、project-context、sprint-status、README | 需要维护并提交；不是写好文件就完成全部课程要求 |
| 当前规划依赖的配套材料 | 已确认规则、分工、sprint-plan、epics-validation、implementation-readiness | 并非每份都被课程单独点名，但现有故事/跟踪依赖它们；保留并集中在规划目录，不直接删断引用 |
| 审查与测试证据 | reviews/、verification/、当前联调报告 | 用于追踪意见和真实检查，建议保留；审阅文件不要求每次都新建一份，可更新处理记录 |
| 源码和可复现配置 | frontend/backend源码与测试、manifest、package-lock、迁移、初始化示例、脚本、项目Maven配置 | 运行与协作所需，需要上传；锁文件不是缓存，示例不得改为真实口令上传 |
| BMAD工具 | _bmad/和.agents/ | 仓库原有配置/技能，按现有约定保留；不是课程要求逐份撰写的报告，日常无需逐个阅读 |
| 可选过程材料 | archive/中的旧准备/接入报告、technology-sources、mysql下载校验和sprint生成工具摘要 | 不是课程明确要求的独立交付件；当前保留为参考，团队精简时可移出Git，但必须先处理引用，不能同时保留指向不存在文件的链接 |

最终源码、NFR 证据、决策日志、实验 A、复盘和录屏均可从根目录 [课程交付与评阅入口](../README.md#课程交付与评阅入口) 查阅。各轮验证按原报告注明的版本及范围使用。

## 本机文件不用上传

- `.local/`：实际数据库、加密凭据、运行配置、PID和日志。
- `frontend/node_modules/`、`frontend/dist/`、`backend/target/`：依赖及构建输出。
- 真实`.env`、个人密钥、缓存、临时文件、普通运行日志。
- MySQL安装包和个人ZIP审阅副本放在项目外，不上传到源码仓库。

这些运行目录已由现有.gitignore覆盖；文件资源管理器能看见不等于Git会上传。需要保存的脱敏测试证据另放verification/。`.git/`是本机Git元数据，不作为普通项目文件提交。

## 历史归档

- [preparation-report.md](archive/preparation-report.md)：2026-10-29准备记录，含当时尚未安装或接入的旧状态。
- [integration-report.md](archive/integration-report.md)：2026-10-30基础工程接入记录；当前数据库结果见联调报告，当前开发进度见冲刺状态与Git/PR记录。
- [technology-sources.md](technology-sources.md)：按需查阅的技术参考。

我已将两份旧报告移入archive并修正引用。归档只减少当前目录的干扰，不删除过程证据，也不改变任何需求或故事状态。提交前在GitHub Desktop逐项核对Changes，不随意git add .；纯历史文件不必每轮重复阅读。

当前Story4.1/4.2的B正式签收与完成登记见[签收入口](verification/B-story41-42-signoff-20261125/README.md)；原盘点/作者报告继续保留历史状态。
