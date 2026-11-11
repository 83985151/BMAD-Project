# 首次报名接入真实社团状态

## 依据与范围

基线：`6f856491d8cc50a61c272a2ee73ccaf948c3708e`，分支 `feat/C-registration-club-integration`。依据用户已批准的最小方案、B 的 [社团管理约定](design/club-management-contract.md) 和 A 对 [PR #19](https://github.com/83985151/BMAD-Project/pull/19) 的正式 APPROVE。A 对提交 `06a9836a6f53fa33aef2d23e30ff17ba550503db` 确认首次写入事务及34项本地证据，同时指出真实社团依赖缺口、`Result.outcome` 判断要求，并建议补同一学生同一 requestId 并发重试。PR #19 已合并；该批准不延伸为本次改动的评审批准。

本轮移除 `ClubEligibility` 和临时 `CLUB_UNRESOLVED` / `CLUB_DISABLED` outcome；直接注入 B 已有 `ClubService`。没有修改 B 服务、报名决策策略、Repository 或 V1～V5 迁移。不扩展重报、取消、递补、认证、HTTP或页面，不改变故事/冲刺状态。

## 事务与结果契约

`RegistrationWriteService.register()` 的同一非只读 READ_COMMITTED 事务：

1. 真实活动行锁，使用其返回的 `clubId`；锁后读取业务时间和报名事实。
2. 既有决策若为合法同轮重复，直接以 `DECISION_ONLY` / `EXISTING` 返回已有记录，不调用社团资格检查，不增加历史、请求关联或队列序号。其他既有只读拒绝/取消投影同样保持原路径。
3. 仅在首次新增路径、首笔 queue/current 写入前调用 `ClubService.requireActiveClub(event.clubId())`。该服务为 MANDATORY，`FOR SHARE` 读取真实社团；锁顺序为活动行锁 → 社团共享锁，保持到外层事务提交。
4. 取得社团共享锁后重新读取BusinessTime并重跑纯策略，防止等待跨截止；仅仍允许新增时执行四表原子写入。不存在抛 `ClubFailure(404, RESOURCE_NOT_FOUND)`，停用抛 `ClubFailure(409, CLUB_DISABLED)`；异常传播并由外层回滚，没有正常 `Result`。没有另起事务、远程请求或默认启用适配器。

调用方必须首先检查 `Result.outcome`：`CREATED` 才表示本次创建成功；`DECISION_ONLY` 还须检查 decision，合法重复是 `EXISTING`；`OUTSIDE_FIRST_SLICE` 不表示已写入。不能仅凭 `decision.kind()` 的 CREATE 意图报告成功。社团错误走上述异常路径，本轮未定义公开HTTP映射。通过Spring注入的服务代理调用，不手工new绕开事务。

## 本地隔离验证

命令：

```powershell
./scripts/Test-RegistrationWrite.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4' -Offline
```

2026-11-10，MySQL 8.4.13，全新实例/库 `c_registration_write_d99bc50c3d6a`，端口44793，V1→V5从空库执行并validate。**49项通过，0失败、0错误、0跳过，BUILD SUCCESS，完整脚本退出0**。这是本地隔离验证，不是CI。实例已停止，进程环境恢复，清理检查通过；没有操作既有开发库。

证据：[原始 Maven 日志](verification/C-registration-club-integration/maven-output.txt)、[摘要及源码/迁移哈希](verification/C-registration-club-integration/summary.json)。原PR19的34项证据保留原目录，脚本本轮发布至独立目录。49项 = 原34项移除2项临时依赖测试，新增真实停用拒绝2、停用后有效/候补同/异请求重复4、不存在及外键1、MANDATORY事务1、同requestId并发2、停用并发4、社团锁等待跨截止2、锁超时回滚1；其他32项在真实V5社团夹具下继续通过。

| 验证 | 实际断言/日志 |
| --- | --- |
| 启用社团 | 真实社团7启用、另有停用社团8；有效/候补创建、字段、四表原子回滚继续通过，检查使用活动归属而非任意社团 |
| 停用后新增 | 有空位及满额两场景均抛CLUB_DISABLED，四表前后快照完全相等，候补游标未创建/推进 |
| 停用后合法重复 | 有效/候补 × 同/异requestId四场景，均DECISION_ONLY/EXISTING，完整记录及四表快照不变 |
| 社团不存在 | 真实ClubService在READ_COMMITTED事务内对999返回RESOURCE_NOT_FOUND；外键开启时插入悬空活动失败，未留活动或报名数据 |
| 停用先提交 | `performance_schema.data_lock_waits`确认新增连接的club/PRIMARY/7共享锁S等待停用连接的排他锁X，且新增连接已持有活动1排他锁；停用提交后新增抛CLUB_DISABLED回滚，有空位及满额场景四表快照不变 |
| 报名先提交 | 停用连接的club/PRIMARY/7排他锁X等待报名连接的共享锁S，报名连接同时持有活动1排他锁；有效/候补两场景提交回调均记录register→disable，报名保存且随后重复只读返回 |
| 社团锁等待跨截止 | 真实ClubService.update持有社团X锁，新增连接持活动锁等待社团S锁；确认等待后推进Clock到deadline，更新提交后新增返回DEADLINE_REACHED，有空位及满额场景四表快照不变 |
| 社团锁超时 | 已有候补游标1，新增在社团S锁真实等待后发生MySQL1205；四表快照不变，释放锁后成功取序号2，无失败请求关联 |
| 同学生同requestId并发 | 有效及候补两场景，两调用均先在真实活动锁等待；各恰有一个CREATED和一个DECISION_ONLY/EXISTING，完整记录相同，历史/请求各一份；候补游标只到1、不重复推进 |

V5外键 `fk_club_event_club` 禁止合法活动引用不存在社团。因此“不存在社团”在真实服务事务层验证，另由数据库证明悬空活动无法创建；不声称在生产可达的报名端到端场景构造了该状态，未关闭外键或改迁移。

首轮沙箱运行 `d7e4c1c72695` 因Maven无法访问 `C:\.m2\repository`，未运行测试且未发布成功证据；诊断保留于 `.local/registration-write-tests/d7e4c1c72695`。使用本机权限的中间轮次6e17b2eb6a54已有44项通过；自查补社团锁等待跨截止后的f2176da415c1轮次45项通过；独立复核后补满额并发及超时测试，最终d99bc50c3d6a轮次49项通过。各次运行previous-evidence目录保留上一轮证据。最终原始隔离记录保留于 `.local/registration-write-tests/d99bc50c3d6a`。既有Flyway对MySQL8.4支持范围提示在原始日志中保留，不据此扩大兼容性结论。

本次仍是首次报名内部事务切片，不代表故事3.1、公开报名入口或完整NFR完成；未提交、未推送，本次改动仍待A正式评审。

## 2026-11-11 同步main后的专项复测

PR #21已于北京时间2026-11-11 00:31:18合并，合并提交bb092d6cb868c1cc7f05d053030141abb74f87ad。按本轮收尾要求保留原功能分支，快进同步最新origin/main（完整基线见本轮summary.json），无冲突，不新增业务代码或修改迁移。原PR描述仍误写34项及真实社团未接入，需要更正为已接入ClubService、合法重复只读、活动锁→社团共享锁、等锁后重检截止、49项本地隔离验证及无公开报名入口。原PR已合并，后续证据提交不会自动成为原PR差异。

本轮沿用说明中的命令，在全新MySQL8.4.13实例3c6c501d6391、端口59864执行：49项通过，0失败/错误/跳过，BUILD SUCCESS，脚本退出0。实例停止、环境恢复、清理检查通过；源码哈希核对一致。测试仍显式迁移到V5；最新main中的V6仅被发现/validate及纳入哈希，没有在该专项应用，不把本轮称为V6业务联调。既有业务表与本机开发库未操作。原始记录在.local/registration-write-tests/3c6c501d6391，上一轮证据在其previous-evidence中保留。当前摘要和日志已更新，不称为CI、故事3.1或完整NFR验收。
