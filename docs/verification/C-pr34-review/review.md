# C｜PR #34 独立评审｜Story 2.6 容量调整 B 侧准备

日期：2026-11-12。仅本地审查及证据保存；没有发布评论、评审、Approve、PR、提交、推送或合并，没有修改 B 业务代码、故事或冲刺状态。

## 基线与材料

- PR：https://github.com/83985151/BMAD-Project/pull/34
- 固定 head：`c03922328acc671e9cbd307d20e0649efca2f3f3`；base：`06c89434c58ef875a94649c9952c6b20123a517e`。
- 指定 Clash 7890、Git HTTP/1.1 fetch 后，认证只读 GitHub REST 读取当前 PR 描述、普通评论、正式评审和代码行评论（含分页逻辑）：open、非 draft、未合并，三类讨论均为 0。结束前再次核实 head 未变。原始选取元数据见 [PR 快照](pr-snapshot.json)。没有以历史 c039223 代替本次读取。
- 增量 29 文件，2409 行新增、35 行删除；独立 detached 工作区 `review-pr34-capacity`，ASCII 别名 `F:/BMAD-PR34-review`。原报名、性能及 PR35 证据工作区不切换、不覆盖。
- 读取 AGENTS.md、GIT_WORKFLOW.md、project-context.md、规划目录分工.md、confirmed-business-rules.md（BR-01/02/03/04/06、Q-11、2026-11-11 容量补充）、Story 2.6、容量调整方案、报名契约、spec-2-6-capacity-adjustment-preparation.md、作者验证 MD/JSON 及实际差异。旧规划中的“尚无入口/未推送”按其后续历史接续解释。
- 采用已安装 bmad-code-review 的盲审、边界、验证缺口和验收约束审阅并由 C 逐项核验；遵守用户限定，不改故事文件、不标 done、不代替 B 修复。

## 结论与具体核对

**未发现阻止本准备切片合并的确定问题。建议仅就 PR34 的 B 侧准备交付选择 Approve；这不是完整 Story 2.6 或 C 生产联调验收。** 后续 head 改变需复核新增差异。

| 核对项 | 实际依据与结论 |
| --- | --- |
| 无适配器默认拒绝 | EventCapacityService.java:35、50–53、65–69：只有唯一端口才 ready；缺失/歧义时人数和剩余为 null，不是 0，PATCH 包括同容量 no-op 均在写入前拒绝。MySQL `unavailableAndAmbiguousAdaptersNeverWriteEvenWithActualRegistrations` 使用实际 PROMOTED 记录验证；NotReadyMvcTest 验证真实 Spring 上下文缺 bean。 |
| 权限和实时归属 | EventCapacityService.java:37–43、55–64：A 统一角色为 CLUB_MANAGER；先活动，再 ClubService.lockMembership 的稳定用户/归属/社团锁；先同社团隐藏越权，再停用检查，最后读取时间。MVC 真实安全过滤链覆盖匿名、学生/管理员、CSRF、外社团、不合法 ID；不是只隐藏页面按钮。BR-09 已通过过滤器的在途请求边界不扩大为立即中断承诺。 |
| 状态、截止与关闭 | :60–73：仅 PUBLISHED 且锁后 now<deadline；待审核、驳回、取消、未知拒绝；等于/超过截止拒绝。关闭后截止前仍允许调额，但不调用递补且只更新 capacity，不清关闭标记、不重开。缩容不清退，正整数范围沿 INT，不能低于最新 EFFECTIVE+PROMOTED。 |
| 事务和活动锁 | EventCapacityService 类级 READ_COMMITTED、rollbackFor Exception；EventCreationRepository.java:49–65 同时检查事务绑定、非只读、事务隔离和实际连接 autoCommit/isolation。events.lock 使用 club_event 主键 FOR UPDATE，与 B 活动锁入口及 C 既有报名锁目标一致；活动锁保持至外层提交/回滚。测试适配器使用相同 JdbcTemplate/DataSource，真实 SQL 后抛错能回滚活动、当前报名和追加历史。未来 C 实现仍须另证同连接，接口注释不能替代验证。 |
| 协作端口 | RegistrationCapacitySupport.java:5–16 定义候选 occupied/promoteWaitlisted，统计含 EFFECTIVE、PROMOTED，不含候补/取消/历史；同数据源同事务、禁止 REQUIRES_NEW/异步/独立连接。B 修改容量后仅开放期扩容调用，传所需锁后取得的 UTC 毫秒 decisionTime。C 读取最新容量，依既有持久队列处理并保持轮次/历史，返回实际递补人数。Service :74–83 验证非负/空位上限、活动其他字段不变及最终占额=原占额+递补数；异常整体回滚。 |
| 测试夹具边界 | EventCapacityMySqlTest.java:95–116 为 test-only adapter，以真实 V4 SQL 统计/递补/追加历史；并发“报名”、关闭/取消状态准备是 SQL 夹具，并未调用 C 的生产 RegistrationWriteService，也不存在真实生产递补服务。不能将其称真实报名/递补完整集成。候补最终 DTO/方法落地、version/历史/系统操作者语义及队列细节由 C 后续实施并经评审。 |
| 前端旧快照与未知结果 | EventCapacity.vue:22–42、53–83：409 或未知先 GET 核实，显式采用快照保留输入，再次确认才 PATCH；不自动重放。15 秒超时保留按用户+活动隔离的恢复标记；代次、卸载、身份/活动切换保护迟到响应。EventCreation.vue 的容量更新合并已显示审核意见；App 定向验证当前 CSRF/If-Match 透传及会话过期处理。 |
| 变更保护 | V1–V7、C 生产 registration、A 学生列表/详情源码相对 base 无变更；无新迁移。作者 JSON pr32Sync 的 9 个源码 SHA-256 全部匹配本次工作副本。Git blob 为 LF、Windows工作副本/前端导出为 CRLF，独立摘要分别记录两种哈希，不混用原始字节口径。 |

## C 本次实际执行

先完整阅读 Test-EventCapacity.ps1 和本地工具辅助函数：随机空闲端口、随机独立数据目录/库/凭据，初始化后在改账号前核验 @@datadir，业务账号仅本库，观测账号仅三张 performance_schema 表；finally 按自身进程句柄关闭并恢复入口环境。所有 MySQL 操作只针对新隔离实例，不操作日常库。

```powershell
./scripts/Test-EventCapacity.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4' -Offline
# 脚本内部：mvn.cmd --batch-mode --no-transfer-progress -gs <项目settings> -s <同一settings> -o -Dtest=EventCapacity*Test test
# git archive 固定 head 的 frontend 至独立 ASCII 目录后：
npm ci --offline
npm test -- src/components/EventCapacity.test.js src/components/EventCreation.test.js src/event-app.test.js
npm run build
./scripts/Test-ProcessEnvironmentRestore.ps1
```

| 本轮独立执行 | 实际结果 |
| --- | --- |
| 容量定向后端 | 23 通过，失败/错误/跳过均 0；MySQL 12、MVC 10、无适配器上下文 MVC 1；BUILD SUCCESS，完整脚本退出 0 |
| 精确锁等待 | 8 条全部通过；双方 connection、schema/table、PRIMARY/RECORD、双方 key、WAITING/GRANTED、放锁前 Future 未结束，反向连接/错误 key 不能匹配 |
| 受影响前端 | 3 文件 55 通过：容量组件 26、负责人父组件 20、App 9；未声称重跑作者 139 项 |
| 前端构建 | 通过，Vite 8.3.5、20 modules；固定导出 25 个前端源码/manifest 文件与审查工作副本逐字节一致 |
| 环境恢复专项 | 29 项通过，包含本 PR 新增容量脚本真实 finally 的清理异常路径；此专项不启动数据库 |
| 清理和保护 | 本次审查路径的 mysqld/java 残留 0；跟踪文件 git diff --check 无问题，未修改跟踪源码；仅新增本地 C 证据 |

第一次外层 Tee 使用相对日志路径，脚本 Push-Location backend 后导致外层日志文件路径解析失败，运行 9592b41b6c0f 未完成套件，不计通过。没有修改 B 脚本；将外层捕获改为绝对路径后，完整运行 f8cd49aa22f8 成功。两次隔离目录诊断保留于忽略目录；原始 MySQL 密码配置不纳入证据。

本次 8 条观测（连接编号可能因每实例从同样初始化序列开始而与作者恰同，不代表复用作者结果；schema 来自 C 新实例 f8cd49aa22f8）：

| 场景 | 等待/持锁连接 | 表/PRIMARY |
| --- | --- | --- |
| capacity-before-registration | 76 / 75 | club_event / 3 |
| registration-before-capacity | 191 / 190 | club_event / 7 |
| closed-before-capacity | 262 / 261 | club_event / 10 |
| cancelled-before-capacity | 269 / 268 | club_event / 11 |
| capacity-before-capacity | 288 / 287 | club_event / 12 |
| disable-before-capacity | 307 / 306 | club / 13 |
| reassign-before-capacity | 316 / 315 | app_user / 23 |
| deadline-before-capacity | 325 / 324 | club / 15 |

## 审阅疑点逐项处置

独立审阅没有发现后端确定缺陷；以下保留每项疑点及核验结果，不为数量制造问题。

| 疑点 | 处置与依据 |
| --- | --- |
| 初次 GET 期间编辑导致禁用 | 非阻断缺陷：:30 明确保留输入并提示再次核实，:95 可重新 GET、:38–42 显式采用；现有测试刻意禁止旧响应推进编辑快照，并非永久卡死。无需为改变保守交互擅自改规格。 |
| 未知请求后 GET 提前清标记 | 否：GET 本身不清，显式 acceptVerified 才清，且需要再次确认；GET 使用共同活动锁。尚未到服务端的网络请求不作为已完成承诺，仍由后端 If-Match/资格守卫。 |
| 4xx 清标记可能已写入 | 未发现该路径：认证/CSRF 在服务前拒绝，输入/资格/冲突在写前拒绝，写后业务异常触发事务回滚；5xx/无状态保留未知，不自动重放。 |
| 同 ID props 更新不刷新快照 | 非本范围数据错误：稳定身份 watcher 避免自身 saved/verified 清空输入，旧 token 后端锁内拒绝并要求核实；父组件保留审核意见有实际回归。 |
| 恰一 bean 未证明生产依赖健康 | 后续适配器联调边界：当前生产零实现，拒绝写入；没有声称 bean 存在可证明未来完整服务可用。 |
| 接口注释不能强制适配器同连接 | 后续联调边界：本轮真实 SQL 夹具整体回滚已证；未来 C 必须验证实际同事务连接，不把注释当生产证据。 |
| 提交途中时间跨截止 | 当前契约在取得所需锁后判定权威时间；测试验证等锁跨截止拒绝。传递该 decisionTime 符合准备方案，没有擅自追加以提交时刻重判的规则。 |
| 人数一致不能证明队列/历史 | 已明确界限：本轮夹具验证 B 原子编排，真实 C 队列/轮次/历史仍待，不称全部通过。 |
| GET 加锁可能影响性能 | 未证明功能错误；NFR/查询争用实测未验收，不把本次正确性测试扩大为性能结论。 |
| 观测 JSON 不能证明连接来源 | 否：测试 :254–334 从各事务 CONNECTION_ID 获取双方 ID，并实际查询 performance_schema 连接/主键/状态；放锁前确认且反向/key+1 负断言，非仅相信 JSON 字段。 |

## 未验证范围及建议

没有 C 生产 RegistrationCapacitySupport，不能启用真实调额；生产适配器须单独实现并通过 A/C/B 对接评审及真实 MySQL 集成。真实持久队列、轮次/version、历史/操作者、完整取消/递补、真实报名服务竞争、容量变化后学生查询展示、真实服务器 Session/CSRF HTTP、浏览器视觉、P95及完整 NFR 未在本轮验收。未重跑作者全部前端139或普通后端305项，也未重跑审核/创建专项；作者历史结果仍只是作者材料。

候选接口足以供 C 继续细化实现；这不自动确认最终方法/状态/错误协议，也不替代生产适配器评审。完整 Story 2.6 保持 in-progress，Story 3.4 真实名额联动仍需后续完成。

推荐用户手动选择 **Approve（仅限定准备切片）**。本地意见正文见 原工作区 manual-review-body.md（辅助评审草稿未重复归档）。本轮没有执行 GitHub 写操作。

## 本地证据

[独立摘要](independent-summary.json)、[PR快照](pr-snapshot.json)、[MySQL脚本输出](mysql-console.txt)（亦为Maven原始输出；原maven-output.txt与其字节相同，未重复归档）、[本次套件与8条观测](mysql-summary.json)（前端安装辅助日志保留原工作区，未重复归档）、[前端定向测试](frontend-test-output.txt)、[构建](frontend-build-output.txt)、[环境恢复](environment-restore-output.txt)、[清理摘要](cleanup-summary.json)。清单按本地实际原始字节，不冒称 Git blob 清单；未暂存或提交。未收录数据库、随机凭据、Session/CSRF token 或 Surefire 系统属性 XML。
