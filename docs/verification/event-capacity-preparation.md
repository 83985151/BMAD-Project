# Story 2.6：B侧容量调整本地准备验证

2026-11-11，分支 `feat/B-capacity-adjustment`，基线 `8c896bb2208a91c7333b6ac3657cf5d688063e48`。本轮完成独立B侧接口、负责人页面及本地验证；未推送、未创建PR，不代表完整Story2.6或真实C报名联调完成。机器可读证据及源码SHA256见 [JSON](event-capacity-preparation.json)。

## 接口与协作边界

`GET /api/manager/events/{eventId}/capacity` 返回 `{event, registrationCapacityReady, occupied, remaining, adjustable}`。`event`沿用负责人活动快照（ID为字符串，含`editToken`）。无适配器或多个适配器时就绪为false、人数和剩余为null、不可调额；**未取得人数不是0**。停用社团保留本社团读取权限，adjustable为false。

`PATCH`同路径，请求体仅`{"capacity": 正整数}`（1至2147483647），原样携带快照`If-Match`；禁止夹带任意其他字段。身份、CSRF和归属校验沿用A，缺失/非法路径ID隐藏为404。字段错误400 `INVALID_CAPACITY_INPUT`，旧/缺失/通配快照、资格/并发/不合理协作返回409 `EVENT_CAPACITY_CONFLICT`；无唯一适配器为409 `REGISTRATION_CAPACITY_NOT_READY`。账号/角色/社团错误保留既有401/403/404及CLUB_DISABLED语义。适配器异常向上传播，事务整体回滚，客户端按未知结果先核实。

写入先校验角色和字段，再按活动→当前用户/归属→社团锁序；归属先于停用反馈。服务检查实际活动数据源事务连接、非只读READ_COMMITTED，锁齐后读取UTC毫秒时间，必须PUBLISHED且now<deadline，再核对快照和锁内真实占额（包括PROMOTED）。仅更新capacity；其他活动字段、归属、创建时间和状态保持。相同容量在全部检查后no-op，无适配器连no-op也拒绝。手动关闭且未截止可以调额、不递补、不重开。

`RegistrationCapacitySupport.occupied(long)` / `promoteWaitlisted(long, Instant)`仅为**本地候选契约，待C核对**。本轮没有生产实现，B不直接依赖报名仓储或修改生产报名表。仅开放期扩容更新容量后调用协作递补；校验返回人数、最新占额及活动字段一致性，任何异常回滚。未来C实现须主动保证同数据源、同事务、不另开连接/异步事务，保持其真实队列、轮次及历史；B的接口类型和返回校验无法替代对该实现的核验。

负责人从活动结果选择已发布活动，看到就绪/未就绪及占额/剩余，调整前确认；冲突、网络异常和15秒超时先GET核实，再明确采用最新快照，保留当前输入，不自动重放PATCH。恢复标记按用户+活动隔离；较旧读取、离开页面/身份变化、迟到保存不能覆盖当前输入。401及过期403由App既有身份清理处理，新增App测试验证当前CSRF/If-Match透传及不重放。

## 实际执行结果

| 检查 | 实际结果 | 范围 |
| --- | --- | --- |
| 容量隔离MySQL8.4.13 / MVC | 23通过，0失败/跳过 | 12 MySQL + 10 MVC + 1无适配器真实Spring上下文MVC |
| 精确锁等待 | 8条全部通过 | 双向容量/报名SQL夹具、并发调额、关闭、取消、停用、调离、等待后到达截止 |
| 原创建/待审核编辑隔离回归 | 32通过，0失败/跳过 | 17 MySQL + 5创建MVC + 7编辑MVC + 3输入；原9条精确等待均匹配 |
| 普通后端完整回归 | 164通过，106环境条件跳过 | 总计270，跳过不计通过；MySQL证据另列 |
| Vue组件及App/父层 | 96通过，7文件 | 新容量矩阵及原创建、编辑、社团回归 |
| 前端生产构建 | 成功 | Vite8.3.5，16模块；锁文件未变 |
| 进程环境恢复 | 29项通过 | 含新容量验证脚本真实finally清理异常路径，null/空串/原值保留 |

MySQL容量证据原始目录 `.local/event-capacity-tests/16e7d617b6a9/`，创建/编辑回归 `.local/event-creation-tests/abd2ef7bed94/`。两者新建随机端口、随机数据库/凭据、独立目录，只关闭各自创建的进程。连接归属先比对数据目录，业务账号与只读锁观测账号分离；精确等待记录核对持锁/等待连接、schema/table/PRIMARY/record key，提交前等待者未结束，反向连接及错误主键不能匹配。不以固定睡眠冒充锁证据。

MySQL测试适配器只在`backend/src/test`，从真实registration_current按EFFECTIVE/PROMOTED统计，并用测试SQL递补/追加历史。异常发生在真实SQL之后，验证活动容量、报名状态和历史共同回滚；不合理返回也整体回滚。关闭、取消、报名竞争中的SQL均明确标为夹具；这些证明B锁及编排，**不证明C生产递补、排序、轮次、报名HTTP或取消服务已集成**。

首轮真实MySQL发现停用社团读取捕获事务服务异常会留下rollback-only，已改为使用锁内归属快照的社团状态，最终矩阵通过。前端父层事件更新曾重置组件，已改为只观察稳定用户/活动/社团身份键，保留输入并通过父层及迟到响应回归。

## 复现

先按本机路径设置TEMP、TMP和MAVEN_OPTS中的java.io.tmpdir至工作区`work/bmad-temp`；本轮Maven离线缓存为`work/m2-cache`，同时使用项目`tools/maven-central-settings.xml`作为-gs/-s，未改全局设置。

```powershell
./scripts/Test-EventCapacity.ps1 -MySqlHome <workspace>/work/mysql-runtime/mysql-8.4.13-winx64 -MavenRepository <workspace>/work/m2-cache -Offline
./scripts/Test-EventCreation.ps1 -MySqlHome <workspace>/work/mysql-runtime/mysql-8.4.13-winx64 -MavenRepository <workspace>/work/m2-cache -Offline
./scripts/Test-ProcessEnvironmentRestore.ps1
```

前端使用ASCII工作区副本`work/capacity-frontend`，src字节与仓库一致，node_modules链接至指定`work/pending-event-edit-frontend/node_modules`，两处package-lock SHA256一致（见JSON）。执行`npm.cmd test -- --reporter=dot`与`npm.cmd run build`。没有升级依赖。

## 仍保留的缺口

C生产门面/适配器与候补顺序、轮次、历史一致性待正式核对和真实集成；2.4/2.5未由本轮完成；PR26已合并并在下节记录同步复测。C正式评审/修复复核、浏览器视觉验收、真实服务器Session HTTP、项目级NFR均未据此验收。现有Flyway对MySQL8.4的支持提示及编译插件验证提示保留，不为本轮升级依赖。未改旧迁移、未执行日常库迁移，完整故事维持in-progress。

## 内部审阅后复测

三层内部审阅后，修正首次读取默认容量、旧页面响应清恢复标记、核实面板信息和键盘焦点；补会话存储异常及协作篡改核心字段/最终人数不一致的真实事务回滚断言。最终容量23/23、8条精确锁等待，前端96/96和构建，普通后端164通过/106环境跳过，环境恢复29项通过。前端普通沙箱遇到依赖链接realpath权限限制后，在获准的本地进程环境重跑通过。未声称浏览器视觉或真实C集成验收。

## PR26合并后同步复测（2026-11-11）

已合入origin/main `a6365a2`（PR26及PR28、PR25），五处冲突分别保留审核/重提与容量内容，业务规则不回退容量关闭/截止决定。负责人详情跟随review-result入口，容量快照更新保留最近处理意见，父组件回归断言覆盖。前文96项和旧main基线为同步前证据；当前机器可读JSON已更新为本节代码快照。

本次实际运行：容量专项23/23及8条精确等待（`.local/event-capacity-tests/d7da25b18709/`）；审核专项22/22及8条精确等待（`.local/event-review-tests/2c18dd942e1b/`）；前端133/133、9文件、构建18模块；普通后端292发现、174通过、118环境条件跳过、0失败错误；环境恢复29通过。创建/编辑32项是同步前隔离证据，本轮未另跑该隔离脚本，也未重跑HTTP。两个新MySQL实例均只应用隔离库V1–V7，未触碰日常库。

PR26同步依赖已完成；C生产容量适配器、2.4/2.5及真实报名联调边界保持，未推送/创建PR，完整Story2.6仍in-progress。已合并C证据原始日志的空格按原字节保留。

## PR32合并后同步与提交评审（2026-11-12）

用户本轮授权推送Story2.6并创建PR。已在独立工作区合入origin/main `06c89434c58ef875a94649c9952c6b20123a517e`（PR32已合并，含PR29/31），保留当前2.8工作区的暂存/未暂存修改，不夹带2.7/2.8。README和sprint状态冲突合并双方内容；2.3维持done，2.4/2.5沿用主线状态，2.6保持in-progress。前文未推送和2.5未实现均为历史时点，不是本次交付状态。

| 本次检查 | 实际结果 |
| --- | --- |
| 容量隔离专项 | 23/23，0失败/错误/跳过；8组精确锁等待 |
| 前端全量 | 11文件139/139，通过 |
| 前端生产构建 | 通过 |
| 普通后端全量 | 总305，184通过、121环境门控跳过，0失败/错误 |
| 环境恢复 | 29/29，通过 |
| 保护范围 | 旧迁移、C生产registration、A学生列表/详情组件与origin/main无差异；无2.7/2.8实现 |

原始证据在独立工作区`.local/`：`event-capacity-tests/8b6cb1a6e5ff/{maven.log,summary.json}`、`capacity-sync-run.log`、`frontend-sync.log`、`frontend-build-sync.log`、`backend-sync.log`、`environment-sync.log`。本次容量脚本新建随机端口隔离实例并在退出时关闭，没有操作日常库。同步后的源码摘要与结果追加到公开JSON的`pr32Sync`，早前证据不冒充本次重跑。

本次提交范围为B侧容量准备，供C交叉评审；无生产C适配器时仍409拒绝写入。真实递补/顺序/轮次/历史、容量变化后A查询链路、真实服务器Session HTTP和项目级NFR仍未验收。此前审核22/22没有在本次重跑；完整Story2.6不标done。
