# Story2.6 / Story2.7 主线贯通与集中收尾

固定产品主线 `f71beeed881e59abfd43eed4a1422f8adb606a16`（PR51 后）。本批从全新源码目录打包，在独立 MySQL 8.4.13、随机端口启动真实 Boot，实际应用 V1–V9；真实管理员创建社团、分配负责人并审核活动，负责人/学生均经数据库账号登录及 Session/CSRF。日常 3307 库未使用。

执行结果：一批贯通，120 条内部断言通过，0 失败。内部断言不拆算为 120 个验收用例，不累计已签认专项或重复执行。本地结果不代表 CI。C 已复核 `28cd490` 并接受现有证据：[评审原文](https://github.com/83985151/BMAD-Project/pull/52#issuecomment-6879745842)。按其结论 **Story2.6 单独 done；Story2.7 保持 in-progress**，具体未闭合项为 AC2 本人取消资格判断实现及证据。状态增量待 C 核对，不宣称 PR 已正式批准或合并；不要求本 PR 提前实现完整学生取消/递补。当前机器可读状态见[状态记录](../story26-27-closeout-status.json)。summary.json 和 results.json 的 in-progress/PENDING 保留为原始执行/首次导出时状态，不代表最新评审结论。

## 本批证据与复现

- [summary.json](summary.json)：实际基线、源码/JAR 哈希、执行时故事状态及全部内部断言。
- [http-results.json](http-results.json)：真实容量/关闭/公开详情及报名响应，身份取自会话；不公开 Cookie、CSRF 或快照令牌。
- [promotion-history.json](promotion-history.json)：恰一条 PROMOTE 的全部字段，轮次3、版本7→8、序号9，真实负责人、SYSTEM/CAPACITY_INCREASE；时间以数据库 UTC 操作区间约束，见 promotion-time.json。既存历史属于压力夹具，不是完整生命周期重放；本批验证全部既存历史原值保留，不将夹具当作真实学生操作历史。
- [before.json](before.json)、[after-expansion.json](after-expansion.json)、[after-closure.json](after-closure.json)、[after-closed-expansion.json](after-closed-expansion.json)、[final.json](final.json)：七表完整行对照；本地先比较原值，只有共享副本的审核/取消审计内部 snapshot 末列脱敏。所有业务请求关联、历史及非零队列保留。
- [identities.json](identities.json)、[boot-log.txt](boot-log.txt)、[build-log.txt](build-log.txt)：可信身份及真实构建/启动记录；[manifest.json](manifest.json)索引共享文件字节哈希，运行器与导出器副本亦在本目录。

```powershell
pwsh -NoProfile -File scripts/Test-EventCapacityClosureAcceptance.ps1 -MySqlHome '<MySQL8.4目录>' -Offline
pwsh -NoProfile -File scripts/Export-EventCapacityClosureEvidence.ps1 -RunDirectory '<本次独立运行目录>'
```

Maven 同时使用项目 `-gs/-s` 配置，不改全局设置。成功摘要仅在本轮 JVM/MySQL 退出、独立进程残留为零、环境原值恢复后生成；失败有单独 failure.json，禁止作为成功证据导出。原始运行保存在本机 `.local/story26-27-closeout/eb1b2a779bb0`，原始记录不随最终评审改写。

## 十条 AC 收口映射

| 故事 / AC | 实现与证据 | 本次结论及范围 |
| --- | --- | --- |
| 2.6 AC1 核心字段锁定 | PendingEventEditService 仅允许待审核编辑；EventEditor 前端同样限制。PR34 既有拒绝/界面测试；本批 core-field-smuggling-refused 和最终核心字段原值比较 | 已发布核心字段不能经容量入口修改；既有界面结果复用，本次未新增浏览器视觉验收 |
| 2.6 AC2 容量输入与字段白名单 | EventCapacityInput、PR34 MVC/MySQL 输入边界；本批夹带字段 400、容量下限400及七表零写入 | 正整数和字段规则保持，不重跑已批准输入组合 |
| 2.6 AC3 占额/下限/FIFO | PR40 生产容量专项4项及5项纯逻辑；本批真实负责人 PATCH 2→3，EFFECTIVE+PROMOTED占额2→3，候补序号9先转正，序号40保留；关闭后3→5不转正，再缩至占额3；公开详情一致 | 主线真实混合 FIFO 已贯通，完整历史/版本/请求关联和队列77保留；不表示3.4全部完成 |
| 2.6 AC4 锁与回滚 | PR34 容量8组精确等待；PR40 生产历史失败/额外候补锁跨截止；PR46 R03/R04 容量与取消双向争锁；PR50 相关竞争/故障 | 复用签认原始证明，本批未重复运行或累计；旧测试适配器和 C 生产专项明确区分 |
| 2.6 AC5 权限与状态 | PR34 角色、跨社团、停用、截止和源状态；本批真实学生403、缺CSRF403、旧token409以及合法负责人写入 | 后端锁内身份/归属/状态资格保持；本次不声称新跑全部旧边界 |
| 2.7 AC1 持久关闭与管理反馈 | EventRegistrationClosureService/组件；PR35 闭合22项（10 MVC、12真实MySQL）；本批真实负责人 POST，flag=true且PUBLISHED | 关闭成功并保存原活动/报名/历史，未等同下架 |
| 2.7 AC2 公开状态/新增拒绝及取消资格 | PR35 验证锁内关闭快照与报名门禁；本批关闭后公开搜索仍可见，详情MANUALLY_CLOSED，真实FIRST拒绝REGISTRATION_CLOSED；合法同轮旧请求只读成功 | 取消侧仅保留规则及活动锁快照契约，尚无独立学生取消资格执行服务，不计该分支实现/测试通过；真实取消动作留3.3。当前HTTP仅FIRST/ABSENT，不冒称重报HTTP已验收 |
| 2.7 AC3 保留/不能重开/不递补 | PR35 只改flag、伪造字段/编辑拒绝；本批伪造reopen字段400、六张关联表逐表不变、关闭后扩容无转正 | 关闭保留记录且不能借调额重开；真实学生取消释放后不递补由3.3/3.4后续验收 |
| 2.7 AC4 归属与角色 | PR35 跨社团/学生/匿名/归属变更及停用等待；本批真实学生与无CSRF关闭403且七表零写入 | 复用完整边界及正式切片签认，不重复询问既定权限规则 |
| 2.7 AC5 幂等/竞争 | PR35 截止后旧快照重复只读、10组精确等待；PR50 R05/R06 真实关闭/取消双向竞争；本批原关闭token重复200、七表不变 | 重复关闭不恢复报名，锁内最终状态证据复用 |

## 已签认来源

[prior-reviews.json](prior-reviews.json)保留此前核查取得的评审/评论原文及固定提交，供溯源：

- PR34：C 批准 `c039223`，[正式评审](https://github.com/83985151/BMAD-Project/pull/34#pullrequestreview-5877658073)，合并 `4791e6c`。
- PR35：旧正式批准为 `2cbfd69`；冲突同步后 C 对 `0475ddb` 的[最终增量确认](https://github.com/83985151/BMAD-Project/pull/35#issuecomment-6844187950)明确无阻断、可合并；合并 `a4c29ce`。不将旧批准提交伪装成新提交的正式 review。
- PR37：最终契约 `1ca7eff`，[B最终核对](https://github.com/83985151/BMAD-Project/pull/37#issuecomment-6844755282)，版本和结构化 PROMOTE 语义沿用已确认规则。
- PR40：`b8c1240` 的 [A批准](https://github.com/83985151/BMAD-Project/pull/40#pullrequestreview-5893034496)及[B批准](https://github.com/83985151/BMAD-Project/pull/40#pullrequestreview-5893091836)，生产专项见[既有容量证据](../C-capacity-production/summary.json)。
- PR46 R03/R04：[既有服务层竞争证据](../B-story28-r03-r04/)，C 签认的逐条版本、完整历史、请求关联、容量拒绝零写入均复用。
- PR50：[Story2.8集中证据索引](../story28-closeout-audit.md)中的故障及关闭/取消竞争，不把已完成2.8改回未完成。

旧容量/关闭专项详情分别见[容量准备](../event-capacity-preparation.md)和[关闭准备](../event-registration-closure.md)。这些文件及原始测试数字属于历史，不改写成新主线执行结果。

## 明确保留的后续边界

本批未改生产代码及迁移。未新增或验收学生主动取消 HTTP、重报 HTTP、真实取消后的候补递补、完整本人页面/名单/导出、项目级 P95 或完整 NFR。2.7 原 AC 明确由3.1/3.3承接真实报名/取消，2.6 AC明确由3.4承接真实名额整体验收；不为此修改正式依赖或后续故事状态。重报内部拒绝证据不能替代 HTTP，关闭后仍可取消的资格也不能替代真实取消事务。

这些后续边界不应重新表述为当前缺少 C 容量适配器、缺少 A 公开详情或尚未确定关闭源状态。C 已明确区分两故事：2.6证据足够并单独完成；2.7的 AC2 本人取消资格判断实现及证据缺口必须继续保留，不能以未来3.3承接完整取消为由消去该缺口。本文档增量及状态同步在同一 PR 供 C 核对，不另开 PR、不重跑已签认测试。
