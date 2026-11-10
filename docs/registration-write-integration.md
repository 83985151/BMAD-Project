# C 首次报名原子写入切片

后续真实社团接入见[首次报名社团接入说明](registration-club-integration.md)。下文保留PR #19的历史实现及34项验证记录，其中临时ClubEligibility、缺失依赖及返回值描述不作为新接入版本的契约。

## 2026-11-10 当前接入状态（优先于下方历史方案）

报名分支feat/C-registration-write已从07b615d052ae2e2827b97ed3e0471bcb913af011安全快进至本轮fetch的main：b2bfbde43f389a2cdc1c91c3e4688323dac12c1b，包含PR16生命周期门禁。同步前全部未跟踪报名代码与旧证据备份于.local/registration-write-before-lifecycle，未提交代码保留。

真实B活动锁后直接调用EventLifecycle.cancelledForRegistration()，删除C的LifecycleMapping和测试生命周期映射：仅PUBLISHED继续既有策略，CANCELLED走取消投影，待审核/驳回/DRAFT/未知及不规范小写抛EventRegistrationStateException，事务停止且不写入。锁后BusinessTime及同一READ_COMMITTED连接保持原样。

社团服务未就绪：内部ClubEligibility是待接入边界，不是已实现的B服务。生产没有默认实现；只在策略确定需要新增后检查，缺失返回CLUB_UNRESOLVED、明确不可用返回CLUB_DISABLED，均无写入。合法同轮重复先只读返回，不因社团依赖缺失误拒绝。测试启用社团仅为夹具。此服务仍要求上层可信身份/授权，未增加HTTP或实际报名入口，不代表社团资格/身份已联调。

本次仅运行Test-RegistrationWrite.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4' -Offline。2026-11-10 MySQL8.4.13全新隔离实例e7714eb99f6b、端口13806：34项通过、失败/错误/跳过均0，BUILD SUCCESS、完整脚本退出0。基线及源码哈希见[当前摘要](verification/C-registration-write/summary.json)，[原始日志](verification/C-registration-write/maven-output.txt)；实例停止、环境恢复、清理检查均true。此前29项保留在本次运行previous-evidence中。

34项=此前29项，将1项未知生命周期改为5项真实门禁不支持状态（增加4），另新增社团不可用1项；原缺省生命周期测试改为缺社团依赖停止新增且不妨碍合法重复。关闭/截止合法重复、并发返回匹配、非零游标和七阶段回滚均继续通过。首轮b50c5ac3de19有1项夹具错误：尾空格状态先被V3约束拒绝，未到门禁；改为DRAFT后通过，失败日志保留，未修改迁移或把失败记成通过。

下方是早期切片方案、版本和真实执行历史。其中“B映射未确认/默认生命周期停止”描述当时状态，已被本节接入取代；社团依赖缺失继续停止新增。无重报/取消/递补写入、HTTP或页面；不代表故事3.1或NFR完成，未提交推送。

## 历史方案与执行记录

## 基线和范围
独立分支 feat/C-registration-write，历史起点 16caef09a301c7ab9e0d337d302cb0c572c77f97，当时依赖待审 PR #12。当前已快进至 main 合并提交 07b615d052ae2e2827b97ed3e0471bcb913af011，PR #12 已合并；本写入切片仍待 A 评审。V1～V4 均保留不变。依据报名契约和 BR-03/04/07；本次首次 round/version=1 是 C 实施提案，后续统一由 A 评审。

新增 JdbcRegistrationRepository、RegistrationWriteService、RegistrationWriteMySqlTest、Test-RegistrationWrite.ps1 及本说明/证据。没有 HTTP/页面，不实现认证、重报、取消和递补，不更新故事或冲刺状态，不提交推送。

## 调用边界
调用者负责可信用户及授权，内部 Command 不是客户端 DTO。Spring 代理开启非只读 READ_COMMITTED 事务→真实 B 活动锁→BusinessTime.now→当前、指定请求、本轮来源、占额→现有策略。重试复用当前状态，合法不同标识重复不新增关联；关闭/截止合法同轮重复仍只读。复合错误保留原策略 NEEDS_CONFIRMATION，不自行选择优先级。

首次有效写当前、历史、成功关联；首次候补先推进同活动游标，再写三表。全部使用同一 JdbcTemplate/DataSource/事务连接；任何关联异常外抛整体回滚，无局部自动重试。V4 requestId 精确 UTF-8 字节，1～128字节沿用已合并 V4 的物理结构，不能据此认定公共 DTO 已定稿，不 trim/大小写转换；拒绝无法精确往返的代理字符。

完整生命周期映射未确认，生产没有默认放行映射。LifecycleMapping 未提供或返回 UNRESOLVED 时显式返回 LIFECYCLE_UNRESOLVED，不写报名；测试仅配置受控 PUBLISHED/CANCELLED 夹具映射。此边界不表示已实现完整活动资格或账号/社团停用规则。活动取消只调用现有策略返回失效展示，不执行取消事务。策略判为合法重报创建时，本切片返回 OUTSIDE_FIRST_SLICE，不执行写入。

## 验证命令和证据
```powershell
./scripts/Test-RegistrationWrite.ps1 -MySqlHome 'C:\Program Files\MySQL\MySQL Server 8.4' -Offline
```
脚本新建随机隔离实例与库，核验 datadir，不连接开发库；观测账号仅本次实例的 performance_schema 三表 SELECT 权限。Maven 同时传项目 -gs/-s，定向 RegistrationWriteMySqlTest。仅测试和实例停止、环境恢复、清理检查全部成功后发布 docs/verification/C-registration-write/；诊断留在忽略目录，不导出系统属性 XML、秘密或真实凭据。

测试覆盖首次有效和连续候补、两类状态下原标识/不同标识合法重复（成功后 version 变化、关闭和截止组合）、四个候补写阶段和三个有效写阶段故障、未知/缺省映射、关闭和截止、取消只读投影、重报不执行、Repository 无事务拒绝；两个真实并发场景核对等待者/持锁者连接及活动主键记录，确认等待后释放锁，分别验证最后名额竞争及同人不同标识并发。写路径核验与 B 加锁同连接、READ-COMMITTED；通过独立连接检查提交/回滚后的四表快照。并发规模仅2个数据库夹具学生，不是已确认 NFR 负载。

首轮隔离库 c_registration_write_dc21928f99ad 执行20项，4个故障注入测试失败：测试直接给Spring代理字段赋值未影响实际执行对象；修为测试范围共享故障开关，另加3个有效写阶段测试。原始失败诊断留在 .local/registration-write-tests/dc21928f99ad/，不当作通过。

修复夹具后的中间一轮隔离库 `c_registration_write_62d2abd18914` 23项通过；随后独立静态复核补齐证据和断言，此前于2026-11-09在新实例 `c_registration_write_b63b7892d3f1`、端口51814、MySQL8.4.13执行 **28项通过，Failures/Errors/Skipped均0，BUILD SUCCESS，完整脚本退出0**。新诊断目录 `.local/registration-write-tests/b63b7892d3f1/`；该轮摘要确认实例停止、环境恢复及清理检查均true。迁移、执行源码/构建配置在运行前后哈希一致；V1～V4未修改。旧成功证据在新运行的 previous-evidence 中保留。

证据：[摘要](verification/C-registration-write/summary.json)、[原始Maven输出](verification/C-registration-write/maven-output.txt)。同标识异参明确拒绝且四表不变；多字节128字节边界允许，129字节/非法代理字符/空白拒绝；请求查询按大小写/尾空格精确匹配。首次成功记录、历史、关联的身份/动作/状态/时间/轮次/前置条件/队列值有数据库字段断言，不只核对行数。新增等锁跨截止场景确认两条连接实际等待目标活动记录后，推进真实 BusinessTime 使用的可控 Clock，再释放锁；两请求都按锁后截止拒绝，四表为空。

此前28项构成：首次有效1、连续候补1、合法重复4、候补逐阶段回滚4、有效逐阶段回滚3、关闭/截止3、未知/缺省生命周期2、活动取消只读及首次2、同标识异参1、请求精确字节与边界2、重报不执行1、Repository事务要求1、最后名额/同人并发/等锁跨截止3。独立静态复核提出7项验证/证据补强，均已落实；不是A正式评审或PR批准。

## 验证限制
仅首次报名事务切片；即使 V4 与真实 B 活动锁共同使用验证通过，也不代表真实身份/资源授权、完整报名服务、重报/取消/递补、全部并发路径、性能 NFR 或故事3.1完成。生命周期正式映射、停用规则、公共 DTO/错误码、超时策略及最终状态枚举继续待对齐；PR #12 已合并，本切片继续沿用其 V4，后续实际结构变更须新增迁移而非回写 V4。既有 Flyway 对 MySQL8.4 的支持范围提示保留，不据此扩大版本兼容结论。

## 本轮复核修订

保留以上历史起点、20项失败及23/28项执行记录；正式证据已由本轮新运行更新，旧成功证据保留在新隔离运行目录的 previous-evidence/。本轮仅调整测试、定向脚本期望数量、说明/实施记录和证据；生产 Repository、事务服务与 V1～V4 不改。

最后名额竞争按任务提交顺序逐条核对返回报名ID、状态和候补键与对应学生数据库行一致，并断言创建决策与状态匹配。同人并发明确恰有一项 CREATED、一项 EXISTING，两者返回同一完整记录，当前/历史/关联各一条且无游标。新增非零游标回滚：先成功产生序号1，在下一候补的成功请求关联写入后注入异常，四表恢复完整快照、游标仍为1；后续成功请求取得序号2，不留下失败关联。

B 尚未确认生命周期映射，生产默认 UNRESOLVED 停止写入，PUBLISHED/CANCELLED 继续仅为测试夹具。首次1/1仍为C提案，等待A对写入切片评审；不代表故事3.1完成。本轮实际结果：2026-11-09使用相同定向命令，在全新隔离MySQL8.4.13实例、库 `c_registration_write_8251f5ed267e`、端口54078上执行 **29项通过，Failures/Errors/Skipped均0，BUILD SUCCESS，完整脚本退出0**。本轮仅新增非零游标回滚1项，其余为现有测试断言补强。摘要基线为 `07b615d052ae2e2827b97ed3e0471bcb913af011`，源码/配置/迁移哈希匹配，实例停止、环境恢复和清理检查均true。原始记录位于 `.local/registration-write-tests/8251f5ed267e/`；该目录 previous-evidence/ 保留此前28项成功证据。正式证据见本说明上方摘要及原始输出链接。本轮未运行无关回归，未提交或推送。
