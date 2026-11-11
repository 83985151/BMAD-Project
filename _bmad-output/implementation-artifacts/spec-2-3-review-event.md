---
title: 'Story 2.3 活动审核与驳回重提'
type: 'feature'
created: '2026-11-11'
status: 'review'
route: 'dispatch'
baseline_commit: '9490830a7b01a58266fcd927edad132a8e5759b4'
review_loop_iteration: 0
context: ['{project-root}/project-context.md', '{project-root}/_bmad-output/implementation-artifacts/epic-2-context.md']
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

我（谭园园，B）交付管理员审核及负责人驳回重提流程，C评审。基于PR23开发，暂不推送。

## Boundaries & Constraints

用户2026-11-11确认：通过意见可空，驳回去首尾空白后必填；意见最多1000 Unicode字符。通过要求启用社团及锁后now < deadline < startsAt；不满足仍可驳回。REJECTED允许本社团启用状态的负责人修改六字段并重提，沿用创建字段与时间限制，保留ID及全部审核历史，重回PENDING_REVIEW，再由管理员审核。负责人能看本人社团活动的处理意见，不取得管理审计入口。

始终使用可信身份、CSRF、同一活动锁/事务及UTC毫秒；不修改V1–V6、日常数据库、C报名核心代码或PR23仅待审核编辑契约。无草稿、发布后编辑或自动发布，不关闭整个Q-06。

## I/O & Edge-Case Matrix

| Given | When | Then |
| --- | --- | --- |
| 待审核且合规 | ADMIN通过 | PUBLISHED及一条可信审计原子提交 |
| 待审核 | ADMIN填写意见驳回 | REJECTED，意见和历史保留 |
| 驳回且归属/时间合规 | 负责人修改重提 | 原ID待审核，历史不覆盖 |
| 双审核、编辑竞争或旧快照 | 提交 | 至多一个结果生效，409且无错误成功记录 |
| 越权、非法字段、审计失败 | 提交 | 401/403/404或400/409；零写入或整体回滚 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/event/`：复用EventCreationInput、Repository.lock、editToken、BusinessTime。
- `backend/src/main/java/cn/edu/club/club/ClubService.java`：活动后社团锁；重提另锁实时负责人归属。
- `frontend/src/components/EventEditor.vue`：复用六字段及超时核实模式；不放宽PUT待审核约束。
- `frontend/src/App.vue`：现有request保留If-Match/CSRF及401清理；独立组件接入。

## Tasks & Acceptance

- [x] `backend/src/main/resources/db/migration/V7__event_review_history.sql`：新增追加式审核历史，落盘前核对远程编号；不改旧迁移。
- [x] `backend/src/main/java/cn/edu/club/event/EventReviewService.java`、`EventReviewRepository.java`、`AdminEventReviewController.java`：队列/详情、通过/驳回、审计及快照冲突；活动锁后再社团锁，失败回滚。
- [x] 同目录`RejectedEventResubmitService.java`、`ManagerEventController.java`：独立重提入口及授权意见读取，复用字段验证；重提使旧审核快照失效。
- [x] `frontend/src/components/EventReview.vue`、`EventResubmit.vue`、`EventCreation.vue`、`App.vue`：队列/详情/确认/意见/重提；保留输入，未知结果先核实，不自动重放。
- [x] `backend/src/test/java/cn/edu/club/event/EventReview*Test.java`、对应Vue测试、`scripts/Test-EventReview.ps1`：真实MySQL并发、快照、回滚、停用/期限、身份和HTTP集成；精确匹配双方连接与主键后才放锁。
- [x] `docs/verification/event-review-checks.md`及JSON、README、Story2.3、confirmed-business-rules、sprint-status：记录真实验证和本次决策，故事保持review待C。

## Implementation Notes

技术方案：GET `/api/admin/event-reviews`及详情，POST通过/驳回；POST `/api/manager/events/{eventId}/resubmit`。写入要求If-Match，重提仅六字段。审核快照包含最近审核记录ID及内容摘要，防止重提恢复同样内容后旧请求再次有效。审计保存活动、可信操作者、UTC时间、动作、意见和处理快照；负责人读取授权后的处理结果，不公开内部管理历史。列表稳定按ID排序，技术分页边界在接口实现中固定。初期迁移仅在隔离MySQL执行；独立分支feat/B-review-event，PR23修订须同步。

## Spec Change Log

## Review Triage Log
| 审查项 | 判定/处理 | 核对依据 |
| --- | --- | --- |
| Blind1 审核后下一页消失 | medium / patch | 行数减少直接隐藏导航，分页须保存原页游标 |
| Blind2 并发过滤导致短页 | medium / patch | 先选ID后锁定过滤，短页被误当末页；改普通一致性查询 |
| Blind3 意见跨活动沿用 | medium / patch | read切换对象未清空意见，可能误写另一申请 |
| Blind4 存储读取失败卡死 | medium / patch | blocked且无ID时全部入口禁用，核实请求undefined |
| Blind5 重提核实提前卸载 | medium / patch | verified改变父状态，REJECTED条件立即卸载，未显式结束 |
| Blind6 清理异常反馈被覆盖 | medium / patch | verified的异常提示被成功消息覆盖，仍阻断但原因丢失 |
| Blind7 读取失败保留错误对象按钮 | medium / patch | 新对象读取失败时仍可处理旧详情 |
| Blind8 队列读持有多行排他锁 | medium / patch | GET循环锁100行，前项锁随后项等待持有；普通查询即可 |
| Blind9 队列缺组合索引 | low / patch | lifecycle过滤及ID排序缺匹配索引；新增V7索引，不改旧迁移 |
| Blind10 最近结果加载全部历史 | low / patch | 负责人和重提只用最后一条却加载所有内容；增加内部最新记录查询 |
| Blind11 缺意见字段错误定位 | medium / patch | 服务端fieldErrors未绑定意见输入；补字段反馈与焦点 |
| Edge1 审核减少满页行数 | medium / patch | 与Blind1同根因，保留原分页状态 |
| Edge2 无恢复ID的存储异常 | medium / patch | 与Blind4同根因，只读选择不得被写入保护禁用 |
| Edge3 核实导致重提组件卸载 | medium / patch | 与Blind5同根因，明确确认后再通知父组件 |
| Verification1 缺父页面重提测试 | medium / patch | 已核实测试缺口：现有父测试只选待审核，需真实REJECTED入口与结果断言 |
| Root1 管理员详情展示UTC原串 | low / patch | 现有前端统一北京时间，审核详情/历史须显式北京时间显示并测试 |

## Verification

MVC/组件覆盖上表；真实MySQL覆盖两管理员、编辑/审核、驳回重提后旧审核、停用/截止竞争及审计失败回滚；真实Session/CSRF接口、前端构建及相关回归。仅实际执行后记录结果，SQL夹具不冒充生产入口。
实施资源：仓库E盘所有exec_command需要sandbox_permissions=require_escalated。隔离MySQL8.4.13程序目录为C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64；仅新建任务隔离实例。前端同锁依赖在工作区work/pending-event-edit-frontend/node_modules，可用测试快照加junction复用，执行前校验package-lock一致。Maven使用-o及同时-gs/-s tools/maven-central-settings.xml；TEMP/TMP及MAVEN_OPTS指向工作区work/bmad-temp。参考scripts/Test-EventCreation.ps1与Test-EventCreationHttp.ps1的隔离启动、只读锁观测与精确环境恢复，不复用日常开发库或清理他人进程。Git只暂存明确文件，不提交推送；原始日志留.local、入库证据脱敏。远程跟踪origin/main迁移截至本次V6，V7尚无占用；若外部状态变化需重新核对。不得递归调用bmad-build或自行创建子代理。


2026-11-11 本地实施验证：审核专项17项（8 MVC、9真实MySQL）通过、五条精确锁等待；真实Session/CSRF HTTP99项通过；
创建/编辑相关回归32项通过；普通后端264发现/161通过/103环境门控跳过；前端94项与构建通过。
见 docs/verification/event-review-checks.md 及JSON；故事review待C，未提交推送，日常数据库未迁移。

最终复测：审核20、HTTP99、创建/编辑32、前端103、美国设备时区81、构建及环境恢复26均通过。普通后端267发现/163通过/104环境项跳过。审查日志16项全部修复并有对应回归，无延期项。规格done仅表示本地实施流程完成，故事仍review待C正式评审；保存在本地提交，不推送。实际数据与哈希核对见event-review-checks，初次结果作为历史保留。

## PR26 C评审补充（2026-11-11）

C的Comment要求补充真实重提并发；本轮新增两项MySQL测试，覆盖三种精确争锁顺序、旧审核冲突和历史不重复。专项22项通过，8条精确锁证据，业务代码未改。复现与范围见event-review-checks末节。C仍待复核，故事保持review，未合并PR。
