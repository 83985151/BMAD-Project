# Story 2.2 待审核活动编辑验证

维护人：谭园园（角色B）；日期：2026-11-11。分支feat/B-edit-pending-event，基线d5cef34433deb34f61e0c7a88986976c1a495355（包含PR18/20）。本记录是本地实施和测试，不代表C正式评审或完整NFR通过。

## 本轮契约

- GET /api/manager/events/{eventId}返回editToken；PUT同一路径须在If-Match中原样携带该值（含双引号），请求体仅title、content、location、capacity、deadline、startsAt。
- 仅当前社团CLUB_MANAGER可保存，先活动行锁再用户/归属/社团锁；先校验资源归属，再检查社团启用。停用仍可读，写返回409；越权/未分配404；角色不足403，未认证按安全层401（写请求须具备有效CSRF）。
- 仅PENDING_REVIEW可写，缺失/旧指纹、其他及未知状态409。指纹是带长度及null分隔的内容摘要，不是身份凭据；无新迁移，旧值恢复为相同快照时摘要相同，不宣称它是单调版本号。
- 校验沿用创建：标题/地点去首尾Unicode空白后1–100/1–200字符；纯文本内容1–5000、不能仅空白；容量正整数；锁后UTC毫秒now < deadline < startsAt，表单按北京时间填写。
- 不改变ID、原归属、创建时间或生命周期；不借编辑发布、关闭、恢复或重提。出现网络未知时禁止自动重放，按用户和活动保留会话提示，先读服务器并显式选择核实内容；不保存表单或凭据。

## 内审前实际执行

| 验证 | 结果 |
| --- | --- |
| 输入/MVC/真实MySQL专项 | 30通过，0失败/错误/跳过（输入3、创建MVC5、编辑MVC7、MySQL15） |
| 精确数据库等待记录 | 原创建3条＋编辑4条；双端连接、PRIMARY及主键、WAITING/GRANTED匹配后才放锁 |
| 真实Session/CSRF HTTP | 78检查通过，含原创建与新增编辑 |
| 普通后端回归 | 238中153通过、85环境条件项跳过，0失败/错误 |
| 前端完整回归和构建 | 57通过，生产构建通过 |
| 美国设备时区活动专项 | America/Los_Angeles下35通过 |
| 环境恢复 | 26检查通过 |

普通套件的85个跳过不计为通过，MySQL专项15项另有独立真实执行。前端使用相同锁文件和逐文件相同源码的独立目录，复用同版本依赖，未改package-lock。

## 复现方式

仓库根目录执行（MySQLHome为本机MySQL8.4程序目录）：

```powershell
./scripts/Test-EventCreation.ps1 -MySqlHome <MySQLHome> -Offline
./scripts/Test-EventCreationHttp.ps1 -MySqlHome <MySQLHome> -PendingEdit
./scripts/Test-ProcessEnvironmentRestore.ps1
mvn -o -gs tools/maven-central-settings.xml -s tools/maven-central-settings.xml -f backend/pom.xml test
```

前端在frontend目录运行npm test -- --run --pool=threads和npm run build。跨设备时区运行时将进程TZ设为America/Los_Angeles，运行EventEditor、EventCreation、event-app三个测试文件；表单仍按北京时间解释。

## 矩阵及证据边界

- 持久化/六字段/毫秒/刷新：真实MySQL及HTTP；ID/归属/创建时间和状态保持不变。
- 字段/额外字段/时间错误零写入：编辑MVC、MySQL和HTTP；用户已确认过期时需改为未来时间再保存。
- 401/403/404、CSRF、真实会话撤销：MVC和真实HTTP；管理员/学生不能写，缺CSRF不能写，调离/未分配隐藏资源。
- 社团停用保留读、拒绝写：MySQL和HTTP；不等同账号停用或活动取消。
- 旧快照、失败回滚、审核状态/停用/调离竞争：MySQL精确锁等待和SQL夹具。审核代码尚未实现，明确不是Story2.3审核服务集成证据；不覆盖真实报名事务或NFR。
- 网络超时、恢复标记、后到响应、新输入保护、错误定位：Vue组件；App回归验证If-Match和真实CSRF请求头转发，不自动重放。

原始本地输出：.local/pending-event-edit-mysql.log及.local/event-creation-tests/034f8eed94cf、.local/pending-event-edit-http-fixed.log及.local/event-http-tests/8791cbe9eceb4b74902689baf3328a49、.local/pending-event-edit-backend.log。前端完整输出及JSON在工作区work/pending-event-edit-frontend。结构化MySQL/HTTP结果和运行时源码哈希已收入同名JSON；该哈希标记为工作副本字节，不充当Git blob清单。

## 失败及修正记录

第一轮HTTP末项edit-expired-session-no-write未满足401预期；其前置动作是主动退出，旧CSRF校验与已存在Session被管理员撤销不是同一安全路径。改为临时数据库中管理员实际停用负责人账号，再用其旧Session/CSRF发送PUT：401且数据不变。原失败日志.local/pending-event-edit-http.log保留，不计为通过，不改业务安全过滤顺序来迎合测试。前端第一轮56项通过后补最新状态已发布时不打开编辑表单的回归，最终57项通过。

没有改写V1–V6，没有升级日常开发库，没有推送或合并；Story2.2待正式C评审。

## 内审修订后的最终结果

修复了409后的保存保护、核实读取超时、非待审核结果结束核实、核实数据同步列表、存储清理异常误报及键盘焦点；补充双编辑竞争、锁等待期间截止、父组件更新和跨年时间往返测试。逐项审查结论见实施规格的 Review Triage Log。

| 最终验证 | 结果 |
| --- | --- |
| 输入/MVC/真实MySQL专项 | 32通过（输入3、创建MVC5、编辑MVC7、MySQL17），0失败/错误/跳过 |
| 精确锁等待 | 9条，包含双编辑同快照及等待期间越过截止时间 |
| 真实Session/CSRF HTTP | 78通过；沿用上述已执行结果，此后后端生产代码未变，未声称再次执行 |
| 普通后端 | 240项中153通过、87环境项跳过，0失败/错误 |
| 前端与生产构建 | 66通过，构建通过 |
| America/Los_Angeles活动专项 | 44通过 |
| 环境恢复 | 26通过 |

最终后端证据：.local/event-creation-tests/969f8116d9a5/summary.json、.local/pending-event-edit-mysql-reviewed.log、.local/pending-event-edit-backend-reviewed.log。最终前端证据：工作区work/pending-event-edit-frontend/pending-event-edit-final-tests.json、pending-event-edit-final-timezone.json、pending-event-edit-final-build.log。源码与锁文件逐字节匹配实际测试副本；同名结构化JSON保留前后结果及最新工作副本哈希。87项跳过不计为通过。

本地实施及独立复核完成；故事进入review，仍待C正式评审。未推送、未创建PR、未操作日常数据库。
