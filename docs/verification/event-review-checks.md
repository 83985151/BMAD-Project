# Story 2.3 活动审核与驳回重提本地验证

2026-11-11，B实施；分支 `feat/B-review-event`，基线 `9490830a7b01a58266fcd927edad132a8e5759b4`（PR23）。
故事状态为 review，待 C 正式评审和修复复核；本轮仅保存本地提交，未推送或合并。规格为唯一实施依据，冻结意图区未修改。

## 实现及接口

- V7 新增追加式 `event_review_history`：活动、可信操作者、UTC毫秒时间、APPROVE/REJECT、意见和处理快照；应用不更新/删除历史。
  落盘前已 fetch 并检查远程 main `f3c135b312ecf85d6ec782a03502ab0b3547fdae`，迁移截至 V6，V7 无占用；V1–V6内容未改。
- ADMIN：GET `/api/admin/event-reviews?afterId=0`，固定100项、ID升序、只列待审核；GET `/{eventId}` 返回详情、内部历史及 reviewToken；
  POST `/{eventId}/approve`、`/{eventId}/reject` 仅接受意见对象 `{opinion: "文本"}`。通过可省略 opinion 或传空文本；显式 null/非文本及额外字段为400。
- 管理员写入以 If-Match 带回 reviewToken；活动锁后检查当前状态及快照，通过另取社团共享锁，再读服务器 now，要求启用社团且 now < deadline < startsAt。
  不符合通过条件仍允许驳回。意见按 Unicode 空白去首尾后校验、最多1000个 Unicode 字符；驳回非空，拒绝无效 UTF-16。
- 状态和审核历史在同一个 READ_COMMITTED 事务提交；处理快照包含六字段、身份不变字段、最近审核 ID 和内容摘要。
  最近历史参与强快照，即使原六字段重提为完全相同内容，也无法复用旧审核请求；缺失/过期快照返回409，失败整体回滚。
- CLUB_MANAGER：GET `/api/manager/events/{eventId}/review-result` 在实时归属授权后仅返回最近动作、意见、时间、活动及不透明 token，
  不返回管理员身份、内部历史或审计快照。停用社团仍可读取；跨社团/不存在资源按404隐藏。
  POST `/api/manager/events/{eventId}/resubmit` 接受原六字段及 If-Match reviewToken；锁顺序为活动→负责人用户/归属→社团。
  只允许本社团启用时的 REJECTED→PENDING_REVIEW，复用创建校验及锁后时间，保留原ID、创建时间、社团和全部审核历史。
- 前端新增独立 EventReview / EventResubmit，接入 App / EventCreation；有确认、意见、错误/空状态、字段错误、保留输入与核实入口。
  未知结果使用只含用户/活动标识的会话恢复标记；15秒中止客户端等待后阻止重复写，先核实且不自动重放。
  修正 EventEditor 的 watch 为逐项监听稳定身份字段，避免同一活动刷新对象引用后错误清空正在编辑的输入；PUT 仍仅允许待审核六字段。

## 内审前实际执行结果

| 验证 | 结果 | 范围 |
| --- | --- | --- |
| 审核专项 MVC | 8通过，0跳过 | 真实安全过滤链、角色/CSRF、意见、非法字段、快照、授权结果、重提和分页 |
| 审核真实MySQL8.4.13 | 9通过，0跳过 | V1–V7、审核/重提历史、UTC毫秒、双管理员、编辑/审核、停用/期限及审计异常回滚 |
| 创建/编辑相关MySQL/MVC回归 | 32通过，0跳过 | 原创建与仅待审核编辑契约、17项真实MySQL、归属/停用/期限竞争 |
| 真实Session/CSRF HTTP | 99项通过 | 当前源码打包、真实登录、审核→驳回→重提→再次审核、旧快照、原子回滚及创建/编辑回归 |
| 完整普通后端test | 264发现，161通过，103环境门控跳过 | 0失败/错误；跳过不计为MySQL执行证据 |
| Vue组件/App | 8文件94项通过 | 含新增审核7项、重提21项及既有创建/编辑/身份回归 |
| Vite生产构建 | 通过 | 同锁文件依赖快照，源码17文件逐字节与仓库一致 |
| git diff --check | 通过 | 无空白错误 |

五条真实锁等待在释放持有者前确认：review-before-review、edit-before-review、review-before-edit、disable-before-review、deadline-before-review。
以只读观测账号查询 performance_schema 的等待和持有锁，严格匹配双方 CONNECTION_ID、库/表、PRIMARY、RECORD及主键；
反向连接和其他主键均不得匹配，并确认等待者尚未完成。双审核使用数据库中两个不同管理员ID；没有用SQL更新状态冒充审核服务。
HTTP脚本保留的旧状态门禁SQL夹具单独命名，只有新增review-*检查计为生产审核入口证据。

真实数据库 BEFORE INSERT 触发器抛异常时，审核返回失败、活动仍待审核且历史为0；撤掉测试触发器后重新审核成功。
测试实例单独禁用binlog以允许仅有测试库权限的账号创建测试触发器，未修改机器或现存实例全局设置。
所有MySQL及后端实例均新建，校验datadir后再配置账号，仅停止各脚本自己持有的进程，finally精确恢复环境；日常数据库未触及。

## 复现与证据

Java17、Maven3.9.2；Maven同时传项目 `-gs`/`-s` 并使用 `-o`，TEMP/TMP/MAVEN_OPTS指向工作区 `work/bmad-temp`。

```powershell
./scripts/Test-EventReview.ps1 -MySqlHome '<MySQL8.4.13程序目录>' -Offline
./scripts/Test-EventReviewHttp.ps1 -MySqlHome '<MySQL8.4.13程序目录>'
./scripts/Test-EventCreation.ps1 -MySqlHome '<MySQL8.4.13程序目录>' -Offline
mvn.cmd -o -gs tools/maven-central-settings.xml -s tools/maven-central-settings.xml -f backend/pom.xml test
npm.cmd test
npm.cmd run build
```

正式前端依赖沿用同锁文件快照 `work/pending-event-edit-frontend/node_modules` 的 junction，在独立 `work/event-review-frontend` 源码快照运行。
package-lock SHA256 为 `899fd3a90137ff3f388c2d4f793a867885f94b5fd6dd7cb333ca9465e1bed4ce`；未改依赖或正式锁文件。
机器可读脱敏结果及HTTP的源码/JAR SHA256见 [event-review-checks.json](event-review-checks.json)。交付时重算后端清单全部一致。

最终原始日志保留在忽略目录：

- `.local/event-review-tests/940cbbbd89ae/`：17项及五条精确锁证据。
- `.local/event-review-http-tests/1dc032d4f5e0469c98bab7549be75ea9/`：99项真实HTTP及当前源码打包产物清单。
- `.local/event-creation-tests/456d0a5ee291/`：32项相关回归。
- `.local/event-review-final-maven.log`、`.local/event-review-frontend-test.log`、`.local/event-review-frontend-build.log`。

入库JSON不含凭据、Session/CSRF、机器目录或实际隔离库名；连接/主键均为合成测试元数据。

## 实际发现与修复

初次新增Java测试存在条件Class泛型编译问题，改为分支断言；HTTP路径参数未显式命名而项目编译无 -parameters，补齐注解名称。
测试嵌套身份helper原先清理外层Principal，改为还原原认证；隔离MySQL启用binlog时测试账号无法建触发器，仅新建实例禁用binlog。
MVC顺序验证原先把最终重读也算到首次锁，调整为只验证真实处理次序。
前端新增合法GET使旧顺序mock错位，补齐响应；同活动对象引用变化触发编辑重置的问题改为监听各身份字段。
修复后的最终结果为上表，不把前次失败或普通命令跳过计为通过。

## 待评审及边界

本地交付时C正式评审尚未发生，故事保持review；后续PR23同步及C评审见末节。迁移仅在隔离实例执行。
不承诺性能/NFR、全部历史MySQL套件或学生公开发现/报名端到端已经验收；未修改报名核心代码。
无草稿、发布后普通编辑、自动发布或取消恢复；Q-06其余生命周期规则继续保留。

## 独立复核修订后的最终验证

修复分页游标与短页、队列多行排他锁、跨活动意见残留、详情失败旧对象可操作、存储恢复和提示覆盖、重提核实提前卸载、意见字段错误定位及北京时间展示。最近处理意见/重提快照改为只读最新历史，新增队列索引。全部16项审查意见逐项见实施规格 Review Triage Log，无遗留未处理项；这不替代C正式评审。

| 最终检查 | 实际结果 |
| --- | --- |
| 审核专项 | 20通过：MVC8、仓储2、真实MySQL10，0失败/错误/跳过，五条精确锁等待 |
| 真实Session/CSRF HTTP | 99项通过，当前后端源码/JAR清单交付时逐项复核一致 |
| 创建/编辑专项 | 32项通过，包含17项真实MySQL |
| 普通后端 | 267发现、163通过、104环境门控跳过，0失败/错误 |
| 前端完整回归/构建 | 103项通过，生产构建通过 |
| America/Los_Angeles专项 | 81项通过，日期仍按北京时间展示 |
| 已有环境恢复检查 | 26项通过；不冒称新增两份审核脚本另做了故障注入 |

新增真实MySQL用例验证101条申请游标分页、队列复合索引，以及持有活动写锁时队列仍能完成普通读取。负责人页面测试实际选择驳回活动、显示意见并重提，验证同一ID的列表/详情；未知结果必须明确结束核实后才更新父页面并清除恢复标记。

最终证据目录：`.local/event-review-tests/e48e93e2a5f2/`、`.local/event-review-http-tests/e8f5027913e64534a3f5f4e825acb531/`、`.local/event-creation-tests/072a1635084c/`；普通后端`.local/event-review-final-reviewed-backend.log`。前端工作区`work/event-review-frontend/event-review-final-tests.json`、`event-review-final-timezone.json`、`event-review-final-build.log`。同名JSON保留内审前历史结果及最终结果；工作副本哈希不作Git blob清单。V1–V6与锁文件未改，日常数据库未迁移。

## 2026-11-11 PR26：C评审后的并发测试补充

C已独立复现0ce0349，审核20、真实HTTP99、前端103及构建通过，未发现确定功能失败；提交Comment并要求补充重提并发，尚未Approve。此前“C尚未评审”是本地交付时状态，以本节为准。

本次只修改测试、验证器和证据，不改业务代码、迁移或前端：

1. **重提与旧审核争锁，两种顺序均测。** 使用真实服务及同一活动行锁；旧审核先持锁的场景，在测试仓储取得真实FOR UPDATE锁后暂停，再启动重提，确认其被同一主键阻塞。旧审核冲突回滚后重提成功；重提先持锁时，旧审核等待后返回PendingEventConflict（既有MVC映射为409）。同内容重提仍不恢复旧审核token。
2. **同一个重提token并发。** 两个请求提交不同标题，首个持锁、另一个确认进入同活动主键锁等待后再放锁；恰一重提成功，另一个冲突，整条活动记录等于成功者，失败者不能夹带覆盖字段。
3. **历史完整且不重复。** 两类场景均核对原驳回历史逐字段不变、数量仍为1；旧token再次重试仍不增加记录。随后只用新快照完成一次合法审核，历史才增至2，原记录保留。

复测命令：`./scripts/Test-EventReview.ps1 -MySqlHome '<MySQL8.4.13程序目录>' -Offline`。
结果：22项通过（MVC8、仓储2、真实MySQL12），0失败/错误/跳过；精确锁等待8条，新增resubmit-before-old-review、old-review-before-resubmit、resubmit-before-resubmit三条。全部匹配双方连接、活动表、PRIMARY、目标键及WAITING/GRANTED后才放锁。

本轮证据：`.local/event-review-tests/1c53c8dadf3d/summary.json`及同目录maven.log；控制台原始输出`.local/pr26-resubmit-concurrency.log`。脱敏结果及测试文件工作副本哈希追加至同名JSON。此前20项/5条为历史结果，不冒称当时已覆盖本次新增场景。

HTTP、前端、完整后端本轮未重跑，旧结果保留原范围；后端生产源码已逐项核对与既有HTTP清单一致。日常数据库未改；PR23已合并并同步。故事保持review，待C针对新增测试复核，不将Comment当Approve。
