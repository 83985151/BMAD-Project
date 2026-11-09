---
title: '报名V4最小存储结构与隔离MySQL验证'
type: 'feature'
created: '2026-11-09'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
baseline: '7d7d866242bafa72ef13f9ef0c46b4588cda13fc'
context: ['F:/BMAD-Project/AGENTS.md', 'F:/BMAD-Project/project-context.md', 'F:/BMAD-Project/docs/design/registration-contract.md']
scope: '仅建表子任务，不修改故事3.1或冲刺状态'
---

<frozen-after-approval reason="用户明确授权的V4建表及隔离验证范围">

## Intent

按当前报名契约及已修复草稿新增 `backend/src/main/resources/db/migration/V4__registration_storage.sql`，建立当前报名、追加历史、成功创建请求关联和候补游标四表。V4编号、V3后执行及活动删除RESTRICT由B确认（docs/event-lock-integration.md及本次用户指令）。保留V1/V2/V3；不触碰现有开发库、不实现Repository/认证/HTTP/页面，也不提交推送。

最小实现选择沿用草稿：有符号BIGINT引用真实app_user和club_event；当前学生活动唯一；同活动非空wait_seq唯一；每轮创建意图唯一；复合外键防串用户活动；当前round不作历史/请求外键目标；UTC DATETIME(3)。状态/动作字符串、VARBINARY(128)请求标识、用户/操作人RESTRICT、历史结构和索引是C的可评审物理选择，不宣称已获全员确认。待定业务生命周期/停用/错误优先级不在迁移中实现。不增加触发器或通用幂等框架。

Given全新本机隔离MySQL8.4实例和随机专用库，When通过真实Flyway执行V1、V2、V3并建立用户/活动探针，再升级V4，Then旧数据和V1～V3保持不变、四张报名表出现、validate通过，重复migrate执行零项且不改变已有报名数据。

Given四表，When插入合法/非法数据，Then验证学生活动唯一、同轮关联唯一、同请求标识唯一、缺失引用及串用户/活动/记录拒绝、活动删除RESTRICT、正数轮次/version、候补非空正序号、同活动重复序号拒绝/不同活动可同号/多个NULL合法、游标非负。约束失败应核验MySQL实际约束错误，不能把任意SQL异常算通过。

Given合法取消、转正及重报的测试夹具，When同一当前记录改变状态/轮次并保留历史及旧请求关联，Then合法更新被结构允许，旧序号保留和新号重报均无误阻，跨轮请求仍保存。仅验证结构，不冒充真实报名状态机、排队分配或API。

Given毫秒Instant，When以显式UTC LocalDateTime JDBC写读并改变JVM/会话时区，Then截断后时间一致；DATETIME列不自动保证UTC，Java截断和显式映射只是测试示例。另验证当前/历史/请求/游标同连接事务的失败整体回滚，但不将其当业务服务事务已实现。

新增显式启用 `RegistrationStorageMySqlTest.java` 与 `scripts/Test-RegistrationStorage.ps1`。复用现有Local-Dev.Common工具及项目Maven -gs/-s配置；脚本只初始化新目录/随机端口，变更口令前核对@@datadir，测试库仅c_registration_storage_随机后缀，正常退出或失败均清理本次实例及环境变量。不扩大开发账号权限、不输出密码，保存原始Maven报告及摘要到忽略目录，并导出无秘密评审证据到docs/verification/C-registration-storage/。

输出说明 `docs/registration-storage-integration.md` 记录实际物理选择、源与验证边界/失败。不改原草稿或其他上游。工作流产物只跟踪本子任务；测试不足或失败照实报告，故事3.1不标完成。

</frozen-after-approval>

## Implementation Notes

- 路由oneshot：单一结构子任务，已有SQL草稿及明确用户授权，无待选择业务行为；正式执行仅发生在可丢弃的新隔离实例，不对现有库产生不可逆变更。V4正式文件之后不得回写已执行版本，未来结构变更追加迁移。
- 只验证DDL与JDBC约束，不把事务夹具或历史保留误写为业务服务实现；正式团队评审仍由A接续。
- V4按草稿生成，真实MySQL8.4.13接受现有CHECK/显式RESTRICT组合；无需因静态怀疑移除这些约束。V1/V2/V3未修改。表结构及未决事项在docs/registration-storage-integration.md明确记录。
- 新增定向JUnit和安全隔离脚本，11项测试全部通过、无失败/错误/跳过；真实逐版V1→V4，重跑零项且四表快照不变。最终摘要和原始日志在docs/verification/C-registration-storage/，包含迁移、测试/脚本哈希和实例停止/环境恢复标记。未操作现有开发库。
- 如实记录失败：第一次沙箱执行未能创建Maven缓存，测试未运行；获准沙箱外运行后7项通过。补强为8项后数据库通过，但脚本恢复环境校验失败；已用NullString.Value修复.NET空字符串转换，再以全新实例确认8项及清理通过。独立评审补强后最终11项通过，不累计中间轮次数量。
- 新增V4会使既有EventLockMySqlTest迁到最新4却断言3；仅将该套件的两处目标固定为3，保留V2→V3回归边界，不改活动生产代码。另起隔离实例执行原活动锁脚本：109项中89执行通过、20跳过（账号9+报名存储11），包括活动MySQL12项；证据单独保存，不冒充V4本轮执行。
- 本次工作流唯一配置评审层Blind Hunter已执行，未跳过；7项反馈均补强，由同一评审代理只读复核已落实，V3目标固定也已复核。规格done仅代表本建表子任务本地完成；故事/冲刺状态未改。遵从用户指令不执行工作流默认提交，不提交、不推送。

## Review Triage Log

| 发现 | 判定及证据 | 处理 |
| --- | --- | --- |
| V4前后旧数据只比行数 | medium：不能证明字段未变，未满足规格旧数据不变的验证强度 | patch：V3探针用户/活动全字段快照前后比较；已复核 |
| 重跑只比较数量且游标为空 | medium：遗漏数据内容及第四表验证 | patch：初始化高水位，四表全字段快照在零迁移后完全一致；已复核 |
| REAPPLY负例只覆盖FIRST分支 | medium：重报条件SQL可能被误改而测试仍通过 | patch：空/零/负/非早于成功轮次及状态/意图不匹配负例，检查3819；已复核 |
| 游标默认值与主键未测 | low：已存在约束但回归覆盖不足 | patch：省略值实际读0、重复活动主键1062；已复核 |
| 缺活动失效存储正例 | medium：无法确认本次物理状态集覆盖取消 | patch：有效/转正/候补SQL失效及取消历史、保留旧序号；不新增业务服务；已复核 |
| 缺必要字段NULL负例 | medium：NOT NULL误删不能被原测试发现 | patch：四表必要字段明确1048负例；已复核 |
| 证据未绑定测试源码 | medium：HEAD不足以标识未提交的测试断言版本 | patch：运行前后测试/脚本SHA256一致性及摘要记录；已复核 |
| 主任务另查出原V3套件迁移目标回归 | medium：latest升级到4与显式断言3矛盾 | patch：两处target(3)，真实隔离活动锁回归通过，独立评审确认最小范围 |
