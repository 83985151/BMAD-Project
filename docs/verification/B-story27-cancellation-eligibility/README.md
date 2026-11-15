# Story2.7 AC2 本人取消资格补缺

本轮针对 C 在 [PR52 的原评审](https://github.com/83985151/BMAD-Project/pull/52#issuecomment-6879745842)指出的具体缺口：实现可调用的本人取消资格判断，并提供执行证据。它不只是规则说明或活动关闭快照，也不执行学生取消写入。

**Story2.7 当前为 done**。C 已在 [PR54评审](https://github.com/83985151/BMAD-Project/pull/54#issuecomment-6888493879)复核7eb4aa0，结合既有证据确认done条件，并要求同步故事、sprint及当前说明；本PR仅状态文字增量待C核对批准，无需补测。Story2.6/2.8保持done，完整3.3/3.4与NFR不扩大。实现分支起点为PR52文档增量 `0adbba4e67d4c22f2d1ac3de7a8d0bb5caf4c64f`；PR52已合并（`eb50edb072964d7901c1d5abb8ad23f0eab6e1ee`），其当时的AC2缺口及本目录原始执行状态保留溯源。

## 实际执行

成功运行 `3cde7ac6c86e`：独立 MySQL **8.4.13**、随机数据库/端口、实际 V1–V9；全新源码构建，真实 Spring 事务代理、生产活动锁、报名仓储、关闭服务和新增报名决策。**11 项测试通过，0失败、0错误、0跳过**，4条指定连接/主键的真实锁等待记录。测试内部子断言不另计用例，重复运行不累计。未重跑旧120条贯通或完整旧专项。

初次 `e14f7b6e8217` 为9项中的8通过、1失败，失败在测试快照导出缺JavaTime模块；未当作成功发布。该失败原记录保留，修复后又补强独立复核发现的覆盖缺口，最终以本目录11项结果为准。每轮均使用自己的独立实例，不操作日常3307数据库。

```powershell
pwsh -NoProfile -File scripts/Test-StudentCancellationEligibility.ps1 -MySqlHome '<MySQL8.4程序目录>' -Offline
```

可用 `-MavenRepository` 指定已有缓存。Maven 同时使用项目 `-gs/-s`，不修改机器全局设置。运行器只复制当前后端源码及本专项测试到新目录，校验运行前后哈希，不从旧 target 拿报告；校验11项完整执行及结构化证据齐全后，仍需本轮实例退出、精确环境恢复和独立残留检查通过，才生成成功摘要。失败生成 failure.json，不发布成功摘要。

## AC2 的执行证据

| 场景 | 实际结论 |
| --- | --- |
| 本人 EFFECTIVE / PROMOTED / WAITLISTED，开放且未截止 | 各自取得取消资格，七表原值不变 |
| 真实负责人关闭后，同一三种本人状态 | 仍取得取消资格；同一活动真实新增报名决策含 REGISTRATION_CLOSED，七表不变 |
| 本人归属隔离 | 只有他人记录、本人其他活动记录、无本人记录不能取得该活动资格；本人CANCELLED/EVENT_INVALIDATED拒绝 |
| 服务器截止 | .987毫秒截止前1纳秒允许；等于、之后1纳秒/1毫秒拒绝；非UTC默认时区下仍按UTC毫秒判断，测试后恢复时区 |
| 活动状态 | 取消、待审核、驳回、未知生命周期，在关闭标志两种取值下均拒绝 |
| 社团停用 | 开放或关闭的已发布活动，未截止且本人参与时仍允许取消资格，不套用新增社团启用门禁 |
| 身份/事务边界 | 匿名、未认证token、伪造principal类型、负责人、管理员均拒绝；不存在活动及不兼容的只读/错误隔离外层事务失败且零业务写入 |
| 锁等待后重新判断 | 活动锁等待期间跨截止、活动取消或本人当前记录变为CANCELLED，等待者在持锁者提交后分别返回对应拒绝结果 |
| 外层事务持锁 | evaluate返回后调用方事务仍持有活动锁，另一真实连接在同一PRIMARY键等待，直到外层事务提交；支持未来同事务取消编排 |

关闭动作会合法更新活动flag；资格服务本身的允许、拒绝及异常路径均不写七张业务表。快照夹具包含非初始轮次/版本、原请求关联、既存历史和非零队列77；它们不冒充真实学生取消或完整生命周期历史。

## 共享入口

- [summary.json](summary.json)：执行时状态、完整源码/脚本/JAR摘要、原始证据哈希和清理结论；执行时2.7为in-progress，不因后续送审改写。
- [test-cases.json](test-cases.json)：11个JUnit方法及结果；[test-log.txt](test-log.txt)、[build-log.txt](build-log.txt)：原始测试/全新构建日志。
- [eligibility-results.json](eligibility-results.json)：资格、内部原因、可信学生、当前本人状态、关闭标记、截止及评估时间；等待结果按scenario/eventId与精确锁证明绑定。
- [lock-waits.json](lock-waits.json)：4条指定等待连接、持锁连接、活动PRIMARY主键、WAITING/GRANTED及反向/错误键排除证明。
- [closure-snapshots.json](closure-snapshots.json)：三种参与状态对应的真实关闭前后七表快照，报名/请求/历史/队列不变。
- [service.java.txt](service.java.txt)、[test.java.txt](test.java.txt)、[runner.ps1.txt](runner.ps1.txt)：与成功运行绑定的实现、测试和脚本字节副本；[manifest.json](manifest.json)为共享材料字节哈希。

私有原始运行目录 `.local/story27-cancellation-eligibility/3cde7ac6c86e` 保留原 XML；共享 testcase 摘要从该 XML 提取，原 XML SHA256 由执行摘要绑定，不分享其整份环境属性。包内只有业务表与非秘密身份ID，不分享账号密码、Cookie或CSRF。

## 范围及后续调用

本服务是内部只读资格判断，不提供HTTP，不验证真实Session/CSRF，不执行取消、释放名额、取消历史、幂等协议或递补。可信SecurityContext是测试输入，不能冒充数据库学生登录HTTP。完整接口/页面与实际写入仍由3.3/3.4交付；本轮不修改V1–V9。

调用契约见[本人取消资格服务](../../design/student-cancellation-eligibility.md)。独立调用结束后锁会释放，结果不得缓存成未来取消许可；未来写入必须在同一事务内重新调用，后续额外等锁仍需按已有规则重检状态及服务器时间。C 的正式签认未完成前不将整个2.7标done；现有关闭/公开查询/并发证据直接复用，不再次重复执行。
