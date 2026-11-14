# Story2.8 B→C 脱敏验收证据

整理日期：2026-11-14（Asia/Shanghai）。整理人：谭园园，B。
固定主线：832b7ff0c4f2a284ab8427710729272e09d20a44（包含PR42、43、44）。

我将已执行的首组和R03/R04证据整理如下，请C先核对已有材料，暂不重复启动同组测试。Story2.8仍由B统筹，C复核报名模块，双方确认后由B统一登记。该包不代表C已签认，也不是完整27项联合验收通过。

## 1. 结论和计数

| 范围 | 实际结果 | 本次登记口径 |
| --- | --- | --- |
| S01成功取消 | 真实Boot、MySQL8.4.13、管理员Session/CSRF HTTP；活动及三条实际报名统一取消成功 | B执行PASS，待C复核证据 |
| Q01公开隐藏子项 | 同一次生产取消后，学生列表、搜索、分页无目标，公开详情404且与不存在相同，对照活动仍可见 | 子项B执行PASS；本人结果未验证，整个Q01仍BLOCKED |
| S03重复取消 | 不同合法原因、缺失及原If-Match均返回原结果；完整业务表快照无变化 | B执行PASS，待C复核；只覆盖当前生产适配器存在的重复分支，不替代S04 |
| R03容量先提交、取消后执行 | 精确活动PRIMARY等待；容量2→4，实际转正1条后随后统一失效；活动CANCELLED、无参与残留、EVENT_CANCEL共3条、queue77不变 | 已执行、上述断言通过；逐条版本/历史和完整请求关联快照缺口未闭环，标PARTIAL |
| R04取消先提交、容量后执行 | 精确活动PRIMARY等待；后方容量动作抛冲突；容量保持2，无PROMOTE，活动CANCELLED、无参与残留、EVENT_CANCEL共3条、queue77不变 | 已执行、上述断言通过；拒绝方完整零写入快照及逐条字段缺口未闭环，标PARTIAL |
| 启动前置检查 | 空库Boot自动V1–V9；旧取消报名残留拒绝启动且数据不变；缺registration_current拒绝启动，不静默建表 | 独立启动检查通过，不算新的27项业务用例 |

HTTP执行器为108项断言；服务测试为8个JUnit测试（包含C原6项及B追加2项，其中一个覆盖4个竞争方向）；另有19项Boot断言。它们不相加为135个验收用例，不与先前轮次或C本地重复执行累计。

**更正此前沟通口径：** “R03/R04已通过”应精确理解为执行器及已有断言通过，不代表手册每条字段断言已齐全。整理时发现竞争用例没有逐条版本、完整历史字段及完整请求关联快照，不能将S01非竞争证据代替这些缺口。请C先复核源测试的覆盖情况，再由B安排最小补证；目前不请求重跑整组。

## 2. 首组的逐条报名结果

S01目标活动1，对照活动2；全部是全新隔离库的合成数据，不对应真实用户。

| registration_id | 原状态 | round | version变化 | wait_seq | 取消后 |
| --- | --- | --- | --- | --- | --- |
| 1 | EFFECTIVE | 1 | 1→2 | NULL保持NULL | EVENT_INVALIDATED，追加1条EVENT_CANCEL |
| 2 | PROMOTED | 1 | 1→2 | 8保持8 | EVENT_INVALIDATED，追加1条EVENT_CANCEL |
| 3 | WAITLISTED | 3 | 7→8 | 9保持9 | EVENT_INVALIDATED，追加1条EVENT_CANCEL |
| 4 | 学生CANCELLED | 1 | 保持1 | NULL | 当前记录和既有历史不变 |
| 5 | 已EVENT_INVALIDATED | 1 | 保持1 | NULL | 当前记录和既有历史不变 |

新增三条历史的真实认证管理员均为隔离账号user_id=3，时间均为2026-11-13T16:59:06.200Z（北京时间2026-11-14 00:59:06.200），公开原因为“场地不可用 😀。”；from/to、原轮次、新版本、wait_seq逐条对应，executor_type/trigger_source均NULL。活动级取消审计恰1条，actor/时间/原因对应一致。原FIRST和REAPPLY请求全字段关联保持，queue.last_seq保持77，对照活动不变。

数据准备沿用PR44 C seed的方式，并扩充PR42要求的已失效样本、非初始轮次及历史样本；见source/c-fixture.sql。报名数据由隔离SQL测试夹具准备，不宣称学生报名HTTP或历史生成入口已验收；合成既有历史只用于“不改旧历史”的观察，不是生产审计记录。

## 3. R03/R04锁证据

同一真实数据库、不同物理连接和事务，使用生产容量/取消服务；认证为测试上下文SecurityContext，不是并发HTTP/Session测试。

| 用例 | 活动主键 | 持锁连接 | 等待连接 | 表/索引 | 放锁前证据 |
| --- | --- | --- | --- | --- | --- |
| R03 | 8 | 446 | 447 | club_event / PRIMARY | held GRANTED；requested WAITING；waiter未结束 |
| R04 | 9 | 505 | 506 | club_event / PRIMARY | held GRANTED；requested WAITING；waiter未结束 |

证据同时核对隔离schema、两端LOCK_DATA、RECORD类型，并反查交换连接及错误主键不能命中。不用固定sleep当锁证据。生产服务在原有同一数据源事务内参与，未安装空操作适配器。

请C优先阅读source/EventCancellationProductionMySqlTest.java.txt中的capacityClosureCancellationBothOrders方法。当前该方法核对了最终计数和状态，但没有完整逐条版本/请求关联断言；这正是PARTIAL的原因。

## 4. 文件索引

- results.json：执行与复核状态分开，R03/R04为PARTIAL，CFirstGroupEvidenceReceived=true。
- evidence/http-checks.json：108项HTTP/数据库断言、源码与JAR哈希，真实Session请求但不包含会话凭据。
- evidence/s01-before.json、s01-after.json：所有C当前/历史/请求/队列字段，活动和取消审计主要字段；数值及NULL标记按原MySQL输出保留为字符串。
- evidence/s01-new-histories.json：三条本次EVENT_CANCEL的结构化字段。
- evidence/s01-response-redacted.json：成功HTTP业务响应，资源快照token已删除；取消前快照保留业务字段。
- evidence/service-summary.json：最终8项服务测试、6条锁等待及源码哈希。本次交接重点使用其中R03/R04两条。
- evidence/r03-r04-lock-waits.json：R03/R04两条原始锁观测对象。
- evidence/services-maven.txt：最终服务测试Maven输出；绝对仓库/用户目录已替换，发布时统一文本换行及行尾空白。
- evidence/boot-checks.json、boot-run.log：19项启动/前置检查及清理结果。
- evidence/http-run.txt：最终HTTP轮次的PASS日志。
- source/*.txt：实际使用的本地测试源码及执行器，供审阅断言。是本地执行器副本，不是新生产入口；文件移动后不保证直接运行，C无需为了复核再次执行。
- source/c-fixture.sql：隔离测试夹具，不得直接用于日常库、共享库或生产数据治理。
- manifest.json：本目录文件的SHA256（不含manifest自身），采用Git blob原始字节；目录内.gitattributes禁用文本换行转换，C可核对传输完整性；其意义不是第三方签名或事先存在的证明。

## 5. 来源、清理及失败轮次

首组最终轮次：.local/story28-production-http/b6bb9ea34c6b。
服务最终轮次：.local/story28-service/.local/c-cancellation-tests/f0ed8fc01d76。
启动检查轮次：.local/story28-boot-preflight/c793163e9eed。
均基于同一832b7ff；服务只在本地副本追加测试，生产源码和V1–V9未修改。包内manifest只证明材料内容；HTTP汇总包含实际构建源码和JAR的哈希。

首个HTTP轮次58c33f34d697在中文SQL观察器筛选处失败，随后显式设置UTF-8，用新隔离实例重跑通过。失败日志保留在B本机，不算通过，也不与最终轮次累计。服务早一轮d2de1d6ca533在补强报名拒绝结果及快照断言前执行过，最终以f0ed8fc01d76为准，不累计。

三个最终执行器均报告本次进程退出及环境恢复；材料只保留原报告，不夸大为每一轮都另做了独立CIM查验。本次整理不启动任何业务测试、不重启数据库；不访问日常3307库。

材料已排除Cookie、CSRF、Authorization、账号口令、DPAPI凭据、实际数据库密码、JAR和数据库数据目录；仅保留合成业务样本、源码中的环境变量名和用于关联的本次数据库schema/连接ID。资源If-Match token也从成功响应中去除。

## 6. 请C复核及后续安排

1. 核对首组S01逐条字段及原请求、队列、学生取消、已失效记录的保持情况。
2. 核对R03/R04已有精确锁证据及最终结果断言；指出还缺的逐条字段和快照证据。不要以S01或纯计划用例替代竞争场景的缺口。
3. C首组证据已收到。请针对[C首组核对记录](C-first-evidence-review.md)补充中文原因字段的可核验UTF-8或HEX材料，优先提取原样本，暂不重跑整组；重复执行只作为交叉佐证，不增加用例数。
4. 等B统一确认缺口及分工后，再定向补证，暂不重跑完整R03/R04。

C已发布首组脱敏证据（固定提交8f5f12a633d745c38c120a0ff202cdb89eb57879），B已读取并做静态核对；其中数据库快照中文原因的逐字一致性仍需补证，见[C首组证据核对记录](C-first-evidence-review.md)。本材料不代表C已复核B的首组或R03/R04。Q01本人查询仍受PR33相关入口缺失阻塞，整个Q01与Story2.8不标完成；本包也不声称U01/U02、R07、所有权限输入和完整NFR已通过。

## 发布和复核状态

本次仅发布已执行的脱敏证据和源测试副本，不新增生产代码、迁移或故事状态修改。本次整理未运行新业务测试。source下文本副本仅用于审阅已执行的断言，不能将PARTIAL状态视为已补齐。C的首组入口：[固定提交摘要](https://github.com/83985151/BMAD-Project/blob/8f5f12a633d745c38c120a0ff202cdb89eb57879/docs/verification/C-story28-joint-first/SUMMARY.md)。


## 文本发布格式

共享副本统一为UTF-8/LF，并去除行尾空白和多余文件末尾空行，未改JSON业务值或断言内容。manifest的files校验发布后的Git blob字节；prePublicationHashes记录此格式转换前的副本SHA，便于对照原始本地文件。格式转换前的副本已按前述规则脱敏，不能把这些哈希冒称未经处理的全部原始运行字节。source/下源码只供审阅，原执行器保留在本地；不得用发布格式差异推断生产代码变化。
