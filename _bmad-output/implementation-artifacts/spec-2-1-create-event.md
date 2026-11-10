---
title: 'Story 2.1 负责人创建活动并提交审核'
type: 'feature'
created: '2026-11-10'
status: 'done'
route: 'dispatch'
baseline_commit: '6aee9849ecb431628c15fa611381dca4c12d15ae'
review_loop_iteration: 0
context: ['{project-root}/docs/design/club-management-contract.md']
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

我负责实现负责人填写活动并提交审核：保存真实数据库，显示待审核结果，刷新后可读取。沿用 A 的真实身份与 B 的社团管理，不把待审核当成已发布。

## Boundaries & Constraints

仅 CLUB_MANAGER 可创建，当前社团来自数据库；未分配或社团停用不得创建。身份和归属不从请求字段取得、不缓存到 Session。事务内锁定当前负责人归属及社团，确保停用/调离和提交有确定顺序。活动初始 PENDING_REVIEW、未关闭，无公开取消原因。保留 UTC 毫秒时间、JSON 字符串 ID 与 CSRF。

不实现草稿、编辑、审核发布、活动取消、结束状态或报名模块；不回写 V1–V5，不升级日常数据库。PR15 是依赖，本分支不能先于它独立合并；本轮用户已确认标题和地点去首尾Unicode空白后分别1–100、1–200个Unicode字符，内容必填纯文本1–5000字符（空白内容拒绝）；容量为正整数。服务器锁后取得的当前时间 < deadline < startsAt，比较前统一截断到毫秒；不增加结束时间。此为用户本轮确认，A/C评审仍待。

## I/O & Edge-Case Matrix

| 场景 | 输入/状态 | 预期结果 | 错误处理 |
| --- | --- | --- | --- |
| 合法创建 | 已登录负责人、当前启用社团、合法字段 | 持久化待审核，返回活动标识 | 失败整体回滚 |
| 非法字段 | 必填缺失、容量非正整数、时间非法 | 无新增记录，页面保留输入 | 400 字段提示 |
| 冒用归属或状态 | 请求携带身份、社团或目标状态 | 明确拒绝，不创建其他社团活动 | 400 |
| 权限不足 | 匿名、错误角色、未分配 | 无写入 | 沿用401/403/隐藏资源404 |
| 停用与调离 | 与创建并发 | 按锁及事务顺序使用真实归属/状态 | 已停用409，无半更新 |
| 读取结果 | 同社团负责人或不匹配资源 | 授权读取；越权不泄露存在性 | 统一404 |

</frozen-after-approval>

## Code Map

- `backend/src/main/java/cn/edu/club/security/AccessAuthorizer.java`：复用角色与资源归属校验，禁止复制 Session 解析。
- `backend/src/main/java/cn/edu/club/club/ClubService.java`：复用 lockMembership，事务持有 user→归属→社团锁；创建无既有活动行，不虚构活动锁。
- `backend/src/main/java/cn/edu/club/time/BusinessTime.java`：统一权威时间与毫秒截断，锁后读取。
- `backend/src/main/resources/db/migration/`：现有V3最小活动字段、V4报名、PR15的V5社团。新增活动信息列前再核对全远程分支；拟V6，不能抢占编号。
- `frontend/src/App.vue`：复用真实登录/CSRF及失效反馈，添加负责人创建入口，保持管理员功能。

## Tasks & Acceptance

- [x] `backend/src/main/resources/db/migration/V6__event_creation.sql`：编号核对后扩展标题、内容、地点、开始时间和创建时间；兼容既有最小活动行，不伪造历史字段。不允许不完整旧行自动发布。
- [x] `backend/src/main/java/cn/edu/club/event/`：新增创建仓储、服务、管理员之外的负责人控制器、DTO及错误映射；POST `/api/manager/events`，GET `/api/manager/events/{eventId}`，所有输入后端校验。
- [x] `frontend/src/components/EventCreation.vue`、`frontend/src/App.vue`：创建表单及授权读取结果，区分提交中、成功、校验失败与网络未知结果，禁止自动重放写请求。
- [x] `backend/src/test/java/cn/edu/club/event/`、`frontend/src/`：字段和时间边界、伪造归属、CSRF、刷新和失效测试；真实MySQL覆盖迁移、回滚和停用/归属并发。
- [x] `scripts/Test-EventCreation.ps1`、`README.md`、对应故事与冲刺记录：隔离验证及脱敏证据，待C评审，不提前done。

Given 合法负责人及输入，When 提交后重新读取，Then 数据一致且状态待审核。
Given 非法输入或权限，When 绕过页面直接请求，Then 拒绝且无新增记录。
Given 停用或调离已提交，When 下一次创建，Then 使用最新状态/归属，历史活动归属不迁移。

## Implementation Notes

维护人：谭园园（角色B）。本地分支 feat/B-event-creation，尚未推送。PR15、PR16原分支未修改。用户已明确要求继续实现并接受两个问题的全部提案，开始实施。尚未收到A/C对本次新增限制的评审。

## Spec Change Log

## Review Triage Log

## Verification

使用项目Maven配置、真实隔离MySQL及独立凭据；不打印密码、Session和CSRF。执行后端针对性测试、前端组件测试及构建，再做真实Session HTTP检查。记录实际通过/失败/跳过，未执行不得填通过；停止仅本任务创建的服务。

本机验证资源：隔离MySQL运行时位于 C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64；复用 scripts/Test-ClubManagement.ps1 及 Test-ClubManagementHttp.ps1 的隔离、安全凭据与报告方式。Maven同时使用 tools/maven-central-settings.xml 的 -gs/-s。正式前端锁文件不改；如正式node_modules缺测试依赖，可复用同锁版本快照 work/review-A-pr13-360531a/frontend 并核对src一致。不得推送、评论、合并；保存本地可审阅成果。不得把未知网络结果后再次点击当安全重试，页面提示先检查结果；提供本人社团的创建结果列表/读取以便刷新或网络失败后核实，避免只靠丢失的POST响应才能取得活动ID。具体路径GET /api/manager/events，限定当前社团，不返回其他社团。


## 本地实施与验证记录（2026-11-10，B）

我完成上述实现与本地验证，保留PR #15依赖、A/C限制核对与C正式评审待办，不提前标done。
迁移编号在刷新origin后逐远程分支核对：仅PR15分支使用V5，未见V6占用。
真实MySQL专项16/16、前端29/29及构建、真实Session HTTP43项通过；普通后端102通过/55跳过。
脱敏证据、命令及失败修复记录见 `docs/verification/event-creation-checks.md`。
没有升级日常数据库，没有推送、评论或合并。

## 独立复核逐项判定（2026-11-10）

| 来源 | 判定 | 核实与处理 |
| --- | --- | --- |
| blind-1 无分页全量列表 | low / reject | 当前为创建结果核实入口，没有观察到日常数据规模下的性能缺陷；增加分页会引入新的接口契约。本轮不扩展列表产品范围，不声称大数据量性能已通过 |
| blind-2 详情响应倒序 | medium / patch | read无序号检查，慢A确可覆盖新B；仅保留最新详情响应，补倒序测试 |
| blind-3 刷新失败旧社团展示 | medium / patch | 归属变更后刷新失败仍保留旧列表及详情，确会误标当前社团；清理或明确过期，不展示为当前结果 |
| blind-4 旧列表解除未知状态 | medium / patch | POST期间允许先前load完成并设置checked；使提交世代与列表世代一致，只有未知提交后发起的核实才有效 |
| blind-5 刷新丢失未知提示 | medium / patch | unknown仅内存，刷新确会清除。保存按当前用户隔离的会话级未决标记，重新进入先检查结果，不保存表单/身份秘密、不自动重放 |
| blind-6 时区显示不一致 | medium / patch | 本机填写与原始UTC显示不一致；复用A已确认Asia/Shanghai约定，填写按北京时间解释，结果明确标注北京时间 |
| blind-7 错误未关联输入 | low / patch | 错误span未关联对应控件；补aria-invalid/describedby和首个错误定位，直接改善可访问性 |
| blind-8 Unicode真实存储缺口 | medium / patch | 仅解析器覆盖上限，MySQL短ASCII样例不足；补最大emoji字段真实落库及精确重读断言 |
| blind-9 HTTP可能旧JAR | medium / patch | 脚本只使用现成JAR，确可测到旧代码；构建当前源再启动，记录JAR和源摘要，不打印秘密 |
| blind-10 删除其他测试XML | low / patch | 全TEST通配符和注释承诺不一致；清理和汇总限定本次三个suite，不丢失其他报告 |
| edge-1 极限时间500 | low / patch | parse后UTC转换可抛DateTimeException，现只捕获其子类；扩大为该父类，返回400，补具体极值回归 |
| edge-2 详情倒序 | medium / patch | 与blind-2同根因，独立保留来源记录 |
| edge-3 旧列表核实 | medium / patch | 与blind-4同根因，独立保留来源记录 |
| edge-4 永久pending | medium / patch | fetch无超时，表单与核实按钮可一直busy；创建请求设超时并按未知结果处理，不重放，补未决请求测试 |
| verification-1 时间落库绑定 | medium / patch | 现仅create/read互比，列互换可能漏检；对请求两时间各自归一化值断言HTTP、数据库和返回结果 |
| verification-2 App字段提示链 | medium / patch | 子组件注入fieldErrors绕过App适配器；补真实App收到400后的字段提示、输入保留及单次POST |
| parent-1 北京时间约定 | medium / patch | A在PR6明确Asia/Shanghai展示；当前本机时区文案与约定不一致，同blind-6一起修复，不另行改变业务决定 |


### 本地评审修复接续（B）

我修复异步读取覆盖、旧归属残留及过早检查未知提交结果；增加按当前用户隔离的会话恢复标记和15秒提交等待上限，
不保存表单/凭据、不自动重放POST。按已确认北京时间填写/显示，服务器UTC毫秒契约不变；字段错误增加可访问关联和焦点。
同时覆盖极端时间范围异常400、偏移/小数时间精确落库及Unicode上限真实往返；HTTP脚本强制构建并记录来源哈希，
专项报告只清理/汇总自身三个套件。原先16/29/43及普通回归结果保留为修复前记录，新增针对性复测见验证文档末尾。
本轮不重跑完整回归、不将原计数冒充修复后全量结果；C正式评审、A/C限制核对和PR15合并依赖仍保留。

## 最终交付核对

我已独立逐项核对所有矩阵与任务，修复后完整前端39、跨时区19、后端专项17、真实HTTP47均通过；普通构建102通过、56跳过。修复后边界复核未发现新阻塞问题。证据追加至验证文档末尾及JSON的parentFinalVerification，不覆盖早先记录。本地工作流完成不代表C正式批准，故事维持review。


## PR15待合并期间的同步复测（2026-11-10，B）

我将PR15修复55a1d7d3f6cb0724f675201b2d87848b90417887及其已同步的main合入活动创建本地分支，保留两方README和冲刺记录；main为b2bfbde43f389a2cdc1c91c3e4688323dac12c1b。本任务不合并远程PR15。
活动创建两份验证脚本也改为调用PR15同一环境恢复函数，清理进程异常时仍恢复；快速回归扩展至四份脚本，共26项通过，不覆盖原PR15的20项历史结果。

同步后新隔离MySQL专项17/17通过，当前源码重新构建后的真实Session HTTP47/47通过；普通后端190项中134实际通过、56环境条件项跳过，0失败/错误。前端源码与原231edae4d7f0d0fb2c381e3257601a331a28bc29相比无差异，本轮未重跑前端，不把此前39项与跨时区19项当本轮新执行。

原始输出分别在.local/event-creation-tests/c1bcf1ded5f8、.local/event-http-tests/ecb02798346d4264b6d067bd79decf2f，以及.local/event-creation-pr15-sync-package.log。脱敏摘要、源摘要追加在JSON的pr15SyncVerification。日常开发数据库未改变。

PR15尚待负责人执行合并，Story2.1不能先于它进入main。提交准备已完成，是否推送及创建草稿PR仍待用户明确；可先以PR15分支为草稿PR目标，待PR15合并后改为main。C正式评审和A/C对新增限制的核对仍待，不将故事标done。


## PR15合并后的提交准备（2026-11-10）

已将包含PR15的main（58a44cc）同步到本分支，同步提交39632bd。与55480f3相比文件树无差异，沿用该版本的数据库17项、HTTP47项、环境恢复26项及普通后端134通过/56跳过的验证记录，本次未重复执行。PR直接以main为目标，Story2.1保留review，待C正式评审。
