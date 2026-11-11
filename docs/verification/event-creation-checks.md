# Story 2.1 本地实施验证（B，2026-11-10）

我按本轮spec实现并验证，C正式评审及A/C对新增限制的核对尚待。PR #15是合并依赖，
本分支不能先于它独立合并。本记录不代表done或团队批准；没有推送、评论或合并。

## 环境及结果

- Windows、Java17.0.18、Maven3.9.2，固定项目 `tools/maven-central-settings.xml` 同时以 `-gs` / `-s` 使用。
- MySQL8.4.13，脚本新建独立端口、数据目录、随机数据库/凭据，只监听127.0.0.1。日常数据库未升级。
- 活动创建专项：16通过、0失败/错误/跳过，其中3输入测试、5真实安全链MVC测试、8真实MySQL测试。
- MySQL覆盖V1–V6及有既有最小行的V5→V6（字段NULL且待审核不变）、持久化重读、UTC毫秒边界、
  整体回滚、停用后读写分离、调离后隐藏旧资源、停用/归属与创建并发。
- 并发测试在隔离库的 `performance_schema.data_lock_waits` 联接 `data_locks` 观察实际InnoDB等待，
  不把线程启动或固定等待当作锁等待证据。时钟探针通过独立事务NOWAIT错误3572确认用户、归属、社团锁均在取时间前持有。
- 普通后端 `package`：157发现、102通过、55个环境条件测试跳过，0失败/错误，JAR打包成功。
  其中新8个MySQL测试在普通命令中跳过，但在上述专项独立执行通过。其余账号/活动锁/报名/社团MySQL套件本次普通回归未运行。
- 前端：5文件、29测试全通过，生产构建通过。正式node_modules缺vitest；使用同一锁文件依赖快照，
  在独立 `work/event-creation-frontend` 目录复制源码并复用依赖。逐文件SHA256比对确认src完全一致，未修改正式锁文件。
- 真实Session HTTP：43项全通过，覆盖三类账号真实登录、V1–V6、CSRF、角色/未分配、伪造字段、非法输入零写入、
  待审核真实落库、刷新重读、主动丢弃成功POST响应后从列表找回标识、归属变更即时生效、历史归属不动、
  停用禁止创建/保留读取、退出后会话失效。HTTP检查使用新隔离库与当前打包应用，未用mock代替登录。
- 两个隔离脚本在finally里按本次进程句柄停止后端/MySQL；HTTP脚本结束额外确认两者均已退出。

机器可读脱敏证据见 [event-creation-checks.json](event-creation-checks.json)。
专项原始日志在忽略目录 `.local/event-creation-tests/0143e303985e/`，
HTTP原始日志在 `.local/event-http-tests/87a2a7d3042349259ef64ad517b6a4ee/`；不上传密码、Session或CSRF。

## 实际执行

```powershell
./scripts/Test-EventCreation.ps1 -MySqlHome 'C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64'
mvn.cmd --batch-mode --no-transfer-progress -gs tools/maven-central-settings.xml -s tools/maven-central-settings.xml -f backend/pom.xml package
./scripts/Test-EventCreationHttp.ps1 -MySqlHome 'C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64'
# 在前述同锁依赖/相同源码快照目录
npm.cmd test -- --reporter=json --outputFile=event-tests.json
npm.cmd run build
```

迁移落文件前刷新origin并遍历全部远程分支的migration目录，仅PR15分支有V5，未见V6占用。
V1–V5内容不变，V6不填充旧活动未知字段、不自动发布。

## 失败、修复与复测

我保留实际问题，不把初次失败记为通过：

1. 沙箱内Java编译输出受限，使用授权项目的升级执行后运行成功。
2. 初版测试JSON字符串引号错误，改为Java文本块；输入/MVC8项通过。
3. MySQL测试初版账号摘要占位不符合既有BCrypt约束；改用随机密码生成真实摘要，16项通过。
4. 初版前端新增负责人列表请求消耗旧会话测试的顺序mock；补齐该合法GET响应。加载状态测试先等待Vue渲染。
   修复后29项与构建通过；随后补齐Unicode White_Space口径并重新跑29项与构建通过。
5. HTTP初次缺CSRF检查失败：PowerShell WebRequestSession保留上一请求自定义头，检查实际仍携带token。
   HTTP helper每次请求先清除持久化X-CSRF-TOKEN，再按该次参数显式添加；新隔离库完整43项通过。

## 仍待与风险

我未实现草稿、编辑、审核发布、取消、结束状态或报名。当前列表仅按当前社团授权，不是学生公开活动接口。
新增字段为兼容旧行允许NULL；后续审核发布必须拒绝不完整旧行，不能猜测补齐或把NULL当合法活动信息。
普通回归中55个条件测试的跳过已单列；不声称全部历史MySQL集成均重跑或NFR达标。
账号停用后旧Session即时撤销不在本故事决定；沿用A的身份语义，不擅自扩展。
C正式评审及A/C限制核对待办保留。


## 评审修复与针对性复测（2026-11-10，B）

以上16/29/43及普通后端102通过/55跳过是首轮实施记录，保留原值。它们不作为本次修复后完整回归结论。
我按评审只执行受影响的测试，未运行完整前端/后端回归或重新声明生产构建通过。

本次实际修改：

- 列表、详情和提交各有代次，旧响应不能覆盖新选择；重新读取开始即清理旧列表/详情，失败不残留旧归属。
  已知成功的创建消息保留。仅在未知提交之后发起的新结果检查才允许开始填写另一项新活动。
- 在POST前按当前用户写入sessionStorage的pending标记，已知结果才清除；未知结果保留unknown标记。
  不保存表单、密码、Session或CSRF。刷新/重新进入会重新检查结果，不重放POST。
  15秒AbortController及拒绝竞速终止无限等待，超时仅表示结果未知；迟到响应不把页面改成成功。
- datetime-local按北京时间+08:00解释，结果明确以Asia/Shanghai显示，服务器UTC毫秒契约保持。
  字段错误具有稳定ID、aria-invalid/aria-describedby关联，聚焦首个错误。
- 捕获UTC转换范围检查的DateTimeException；精确覆盖 `+999999999-12-31T23:59:59-18:00`，MVC断言deadline字段400。
- MySQL及HTTP把不同偏移/不同小数的deadline和startsAt分别与请求的预期UTC毫秒比较，并检查实际数据库列。
  新增100/200/5000个emoji的标题/地点/内容真实数据库往返，不只比较创建与读取是否彼此一致。
- HTTP脚本每次先以项目-gs/-s配置、-DskipTests打包当前源码，拒绝沿用旧JAR；记录JAR SHA256、
  源码清单/汇总SHA256和Git修订。专项脚本只清理、读取三个指定套件的XML，无关报告保留。

针对性结果：

- 前端4文件31/31通过：EventCreation16、event-app3、club-app5、auth-feedback7。
  包含延迟响应交错、失败/变更归属、过早检查、pending重进入、15秒超时、迟到结果、
  按用户隔离标记、错误焦点/关联、真实App400字段适配，以及UTC和America/Los_Angeles设备TZ下相同北京输入/显示。
  未运行独立ClubManagement组件测试；本轮没有重跑生产构建。
- 后端只跑EventCreation三套件：17/17通过、0失败/错误/跳过（输入3、MVC5、真实MySQL9）。
  隔离运行 `760a53c31ae2` 通过后，为验证报告保留再运行 `8d5dc2eb7e9d`，仍17/17通过；
  对11份无关XML报告在脚本运行前后比较SHA256，全部保留不变，summary只包含自身三个套件。
- 当前源码构建后的真实Session HTTP47/47通过，新增4项精确时间/Unicode断言，
  原先43项运行仍保留。运行 `44f614a9183b4646880fc52741c33bfb`；来源哈希/修订见JSON的reviewFixRetest.http。
- 两份PowerShell脚本语法解析无错误；git diff --check无错误。没有推送、评论、提交、合并或日常数据库升级。

本次前端命令（相同源码/同锁依赖快照）：

```powershell
npm.cmd test -- src/components/EventCreation.test.js src/event-app.test.js src/club-app.test.js src/auth-feedback.test.js --reporter=json --outputFile=event-fix-tests.json
```

后端和HTTP仍使用上文各自Test-EventCreation脚本；HTTP内部新增打包仅构建，不运行更广测试。
源码逐文件哈希、报告保留检查和本次各项结果追加在JSON的reviewFixRetest，未覆盖首轮证据。
C正式评审、A/C限制核对、PR15依赖与修复后完整回归复核仍待。


## 修复后最终独立验证（B，2026-11-10）

我重新核对实际代码和全部矩阵行，并在修复后的同一份源码运行：

- 完整前端39/39及生产构建通过；另在America/Los_Angeles设备时区运行活动相关19/19通过。快照源码逐文件及依赖锁一致。
- 新隔离MySQL运行0abfe863d7f0：17/17通过（输入3、MVC5、真实MySQL9），无失败、错误、跳过。
- 普通后端package：158项中102实际通过、56环境条件项跳过，0失败/错误；新9项数据库用例已在隔离专项通过。
- 当前源码重新构建后的真实Session HTTP运行929c3497761f4ea89405c691cbf9ee71：47/47通过。JAR/源码清单摘要与基线修订保存在JSON原始摘要。
- 修复后独立只读边界复核确认原四项问题均已解决，未发现新的阻塞问题。该复核未运行测试，实际运行结果为上列。

首轮父级前端运行因沙箱EPERM无法读取测试文件，零项执行；授权环境重跑39项通过，不把环境限制误报为业务失败。
矩阵覆盖：持久化/刷新由MySQL与HTTP及页面测试覆盖；非法输入及零写入由输入/MVC/MySQL/HTTP覆盖；伪造字段由MVC/HTTP覆盖；401/403/404与CSRF由真实Session HTTP覆盖；停用/调离实际锁等待和回滚由MySQL覆盖；详情范围由MySQL/MVC/HTTP覆盖。全部覆盖用例实际运行通过。

我未修改V1–V5或前端依赖锁，未升级日常数据库。规格done仅指本地实施与内审结束，Story2.1仍为review，C正式评审、A/C新增限制核对与PR15合并依赖仍待。列表大数据量性能未在本轮验证，不声称完整NFR达标。


## PR15待合并期间的同步复测（2026-11-10，B）

我将PR15修复55a1d7d3f6cb0724f675201b2d87848b90417887及其已同步的main合入活动创建本地分支，保留两方README和冲刺记录；main为b2bfbde43f389a2cdc1c91c3e4688323dac12c1b。本任务不合并远程PR15。
活动创建两份验证脚本也改为调用PR15同一环境恢复函数，清理进程异常时仍恢复；快速回归扩展至四份脚本，共26项通过，不覆盖原PR15的20项历史结果。

同步后新隔离MySQL专项17/17通过，当前源码重新构建后的真实Session HTTP47/47通过；普通后端190项中134实际通过、56环境条件项跳过，0失败/错误。前端源码与原231edae4d7f0d0fb2c381e3257601a331a28bc29相比无差异，本轮未重跑前端，不把此前39项与跨时区19项当本轮新执行。

原始输出分别在.local/event-creation-tests/c1bcf1ded5f8、.local/event-http-tests/ecb02798346d4264b6d067bd79decf2f，以及.local/event-creation-pr15-sync-package.log。脱敏摘要、源摘要追加在JSON的pr15SyncVerification。日常开发数据库未改变。

PR15尚待负责人执行合并，Story2.1不能先于它进入main。提交准备已完成，是否推送及创建草稿PR仍待用户明确；可先以PR15分支为草稿PR目标，待PR15合并后改为main。C正式评审和A/C对新增限制的核对仍待，不将故事标done。


## PR15合并后的提交准备（2026-11-10）

已将包含PR15的main（58a44cc）同步到本分支，同步提交39632bd。与55480f3相比文件树无差异，沿用该版本的数据库17项、HTTP47项、环境恢复26项及普通后端134通过/56跳过的验证记录，本次未重复执行。PR直接以main为目标，Story2.1保留review，待C正式评审。


## PR20：C评审后的精确锁等待补强（2026-11-10，B）

我按C对f47ec58的意见，替换三个并发用例的表级等待计数。外层持锁事务及等待事务分别在本次绑定连接读取CONNECTION_ID；独立只读观测账号关联performance_schema.data_lock_waits、data_locks和threads，同时匹配双方连接、测试库、表、PRIMARY、RECORD、等待/持有两侧的主键及WAITING/GRANTED。等待事务仍未结束且观测成功后，持锁事务才提交；无证据则断言失败并回滚清理，不以线程启动或固定时长证明阻塞。

| 场景 | 等待连接 | 持锁连接 | 目标 | 已观测模式（等待/持有） |
| --- | --- | --- | --- | --- |
| 停用先于创建提交 | 78 | 77 | club.PRIMARY=6 | S,REC_NOT_GAP / X,REC_NOT_GAP |
| 创建先于停用提交 | 90 | 89 | club.PRIMARY=7 | X,REC_NOT_GAP / S,REC_NOT_GAP |
| 调离先于创建提交 | 104 | 103 | app_user.PRIMARY=6 | X,REC_NOT_GAP / X,REC_NOT_GAP |

真实隔离MySQL运行5494da45a9f1：17项通过（输入3、MVC5、MySQL9），零失败/错误/跳过。每个观测均拒绝反向连接及其他主键条件；脚本校验三条记录唯一、预期场景及证据字段后保存摘要。环境恢复26项另行运行通过。只在临时实例创建只读观测账号，无日常数据库变更。

原始输出见[event-creation-lock-wait-output.txt](event-creation-lock-wait-output.txt)，三条结构化记录及实际套件结果追加到JSON的pr20ExactLockWaitFollowUp，保留前期证据。业务源码、前端及V1–V6均未修改，本次未重跑HTTP、前端或完整后端，C此前的独立复测不计为B本轮执行。Story2.1仍为review，待C针对性复核。


## PR #20 最终评审与合并记录（2026-11-11同步）

- PR：[#20 B：Story 2.1 负责人创建活动并提交待审核](https://github.com/83985151/BMAD-Project/pull/20)
- 最终评审提交：`3ecc88a4faab7419b1b00b0e6ac05eed79bea9f8`
- 评审人：C；结果：`APPROVED`（2026-11-10 15:48:21 UTC）
- 合并提交：`e87aa68d974adb3c25a679ce277376adcf45eaa0`
- 合并时间：2026-11-10 15:49:06 UTC；目标分支：`main`

C 的最终意见确认：三个并发场景均精确匹配指定等待连接、持锁连接、目标表和 PRIMARY 主键的真实锁依赖后才释放锁；未发现阻止合并的问题。最终针对性复测为活动创建专项 17/17、环境恢复 26/26，均通过，0 失败、0 错误、0 跳过。

本轮最终评审未重跑 HTTP、前端或完整后端回归。PR #20 实施阶段此前记录的测试结果仍按原始范围保留，不将其描述为本轮新执行；完整项目 NFR 不因本故事合并而视为全部通过。PR #20 未升级长期日常开发数据库。
