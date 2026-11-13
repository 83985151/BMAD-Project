# Story2.8 生产取消失效联调手册（B交接，EVENT_CANCEL规则已由A确认）

日期：2026-11-13。编写人：谭园园（B）。规则已按A对PR42的正式决定同步；本次仅准备执行材料，所有生产联调用例均为NOT_RUN，不代表C生产适配器已接入或联调已经执行。

固定基线：main `80250f6ff0142410b867e45baa0ab6902af1fce0`，已包含PR37/38/39；PR38获准实现head为`270b95c99e605fb5439775220fda6c2d8b71d5f1`。本手册只补协作交接，不改故事状态。该固定基线不含PR40；执行前重新固定C取消失效实现、相关PR实际集成状态及届时验证提交，不把分支准备当作已集成能力。

## 0. A已确认的EVENT_CANCEL规则

来源：[C在PR38的取消失效准备说明](https://github.com/83985151/BMAD-Project/pull/38#issuecomment-6851343409)。C报告6项逻辑及MySQL测试通过，尚未注册生产适配器；本次手册未取得或复跑其未推送的取消实现，不把报告转记为B独立测试。

依据[A对PR42的正式评审决定](https://github.com/83985151/BMAD-Project/pull/42)，以下规则已经确认，不再列为待决：

1. 对当前EFFECTIVE、PROMOTED、WAITLISTED且实际发生转换的每条记录，更新为EVENT_INVALIDATED，version_no恰加1；保留registration_id、round_no、wait_seq，不修改registration_request及原REGISTER关联。恰追加一条EVENT_CANCEL历史，前后状态、版本、真实管理员、同一次取消传入的服务器UTC毫秒时间和公开原因按第4节映射保存。同活动取消事务整体提交或回滚；不递补、不新建轮次、不改既有历史或请求关联。
2. 学生主动取消CANCELLED及已经EVENT_INVALIDATED的记录原样保留。任何无实际状态变化的记录都不增版本、不追加历史。
3. EVENT_CANCEL不新增、不填写executor_type或trigger_source；在V9存在时两列均为NULL。使用V4已有operator_user_id、occurred_at、reason；V8继续记录活动级正式取消审计。不使用SYSTEM、CAPACITY_INCREASE或STUDENT_CANCEL冒充取消来源。

不需要V10，不新增迁移。V4的EVENT_CANCEL/EVENT_INVALIDATED、V8活动审计及PR40分配的V9结构化PROMOTE审计足以表达规则；V1–V9均不得回写或修改。V9的结构化字段仅按PROMOTE协议使用，不能直接套用于EVENT_CANCEL。

A已确认且无需重问的部分：[取消契约](../design/event-cancellation-contract.md)：V8正式分配；旧CANCELLED不虚构回填，允许无V8 cancellation detail；残留有效/转正/候补在C生产适配器启用前只读检查并独立治理。其他库旧数据是否为0不再阻断B准备PR。

下面S/R/F等用例已具备A确认的断言，但C生产实现和集成提交仍需固定；未执行继续保持NOT_RUN，依赖缺失时记BLOCKED。规则确认不等于生产验证通过；本次文档同步不提前执行27项联调。

## 1. 进入条件与分工

- B负责活动、取消审计、管理员页面/接口；C负责报名当前记录与历史、生产失效服务及本人结果；A负责学生活动公开查询。B不直接建立或修改C生产报名记录。
- 必须使用新建的隔离MySQL测试库和测试账号。主机/端口/库名需与日常库区分，不能直接运行日常启动配置。不要复制Cookie、CSRF token或密码到结果文件。
- 当前main已有B取消准备代码；C尚未注册生产取消失效适配器，首次取消仍409零写入。生产验收必须在获准B/C实现的集成检出执行，不能用本手册替代生产实现。
- V8已由A正式分配给Story2.8，位于正常Flyway目录，启动会执行至配置库。V9分配给PR40容量协作审计扩展；执行时记录其实际集成状态。A明确EVENT_CANCEL不需要V10、不新增迁移，V1–V9均不回写。
- B现有端口：EventCancellationRegistrationPort.invalidate(eventId, actorUserId, cancelledAt, publicReason)。必须唯一完整生产实现，加入B同数据源、同物理连接、非只读READ_COMMITTED事务。禁止REQUIRES_NEW、异步提交或空操作适配器。
- C应提供：实现提交、实际锁序、第4节已确认字段映射的实现对应、异常传播方式、测试夹具入口。实际版本/历史须逐条符合A已确认规则，不能把PR37容量PROMOTE规则直接当作EVENT_CANCEL规则。
- 缺生产适配器时只验证门禁场景；其余标BLOCKED。已有B测试适配器只写cancellation_fixture等夹具表，不能算C生产表验收。

如需复现B已有准备验证，在含PR38的隔离检出根目录运行以下命令；MySQLHome替换为本机MySQL8.4程序目录。这两个脚本不是C生产联调执行器，本轮也未重新运行：

```powershell
./scripts/Test-EventCancellation.ps1 -MySqlHome '<MySQL8.4程序目录>' -Offline
./scripts/Test-EventCancellationHttp.ps1 -MySqlHome '<MySQL8.4程序目录>' -Offline
```

脚本通过项目配置同时指定Maven的-gs/-s；HTTP脚本要求PowerShell7.5。缺少离线依赖时如实记录构建失败，不能拿旧结果替代本次执行。

## 2. 数据清单（每个用例独立活动）

账号：ADMIN-1、ADMIN-2、甲社团负责人、乙社团负责人、学生S1–S7。账号由现有初始化流程建立，使用正式ADMIN/CLUB_MANAGER/STUDENT角色。B经活动创建/审核服务准备活动，C用实际报名服务或其测试源码夹具准备报名；若对应服务未实现，记录夹具方式及缺口，不冒称业务HTTP成功。

| 活动标签 | 前置状态 | 用途 |
| --- | --- | --- |
| MIXED | PUBLISHED，开放，未来截止，容量2；S1 EFFECTIVE、S2 PROMOTED、S3 WAITLISTED、S4 CANCELLED、S7 EVENT_INVALIDATED | 三条实际失效；学生主动取消及已失效原样保留；两名占额，不能容量1却有两名有效 |
| EMPTY | PUBLISHED，无报名 | 空集合处理；仍必须经过完整生产适配器 |
| CLOSED | PUBLISHED，registration_closed=true；有效/候补样本 | 关闭不阻止管理员取消 |
| EXPIRED | PUBLISHED，服务器时间已过deadline；保留已有报名 | 截止不阻止管理员取消，不借此允许学生取消 |
| DISABLED-CLUB | PUBLISHED，所属社团软停用；保留已有报名 | 社团停用不阻止管理员取消 |
| PENDING / REJECTED | 分别PENDING_REVIEW/REJECTED | 非法生命周期拒绝 |
| CONTROL | 另一活动，有报名/历史 | 证明取消没有串活动写入 |
| FAULT-1…5 | 分别复制MIXED的业务前置，不复用已取消记录 | 分阶段故障与回滚 |
| RACE-1…6 | 独立PUBLISHED活动 | 与报名、容量、关闭的双向争锁 |
| RACE-7A / RACE-7B | 各自独立PUBLISHED活动，复制MIXED前置；两个真实ACTIVE管理员及独立Session/CSRF、数据库连接 | R07先ADMIN-1后ADMIN-2，再交换持锁顺序；不得复用已取消活动冒充并发 |

S2须有可追溯PROMOTE历史，S4须有独立STUDENT_CANCEL历史及不同原因，S7须有既有EVENT_CANCEL历史和不同历史原因。保留MIXED各记录原REGISTER关联及queue.last_seq。S5用于后续新报名拒绝，S6用于跨用户本人查询拒绝。记录每人的registration_id、round_no、version_no、wait_seq和历史ID集合，不预设数据库自增ID。

S7为验证已失效记录不重复处理的C测试夹具，不代表允许恢复活动；不得通过把已取消活动恢复PUBLISHED来准备数据，也不能冒称该夹具由完整生产流程产生。

R07准备：两名管理员必须为不同user_id，各自先GET同一个尚未取消活动取得当时相同cancellationToken，准备不同合法公开原因甲/乙。用测试源码同步点在第一方取得活动锁后暂停，再启动第二方真实取消调用并精确观测其同主键等待；不在生产开放故障/暂停入口。RACE-7A由ADMIN-1先持锁，RACE-7B由ADMIN-2先持锁。每次保存双方请求、可信身份、原token、原因和取消前全表快照，但不记录Cookie/CSRF。释放第一方后，后者应只读返回胜出结果；胜出管理员/同一取消时间/原原因一致。三条实际失效各只产生一次版本+1及一条EVENT_CANCEL，活动级审计恰一条；S4、S7、原历史、请求关联和队列不变，不能产生第二份取消历史或覆盖原原因。

如果构造PROMOTED需要尚未实现的C流程，可由C测试夹具构造V4一致记录；此时只证明取消消费真实表的能力，不证明递补服务已完成。

## 3. 请求与观察方法

1. 执行前记录构建源码SHA、Flyway清单、MySQL版本及实际适配器Bean类型/数量。不要仅按源码搜索判断运行时唯一性。
2. 使用独立浏览器会话分别登录管理员和学生。直接HTTP验证时用真实登录流程：先GET /api/auth/csrf，再POST /api/auth/login，登录后重新获取CSRF；让Cookie容器处理Session更新。写操作继续携带X-CSRF-TOKEN。
3. 管理员GET /api/admin/event-cancellations/{eventId}，保存返回的cancellationToken；If-Match必须原样携带，包括双引号。请求体只含reason。
4. 请求示例（ID和token由实际GET取得；示例不含凭据）：

```http
POST /api/admin/event-cancellations/{eventId}/cancel
Content-Type: application/json
If-Match: "<实际cancellationToken>"
X-CSRF-TOKEN: <当前会话令牌>

{"reason":"　场地不可用，活动取消。　"}
```

5. 操作前后在所有测试事务结束后，用同一只读观察方式运行event-cancellation-integration-snapshot.sql并保存结果。该文件只有会话变量赋值及SELECT，不负责数据准备。若有其他并发测试写同一活动，应独立隔离，否则不能用差异断言回滚。
6. 验证对外结果和数据库结果必须同时成立；仅看到HTTP成功、响应JSON或活动变CANCELLED不足以判PASS。

## 4. 执行用例

| ID | 操作步骤 | 核对结果 | 执行条件 |
| --- | --- | --- | --- |
| G01 | 无适配器，读新token后取消MIXED | 409 EVENT_CANCELLATION_DEPENDENCY_NOT_READY；活动/C当前/C历史/请求关联/队列/B审计均不变 | B现有拒绝链路；生产表观察需隔离库 |
| G02 | 测试配置注册两个适配器，再同样请求 | 同G01；测试配置不得进入生产 | 测试环境 |
| S01 | 唯一完整生产适配器，取消MIXED | 200，活动CANCELLED；S1/S2/S3各转EVENT_INVALIDATED、version_no恰+1且各追加1条第4节映射的EVENT_CANCEL；ID/round/wait_seq及请求关联保留；S4/S7及旧历史原样；B取消审计恰1条；不递补、不新增PROMOTE | C接入后 |
| S02 | 分别取消EMPTY/CLOSED/EXPIRED/DISABLED-CLUB | 各自成功且无残留有效/候补；关闭、截止、社团停用不变成额外管理员取消禁令 | C接入后 |
| S03 | S01成功后，以不同合法reason和旧/缺失If-Match重复取消 | 返回原取消结果/原reason/原actor/time；所有表只读不变；重复仍需ADMIN及合法reason | C接入后 |
| S04 | 在测试配置中移除C，再对已取消活动合法重复请求 | 仍只读返回原结果；不得因此允许未取消活动首次写入 | C接入后形成真实已取消样本 |
| V01 | 原因空白、1001码点、非法类型、额外字段、重复reason键、尾随JSON | 输入拒绝且零写入；空白先按Unicode规则处理 | B链路可单独验证 |
| V02 | 合法1/1000码点，含补充平面字符、首尾Unicode空白 | Unicode码点计数与库/页面往返正确；不得按UTF-16长度误拒绝 | 成功写入需C |
| A01 | 匿名/学生/负责人调用GET队列、GET详情和POST | 匿名按认证层401；非ADMIN403；写请求应先带有效CSRF以单独检验角色；数据库不变 | B真实HTTP |
| A02 | ADMIN缺CSRF、旧Session已被撤销、请求体伪造actor/状态 | CSRF请求拒绝；已撤销身份按既有安全契约401；额外字段拒绝；零写入 | B真实HTTP |
| A03 | PENDING/REJECTED、已发布活动缺失/过期If-Match | 非法状态/快照409且零写入；每次从未取消样本开始 | B链路 |
| Q01 | 学生查列表/搜索与公开详情，再看本人报名 | 列表/搜索无该活动，公开详情404；本人显示活动取消/失效/公开原因；不泄露内部审核意见 | A/C查询接入后 |
| Q02 | S6读取S1本人记录，负责人跨社团读取 | 按各查询契约拒绝；不为了展示原因恢复公开详情或暴露他人报名 | 相关查询实现后 |
| U01 | 事务已提交但响应丢失，或等待超时而提交结果尚不确定 | 界面提示结果待核实，不自动重放；显式读取权威结果，已提交的数据不能因响应丢失回滚 | C成功链路+测试代理 |
| U02 | 旧请求未结束时登出/重登同账号，再放旧响应 | 旧响应不污染新会话页面，不以旧401清掉新身份；恢复标记清理与当前权威结果一致 | B页面及真实链路 |

### S01/C接入逐记录字段映射（A已确认）

| 对象/字段 | 实际发生EFFECTIVE/PROMOTED/WAITLISTED→EVENT_INVALIDATED时的断言 |
| --- | --- |
| registration_current.state | EVENT_INVALIDATED |
| registration_current.version_no | 变更前版本恰+1 |
| registration_id / round_no / wait_seq | 与变更前逐值相同；原NULL保持NULL |
| registration_request | 原有每行和REGISTER轮次关联完全不变，无新增、删除或改写 |
| registration_history行数 | 每条实际转换恰追加1条；所有既有历史行原样保留 |
| action / from_state / to_state | EVENT_CANCEL / 该条原状态 / EVENT_INVALIDATED |
| round_no / version_after | 原round_no / 本次递增后的version_no |
| operator_user_id | 传入actorUserId，对应本次真实已认证管理员 |
| occurred_at | 传入cancelledAt，同一次取消的同一服务器UTC毫秒时间，不逐行另取now |
| reason | 传入publicReason，即本次公开取消原因 |
| executor_type / trigger_source | V9字段存在时两者均NULL；无结构化取消编码，不套PROMOTE协议 |

原CANCELLED、原EVENT_INVALIDATED和任何无状态变化记录逐字段不变，版本及历史均不增加。queue.last_seq不推进、不重置，不新建轮次、不递补。B活动级event_cancellation_history恰一条，actor/时间/公开原因与本次C历史一致，取消前快照保持真实。所有断言在同一取消事务整体提交后检查，不能只检查总数或HTTP200。

## 5. 故障回滚（必须检查真实C表）

用例F01–F05分别使用FAULT-1…5。用测试源码注入，不在生产添加远程故障开关：

| ID | 注入位置 |
| --- | --- |
| F01 | 活动UPDATE之后，事务提交前 |
| F02 | C部分当前记录更新之后，事务提交前 |
| F03 | C当前状态/版本及EVENT_CANCEL历史写入之后，事务提交前 |
| F04 | B活动级取消审计写入之后，事务提交前 |
| F05 | 事务提交前的最终权威结果读取抛出异常；仅验证该读取失败导致整体回滚 |

每次：保存before → 启用一个故障点 → 执行取消 → 等事务确定结束 → 保存after。已确认回滚的情形应逐行等于before：活动字段、registration_current、原registration_history、registration_request、registration_queue、B取消审计。不能只比较行数。自增ID序列出现空洞不算业务部分提交；不要求回退AUTO_INCREMENT。

对S1/S2/S3逐条确认state恢复原值、version_no没有留下+1、ID/round_no/wait_seq不变，不能留下EVENT_CANCEL历史；S4/S7原样保留。所有既有历史/请求关联/队列与活动级审计均等于before。失败不得保留第4节任何部分提交结果，也不得产生PROMOTE。

F05不注入提交后响应丢失，也不声称可以回滚已提交事务。响应传输中断、超时或提交结果不确定归U01，先读取数据库/权威结果判定；若已提交，保持提交结果并按幂等规则核实，不能强行断言回滚。不要吞掉C异常后仍返回成功。

## 6. 真实并发（不用sleep猜锁顺序）

| ID | 先持有同一活动主键锁的一方 | 再启动的一方 | 提交后结果 |
| --- | --- | --- | --- |
| R01 | 首次报名生产事务 | 管理员取消 | 报名先合法提交，再被取消统一失效 |
| R02 | 管理员取消 | 首次报名生产事务 | 取消先提交，新报名拒绝且不留下新轮次/历史 |
| R03 | 容量调整生产事务 | 管理员取消 | 容量调整若先合法提交，其转正结果也被随后取消失效 |
| R04 | 管理员取消 | 容量调整 | 取消提交后容量动作拒绝，不产生递补 |
| R05 | 手动关闭 | 管理员取消 | 先关闭后仍可取消 |
| R06 | 管理员取消 | 手动关闭 | 不恢复或覆盖取消，不留下关闭成功造成的状态倒退 |
| R07 | ADMIN-1以原因甲取消 | ADMIN-2以原因乙取消 | 恰一条B取消审计；后者返回胜出原结果，不能覆盖原因 |

双方使用真实服务、独立连接及事务。放锁前保存performance_schema的等待方/持有方连接ID、club_event、PRIMARY、目标主键和WAITING/GRANTED证据。没有精确等待证据的执行不能记为并发验收通过。额外报名锁的次序也要与C生产报名/递补/失效服务核对；不得制造反向锁序。

## 7. 证据与结束条件

复制event-cancellation-integration-results.template.json，为每个ID填写PASS/FAIL/BLOCKED/NOT_RUN、命令/动作、实际结果、before/after与锁证据路径及SHA。只有实际执行并满足断言才记PASS；B旧夹具记录放existingEvidence，不能记进生产通过计数。连接URL隐去凭据，不保存Cookie、CSRF或完整登录响应。

结束时关闭本次应用和MySQL实例，独立按PID/启动时间/程序路径检查无本次进程残留，精确恢复原环境变量；不只信任Process句柄或端口。清理失败不得记整轮成功，原始业务结果和清理错误分开保留。

本手册暂不要求提前实现名单/Excel或完整NFR；它们保持后续故事边界。S/Q/R等所需生产能力缺失时如实BLOCKED，不能为了通过注入空适配器。A已确认无需新迁移；C生产适配器按此规则复核、生产失效/本人结果/A查询以及所需联合验收未闭环前，完整Story2.8继续in-progress。


## 配套材料与已完成的独立验证边界

- [只读快照SQL](event-cancellation-integration-snapshot.sql)。
- [27项未执行结果模板](event-cancellation-integration-results.template.json)。模板不是测试报告，不填入旧运行通过数。
- B已在80250f6上独立验证真实Session HTTP+隔离MySQL下的取消状态公开查询隐藏；取消状态由活动SQL夹具建立，未证明C生产失效或本人结果。因此Q01仍需完整新链路验收，不能在模板中直接标PASS。
- PR40容量服务与活动取消失效服务分开；容量适配器就绪不代表EventCancellationRegistrationPort已就绪。
