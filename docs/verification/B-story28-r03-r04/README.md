# B：R03/R04 容量与取消竞争补证

我在 PR45 合并基线 `889d2a3106130657631090c0d4d5689ea9c6921c` 上增加两项定向测试，补齐此前 PARTIAL 证据中的逐条版本、完整历史、请求关联和容量拒绝零写入检查。生产代码及 V1–V9 未修改；旧 PR45 证据保留原样。

2026-11-14 最终隔离轮次 `c80ec4fa4b99`：2 项通过，0 失败、0 错误、0 跳过。执行结果为 PASS，C 复核为 PENDING_C，完整 Story2.8 仍为 in-progress。早先调试执行不累加用例数量。

## 场景与结果

| 场景 | 实际写服务顺序 | 验证结果 |
| --- | --- | --- |
| R03 | 容量事务先执行并提交，取消事务等待活动锁后继续 | 容量 2→4；候补先 PROMOTED（v7→v8），再 EVENT_INVALIDATED（v8→v9），对应两条历史按顺序追加；其他实际失效记录 v7→v8 |
| R04 | 取消事务先执行并提交，容量事务等待活动锁后继续 | 容量返回 EVENT_CAPACITY_CONFLICT；相对取消完成后的七表快照完全一致，容量仍为 2，无新增 PROMOTE |

两组均使用 round_no=3、version_no=7 的非初始数据，包含 EFFECTIVE、PROMOTED、WAITLISTED、学生 CANCELLED 和既有 EVENT_INVALIDATED；队列高水位为 77。逐条比较原报名 ID、轮次、wait_seq、注册时间及完整旧历史；未发生转换的报名保留原状态和版本。所有 registration_request 字段及二进制 request_id 的 HEX 原样保留，非零队列不变。

每条实际失效恰追加一条 EVENT_CANCEL 历史，校验前后状态、version_after、真实管理员、同一传入服务端 UTC 毫秒时间及公开原因；executor_type、trigger_source 均为 NULL。活动级 CANCEL 审计恰一条，逐字段核对操作者、时间和原因。

七表包括 club_event、event_review_history、event_cancellation_history、registration_current、registration_history、registration_request、registration_queue。R04 对全部行和全部列进行零写入比较，比较在证据脱敏前完成。

## 精确锁证据及测试边界

| 场景 | 活动 PRIMARY 键 | 阻塞连接 | 等待连接 |
| --- | --- | --- | --- |
| R03 | 1 | 80 | 81 |
| R04 | 2 | 153 | 154 |

独立 READ_COMMITTED 事务调用真实容量和取消写服务。持锁方没有手工预加锁，等待方直接调用写服务。performance_schema 观测确认 club_event PRIMARY 同一记录的 GRANTED→WAITING 依赖发生在持锁事务提交前，且等待 Future 尚未完成；另验证错误连接及错误主键不能通过匹配。

R03 为使取消请求匹配容量更新后的快照，由持锁事务在扩容后取得取消 token 并交给等待线程。这是服务层白盒测试安排，不表示 HTTP 客户端能读取其他事务尚未提交的数据。身份使用测试 SecurityContext，不能作为真实 Session/CSRF 或 HTTP 并发验收证据。

## 文件索引及复跑

- [R03.json](R03.json)、[R04.json](R04.json)：各阶段完整业务快照、锁依赖及断言范围。
- [summary.json](summary.json)：最终测试数量、测试前后源文件 SHA256、清理及环境恢复结果。
- [results.json](results.json)：执行结果与 C 复核状态分列。
- [maven-output.txt](maven-output.txt)：最终执行输出，共两项测试。
- [manifest.json](manifest.json)：本目录已发布文件的 SHA256（不包含清单自身）。

新增测试为 `backend/src/test/java/cn/edu/club/event/EventCancellationCapacityRaceMySqlTest.java`，复用 C 的配置、夹具和锁观测工具，不继承其原测试，因此不会顺带执行原有用例。复跑命令：

```powershell
pwsh -File scripts/Test-EventCancellationCapacityRace.ps1 -MySqlHome '<本机 MySQL 8.4 安装目录>' -Offline
```

执行器创建随机端口和独立数据目录，使用项目 Maven -gs/-s 配置，仅执行新测试类。源文件测试前后 SHA256 一致，隔离实例已停止，环境已恢复，独立进程检查残留为 0。基线 SHA 指生产代码基线；本次新增测试和脚本的执行时字节以 summary 的 verificationSources 固定，不能把它们误认为已经包含在基线提交中。

结构化证据由 Java 直接写入 UTF-8 文件，校验无 U+FFFD。公开副本仅将嵌套活动快照字符串替换为 REDACTED 标记（避免暴露资源 token），本机路径在日志和摘要中脱敏；Maven 控制台中的解码损失替换为 [console-decoding-loss]，中文逐字核验仅依据直接写入的结构化 JSON；完整请求字段不删减。原始本地运行目录保留不改。发布文本统一 UTF-8/LF，清单记录发布字节。

独立源码复核发现最初的手工预锁和 R03 先读后写会削弱对写服务锁竞争的证明；已去除并完成上述最终复跑，复核确认该问题关闭。此复核不替代 C 的正式签认。

本补证不宣称完整 Q01、本人查询、真实 HTTP 并发或其他联合验收项通过，也不改变 C 首组材料仍需单独核对的范围。请 C 重点复核本轮报名状态、版本、历史、请求及队列断言后，再由 B 统一登记联合验收结果。

## 对应 C 在 PR44 的最小补证要求

R03 的 before、afterFirstAction、afterBothTransactions 分别对应扩容前、转正后、取消后；R04 的 rejectedCapacityCode 固定为 EVENT_CAPACITY_CONFLICT，并完整对照取消提交后与容量拒绝后的七表快照。上述新增执行不与旧 PARTIAL 轮次累加计数。

中文原因使用新隔离样本“容量与取消竞争，公开原因😀”。测试从 JDBC 读取并逐字断言活动公开原因、活动取消审计原因及每条新增 EVENT_CANCEL 历史原因均与传入字符串一致；对应最终快照直接写入 UTF-8 JSON，未经过控制台转码。该结果证明本轮新样本的数据库原因一致性，不能恢复 C 原快照中已经丢失的字符，也不能追认原样本逐字一致性。原样本缺少可靠原库凭据的事实继续保留，不据此认定数据库损坏；本轮作为定向替代证据提交 C 复核，不重跑首组整组验收。
