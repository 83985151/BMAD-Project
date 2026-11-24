# Story 3.4 AC3 定向补证专项签收申请

状态：**AC3 专项正式 ACCEPT；Story 3.4 整体 PARTIAL**。发布于 [PR #82](https://github.com/83985151/BMAD-Project/pull/82)，目标 main，评审人 A。C 作者执行与本次作者自查；未新增 A 独立执行或内部独立复核。后续清理核验是 C 另行执行，不是另一位评审人的独立测试。

## 被测提交与 PR 基线

本轮唯一被测提交：[`d502e151fffe614d69b75ea3f42d78832d20e591`](https://github.com/83985151/BMAD-Project/commit/d502e151fffe614d69b75ea3f42d78832d20e591)。材料初次准备时通过 Clash7890、HTTP/1.1 fetch 核实的 origin/main 为该提交。独立材料分支 `codex/C-story34-ac3-directed-evidence` 已提交并推送，发布于 [PR #82](https://github.com/83985151/BMAD-Project/pull/82)；本次修订前核实 PR 头与原分支均为既有证据提交 [`a761999ed695ceca579586f243d02884c35bbf03`](https://github.com/83985151/BMAD-Project/commit/a761999ed695ceca579586f243d02884c35bbf03)。即使未来 PR 基线更新，测试结果仍只绑定上述提交及保存的两份测试覆盖文件，不归到更新后的提交。

[Story AC3](https://github.com/83985151/BMAD-Project/blob/d502e151fffe614d69b75ea3f42d78832d20e591/_bmad-output/planning-artifacts/club-event-registration/stories/3-4-capacity-waitlist-integration.md)、[已确认业务规则](https://github.com/83985151/BMAD-Project/blob/d502e151fffe614d69b75ea3f42d78832d20e591/_bmad-output/planning-artifacts/club-event-registration/confirmed-business-rules.md)、[项目约定](https://github.com/83985151/BMAD-Project/blob/d502e151fffe614d69b75ea3f42d78832d20e591/project-context.md)。

## 两轮原始结果

|场景|执行次数|取消 / PATCH / 报名 POST|判定及提交后结果|
|---|---:|---|---|
|EXPAND|1|200 / 200 / 201|PASS；最终有效占额 5、容量 6；唯一性、FIFO、历史及幂等断言通过|
|SHRINK|1|200 / 400 / 201|下限拒绝限定 PASS；`INVALID_CAPACITY_INPUT`，锁内占额 5、目标 3，最终容量 5；绝非缩容成功|

[EXPAND 原始业务值](scenarios/EXPAND.json)、[SHRINK 原始业务值](scenarios/SHRINK.json)、[Maven 原输出](maven-output.txt)、[提取测试结果](test-results.json)。一个参数化方法，两场景各一次，总计 2 执行、0 失败/错误/跳过。没有重跑或运行全套测试。EXPAND JSON 的 `capacityLockedOccupied=0` 是仅拒绝 catch 才赋值的测试静态字段，不能解释为实际人数；实际最终人数从 `after` 计数。

夹具：5 人先真实 HTTP 报名，负责人 PATCH 容量 4 完成真实 FIFO 转正，再仅 SQL 将容量设为 5 提供空间；参与状态不由 SQL 伪造。目标扩为 6 或缩为 3。取消在生产写路径持锁后暂停，另外两请求真实竞争该活动锁；不代表无探针调度的压力或全部串行顺序。

## 三项缺口对照

|原缺口|本轮新证据与精确定位|本轮范围结论|
|---|---|---|
|首轮 EXPAND 不能绑定完整同期运行源码/配置|[源码绑定说明](source-binding.md)、[完整1371项manifest](full-source-manifest.json)、[配置](runtime-config-preserved.ini)、[参数](maven-arguments.json)、[来源哈希](provenance.json)|本轮运行完整绑定已有证据；首轮绑定仍不可追认|
|SHRINK 由生产入口首次取锁不能证明|[测试覆盖源码](source/Story34Ac3HttpMySqlTest.java) 129–135 行：仓库只 `super.lock` 一次，返回后观察；容量只 `super.adjust`，无 `super.read`；[生产入口](https://github.com/83985151/BMAD-Project/blob/d502e151fffe614d69b75ea3f42d78832d20e591/backend/src/main/java/cn/edu/club/event/EventCapacityService.java) `adjust→authorized→events.lock`|生产入口首次取活动锁已有本轮证据；未修改产品逻辑/事务边界|
|两等待连接不能分别归于 PATCH/POST|测试 123–125 行在该实际事务连接上 `SELECT CONNECTION_ID()`，159 行请求头方法/路径，444 行逐请求比对；两 JSON `requestConnections` 与 `locks`|直接映射已有证据，不用线程启动顺序推断|

EXPAND：取消连接 12 持锁；PATCH 15、报名 POST 14 等待 12。SHRINK：取消 12 持锁；PATCH 13、报名 POST 14 等待 12。锁证据同库 `club_event`、`PRIMARY`、键 1、WAITING/GRANTED；连接号只在各轮内解释。数据源观察器不发取锁 SQL，不替容量路径预取锁。

SHRINK 锁返回后保存 `capacityLockedBefore`；容量拒绝 catch 在同一事务比较九张业务表，等值断言通过，然后向生产控制器抛回正常业务异常。未另保存重复的拒绝后快照，因此零写依据是保存的锁内快照 + 源码等值断言 + 执行结果；最终 `after` 包含其他合法提交，不冒充容量动作零写对照。

## 环境、脚本报错与另行清理核验

Java17、Maven3.9.9、MySQL8.4.13；隔离库 `c_student_cancellation_http_3097c2e87922`、MySQL端口58793、Boot端口58899，V1–V11，真实 HTTP/Session/CSRF。项目 Maven settings 同时传 `-gs/-s`，显式本地依赖仓库、offline。固定业务 Clock 为2030-01-01，与2026-11-24执行墙钟区分。

[原 runner 失败记录](failure.json) 保留 `succeeded=false, testsPassed=true`；[原摘要](summary.json) 为清理最终核实前产生，旧 scope 文案为复用脚本遗留，不扩大本次 suite 范围。Maven BUILD SUCCESS 不等于 runner 全程成功。脚本最终 CIM 查询权限不足，详见[清理说明](cleanup-note.md)；[MySQL关闭日志](mysql-output.txt) 与 [15:30:48另行授权只读核验](cleanup-check.json) 分开保存：3个本次精确配置进程残留0、Boot PID22620残留0、58793/58899监听0。没有删除原报错。

两次环境准备失败分别为 Maven 默认仓库不可写、Git quote 非ASCII路径使manifest读取失败，均未进入场景执行；未算成额外业务轮次。本目录不复制冗余环境包，相关记录仍在本机原包保留。

## 历史、签收边界

[固定旧归档](https://github.com/83985151/BMAD-Project/tree/5f6e82860a02faf18b69da3d8bdc9f2aa11b6cd2/docs/verification/C-story34-ac3-partial-20261121) 及其 [证据索引](https://github.com/83985151/BMAD-Project/blob/5f6e82860a02faf18b69da3d8bdc9f2aa11b6cd2/docs/verification/C-story34-ac3-partial-20261121/evidence-index.md)：首轮258f766a7737 EXPAND PASS、SHRINK FAIL；修正版59c59847b4e4仅 SHRINK 下限拒绝限定 PASS，未重跑 EXPAND。历史引用、C本轮作者执行与 A 专项签收严格分开，不以历史静态评审冒充本轮独立实测。

三个定向缺口已有本轮新证据，AC3 专项正式 ACCEPT；Story 3.4 整体仍为 PARTIAL，不据此宣布整 Story 完成；不外推成功缩容、压力、NFR、其他 AC 或全部调度。脚本尾部错误及另行清理记录均是验收边界。未修改产品、PR #81、Story 或 sprint 状态。

源代码阅读副本仅规范空白；[两覆盖文件原始字节](source/overlays.zip)匹配运行manifest，详见source-binding。日志仅脱敏本地路径/OS用户名及规范换行空白，业务值与错误/成功行未改。

共享文件清单见 [FILES](FILES.txt)，作者自查见 [self-check](self-check.md)。本包已随 [PR #82](https://github.com/83985151/BMAD-Project/pull/82) 发布；[修订前既有证据固定入口](https://github.com/83985151/BMAD-Project/blob/a761999ed695ceca579586f243d02884c35bbf03/docs/verification/C-story34-ac3-directed-evidence-20261124/README.md) 对应完整 SHA `a761999ed695ceca579586f243d02884c35bbf03`。本次发布信息修订引用既有提交，不引用尚未产生的自身 SHA。本机目录不是共享依据。
