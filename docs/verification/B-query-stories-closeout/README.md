# Story2.4 / 2.5 / 3.1 集中验收交接

整理日期：2026-11-15。核对及新执行基线：`18af6db2b3fd588b969e21356e0aa3a99f6f378c`。

PR56已合并，C已正式APPROVED并确认新增证据、索引及非空P95无阻断。B按原评审职责完成Story2.4/2.5最终签认，两条故事当前done；Story3.1仍review，C明确无新增实现或补测缺口，整故事最终验收仍归A。见[最终签认记录](final-signoff.json)。原作者/评审分工、依赖及优先级不变，2.6/2.7/2.8继续done；本次仅登记，不改代码/迁移，不重跑测试。

## 1. 来源与批准范围

| 故事 | 已合并实现/正式核对 | 本批新增与当前结论 |
| --- | --- | --- |
| 2.4 | PR31，2686604获B APPROVED，合并0bfccab；106项前端及构建等原记录直接复用 | AC5实际视口补证已执行；P95复用C既有采样。PR56补证核对通过，B现已最终签认done，原交付时点保留历史 |
| 2.5 | PR32，2458fd4获B最终评论复核通过，合并06c8943；MySQL3及环境恢复10等原结果复用 | 原空报名P95已通过；本批补非空详情功能/性能并保存原始记录。PR56补证核对通过，B现已最终签认done |
| 3.1 | PR33/49及PR53构成首次/重报事务、HTTP、页面交付；A批准PR53的9942bea，合并56745f9 | 用户转述C已完成AC1–AC7收尾核对、无新增实现或补测缺口；B集中登记来源。A的PR53批准明确仅覆盖切片，不被扩展为整故事批准 |

[评审原文与交接来源](review-receipts.json)保存PR31/32/53原文及URL。C的整故事收尾结论明确标为user-relayed-C-statement，不冒充GitHub正式review。[最初证据核验](prior-evidence-validation.json)保留“缺口未定位”的当时观察，并列后续补证入口。旧执行日期、失败和原始结果不倒写。

原故事中的Q-11已有业务规则确认；Q-13排序方向/持久键与动态位置见既有报名契约；项目其他Q-06/Q-13范围不在本批整体关闭。不能拿旧待定清单重复索要已确认业务决定，也不删除其他故事未决条款。

## 2. Story2.4 六条AC

| AC | 实现/证据入口 | 范围 |
| --- | --- | --- |
| 1 列表字段与可见范围 | PR31，[原实现验证](../A-story-2-4-results.md)，[MySQL功能验证](../story-2-5-student-event-detail-checks.md)，[取消前后主线公开查询](../B-story28-main-acceptance/README.md) | 生产查询及后续公开链路直接复用；不以本批页面夹具证明数据库过滤 |
| 2 标题/社团搜索 | PR31查询契约及修订复核，[主线标题/社团搜索](../B-story28-main-acceptance/public-before.json)，[接口契约](../../design/student-event-query-contract.md) | 字面通配符及大小写规则按原实现/验证来源；固定关键词P95不是所有字符组合覆盖证明 |
| 3 分页与稳定排序 | PR31与PR32返回列表测试；[本批浏览器逐场景记录](story24-viewport/results/summary.json) | 搜索后翻页沿用已提交条件、稳定页码；受控页面响应不替代SQL排序正确性 |
| 4 鉴权 | PR31 MVC7与B原复核，原权限实现；主线真实学生Session证据 | 本批视口测试不验真实登录或角色隔离 |
| 5 响应式与异常反馈 | [本批执行说明](story24-viewport/execution-notes.md)、[截图及逐视口记录](story24-viewport/results/summary.json) | 1366×900、375×812、320×740真实Edge；加载、列表、搜索翻页、空结果、失败重试通过，未发现横向溢出 |
| 6 列表/搜索P95 | [C原性能报告](../C-query-performance/report.md)、[300行原始采样](../C-query-performance/requests.jsonl)、[B复算](prior-evidence-validation.json) | 列表16.0402ms、搜索12.2726ms；各100次串行，失败0，复算与摘要一致，未重跑 |

早期PR31明确保留真实MySQL组合边界；后续混合状态/停用/取消等证据分别按上述来源核对。不把P95正常样本扩大为所有生命周期、搜索字符、权限组合全部实测，也不为“全部组合”无限新增矩阵。

## 3. Story2.5 五条AC

| AC | 实现/证据入口 | 范围 |
| --- | --- | --- |
| 1 完整详情/空报名 | PR32，[原功能验证](../story-2-5-student-event-detail-checks.md)，[本批非空详情](story25-nonempty/README.md) | 真实数据库字段、占额及余量；非空样本7条current |
| 2 隐藏对象统一404 | PR32 MVC/MySQL、[主线取消后公开详情](../B-story28-main-acceptance/public-after.json) | 本人私有结果与公开详情分离，活动取消不会恢复公开详情 |
| 3 截止与UTC时间 | PR32 MVC10及生产BusinessTime；已有截止/关闭接口证据 | 旧边界测试复用，不声称本批性能重跑时间边界 |
| 4 状态与占额 | 原MySQL五状态聚合，后续容量/关闭主线；本批2 EFFECTIVE+1 PROMOTED计占额3，2 WAITLISTED及两条取消状态不计 | 5次真实HTTP报名及生产容量递补；CANCELLED/EVENT_INVALIDATED为明确SQL夹具，不是学生取消链路 |
| 5 P95与Epic3集成 | C原空报名详情5.8480ms；[本批非空100次](story25-nonempty/requests.jsonl)、[摘要](story25-nonempty/summary.json) | 非空P95=5.1591ms、失败0，七表快照一致。两轮分别报告，不把旧/新样本混为一组 |

本批非空性能为全新源码构建、真实Boot/MySQL8.4.13、实际V1–V9、学生数据库登录/Session，单目标活动、同机loopback串行100次，统一10秒超时。详情每次校验ID/容量/占额/余量/FULL。不是公网、并发负载、真实浏览器到Boot全链路或全部NFR。[前快照](story25-nonempty/before.json)与[后快照](story25-nonempty/after.json)完整有序记录相同。

首次运行只在构建阶段失败，原记录见[initial-build-failure](story25-nonempty/initial-build-failure/failure.json)。成功运行后独立清理曾发现本实例MySQL子进程，精确归属后已关闭、残留0；[最终清理](story25-nonempty/cleanup.json)及[原判断](story25-nonempty/cleanup-launcher-only-original.json)均保留。不覆盖失败，不重跑采样，不冒称原运行器清理检查已完整。

## 4. Story3.1 七条AC统一登记

| AC | 来源与范围 |
| --- | --- |
| 1 有名额有效报名 | PR33真实首次HTTP、PR53详情/报名页面及人数刷新；本批5次真实报名也验证当前主线接线 |
| 2 满额候补 | 既有报名事务/队列与动态位置、PR53候补展示；本批容量满后真实候补及容量递补准备 |
| 3 重复/恢复保护 | PR33首次幂等与原意图协议、PR49重报事务、PR53双Session同学生同请求及前端恢复保护 |
| 4 最后名额竞争 | [固定6a55d54的HTTP_LAST_PLACE](https://github.com/83985151/BMAD-Project/blob/6a55d547f354bfbd33f3f2639fbf00d850c1951b/docs/verification/C-registration-http-first/maven-output.txt#L83)，两学生一有效一候补；不是本批新执行 |
| 5 截止/关闭/取消 | 既有锁内时间与活动状态拒绝，PR46/50竞争、PR52/54关闭资格、PR53重报拒绝；活动取消统一失效由已完成2.8支撑 |
| 6 权限/回滚 | 真实Session/CSRF、严格JSON、本人隔离、投影失败整体回滚的既有HTTP/MySQL证据 |
| 7 合法重报 | PR49内部事务及PR53有效/候补重报、旧轮次保护、追加历史和请求关联。已主动取消记录由合法夹具准备，故事明确允许；真实学生取消→重报仍归3.3 |

集中入口：[C交付与AC映射](../../story31-registration-local-results.md)、[重报HTTP摘要](../C-registration-reapply-http/summary.json)、[前端修订摘要](../C-story31-frontend-fixes/summary.json)、[独立复核摘要](../C-story31-frontend-fixes/independent-review-summary.json)。10项HTTP、31项前端及补充5项按原执行归属引用，不能与历史42/49/14累加。本批未重跑这些专项。

用户转述的C整故事核对结论已登记，无新实现/补测缺口；正式工作流仍保留C作者、A评审。PR56合并后，B已完成2.5最终签认done，不再保留该依赖验收缺口。PR53已接受的接口和页面方案不重批、不重复向A逐项求确认；整故事最终验收与那次切片批准分开记录。不得因本批补证自动宣布Story3.1或完整NFR done。

## 5. 交付核对与后续范围

本批原始执行已获PR56正式复核并合并。2.4/2.5的B最终签认已登记，不再重复要求C重跑或重新评审原补证；3.1仅保留A整故事最终验收，不新增实现或补测要求。后续B环境交接和状态同步集中整理，不因单个说明文件另开PR。

旧2.6/2.7/2.8已分别随PR52/54/51合并并done；早期报告“状态增量待批准”保留原时点意义，不再作为当前阻断。真实学生取消、释放名额及取消递补归3.3/3.4；本人跨活动列表/历史页归3.2，名单/导出归3.5/3.6，Q-14真实学生计时按独立方案。没有新增共享接口或业务规则。

[manifest.json](manifest.json)针对共享文件原始字节，目录.gitattributes保留字节不转换换行。仅归档必要日志、摘要、脚本副本和受控数据，不包含口令、Cookie/CSRF、my.ini、数据库目录或JAR。脚本副本为实际执行证据，路径和依赖准备应按文档核对，不冒充通用开箱即用脚本。
