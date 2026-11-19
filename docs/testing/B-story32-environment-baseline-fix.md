# Story3.2 隔离环境工具修复与 C 复验交接

本次仅交付环境工具，产品固定源码为 `39ca09ce9f0c06556448b2ed8131853837504c51`，已由 Git 确认包含认证修复 `33f6f57c85559e1465fdcf55b3f593651dcc99f1`。D1/D2、负责人名单浏览器复验及 Q-14 均仍为 NOT_RUN；不修改故事或 sprint 状态。B 本地提交由用户手动推送、创建一个 PR，按 B→C 评审；本任务不自动推送、评论或合并。

## 根因与全部断言核对

原工具在 B 新建的独立 MySQL 8.4.13 实例复现了 Prepare 的同一异常。通过只读查询核对原来全部 12 项：

| 原检查 | 预期 / 实际 |
| --- | --- |
| 12 个计时学生账号 | 12 / 12 |
| 计时学生尚无报名 | 0 / 0 |
| OPEN/FULL 活动容量及状态 | 一致 |
| 两活动队列高水位 | 0、10 / 0、10 |
| FULL 有效/候补分布 | 2 有效、2 候补 / 一致 |
| 候补持久序号 | 3、8 / 3、8 |
| OPEN 无当前报名 | 0 / 0 |
| 历史条数 | 4 / 4 |
| 报名请求关联条数 | 4 / 4 |
| 成功迁移数 | **硬编码 9 / 实际 10** |
| 历史与当前轮次、版本、状态、序号对应 | 4 / 4 |
| 社团启用、未来时间、公开原因空值 | 2 / 2 |

即时失败只有迁移数；不能据此只把数字改为 10。另一个真实兼容问题是 V10 的 `registration_cancellation_request` 外键：原 Reset 未先备份、清理 receipt，学生取消产生回执后会阻止删除历史及当前报名。

## 修复内容

- 迁移期望来自 `-Revision` 固定源码归档，使用同一 JAR 的 Flyway 执行 validate，不执行 repair/migrate/clean。核对脚本集合、应用完成情况、待执行项及校验和，保留逐版本结果，禁止只验证数量。
- 保留全部 12 项原夹具断言，增加结果条数和 receipt 空表检查；每次写具名 expected/actual/passed，失败清楚指出不匹配项。
- V10 Reset 先保存 receipt 原始本地快照，再在同一事务中按外键顺序清理目标活动 receipt、请求、历史、当前记录和活动。V9 不访问不存在的 receipt 表。
- 固定源码清单和 JAR 哈希检查继续有效；工具侧 Java helper 独立保存和校验 SHA256，不混入产品固定源码。
- 自检支持显式 `-JavaHome`，新增校验和异常拒绝、receipt 外键夹具重置验证，保留原重复启动、运行中 Reset 拒绝、实例归属、覆盖拒绝及环境恢复检查。

## 验证与失败记录

集中证据在 `docs/verification/B-story32-environment-baseline-fix/`。原失败诊断、具名夹具检查、Flyway 核验、自检首轮失败和修正后记录分开保存。

| 被测产品源码 | 实际结果 |
| --- | --- |
| `39ca09ce9f0c06556448b2ed8131853837504c51`，V1–V10 | Prepare 通过；18 项工具检查全部通过，包含 Verify、Start、Stop→Reset→Verify→Stop、校验和异常拒绝及 receipt 外键重置；无本次进程残留，端口关闭。 |
| `db0716aca42cd79e79b03adc5c5ce53667008610`，V1–V9 | Prepare→Verify→Start→Stop→Reset→Verify→Stop 全链通过，无本次进程残留，端口关闭。 |

MySQL 为 8.4.13，Java 为 17.0.18。新环境源码清单逐文件重算无差异，Prepare 使用的工具脚本 SHA256 与交付脚本相同；详见 `delivery-summary.json`。18 项是工具检查点，不累计为新增业务用例或 D/Q-14 通过数量。

首次使用离线构建时，本机没有缓存 POI 6.0.0，构建阶段失败；保留日志后使用项目 `-gs/-s` 正常解析依赖，再在另一个新环境复现原夹具失败。没有改动全局 Maven 配置。

新增自检首轮在 Reset/Verify 已停止 MySQL 后多执行一次 SQL，发生连接失败；修正为读取 Verify 当次已保存的具名断言，重新完整验证。该失败不冒充产品缺陷，原始结果保留。

## C 的唯一复验入口

**先由用户发布工具修复提交，再由 C 取得该固定提交；未发布前 C 无法从远端获取，不能声称已交付到 C 主机。**C 在一个新的独立 Git 克隆中检出交付的工具提交，不切换或覆盖现有 `F:\BMAD-C-cross-tab-identity-fix`、旧环境、证据或 stash。

推荐新目录 `F:\BMAD-C-s32-tool-20261119`。若已存在则停止，不覆盖。普通 Git 克隆及 `.git`/工作树检查沿用已批准方式，不使用共享 `.git/worktrees`，不改 ACL；需要时通过宿主正式权限审批授予该新目录写入权限。

工具提交和产品源码 SHA 是两件事：工作树 HEAD 为工具交付提交，Prepare 明确指定产品 `-Revision 39ca09...`。前端与该产品提交一致，后端也从该提交归档；不得因以后 main 前进而悄悄更换被测产品版本。

在 C 本机同一获准的 Windows 身份/DPAPI 上下文执行：

```powershell
$ErrorActionPreference = 'Stop'
$taskRoot = 'F:\BMAD-C-s32-tool-20261119'
Set-Location -LiteralPath $taskRoot
$p = @{
    Name      = 'c-s32-d-retest-01'
    Revision  = '39ca09ce9f0c06556448b2ed8131853837504c51'
    JavaHome  = 'D:\JAVA\jdk17'
    MySqlHome = 'C:\Program Files\MySQL\MySQL Server 8.4'
}
& "$taskRoot\scripts\Story32-Environment.ps1" @p -Action Prepare
& "$taskRoot\scripts\Story32-Environment.ps1" @p -Action Verify
& "$taskRoot\scripts\Story32-Environment.ps1" @p -Action Start
```

Prepare 已包含一次 Boot 健康检查并停止本次进程，Start 才保留服务运行。每步成功后才进入下一步；新环境名已存在时停止，不覆盖、不借用失败实例。C 的 MySQL/JDK 路径仅来自 C 已提供信息，B 不宣称已在 C 主机验证。

`runtime.json` 在新克隆 `.local/story32-environment/c-s32-d-retest-01/`。使用其中实际端口对接 Vite，不沿用旧端口。dev_student 凭据由 C 本机 Prepare 生成，不共享 B 的 DPAPI 文件，不输出密码或认证 token。认证消费与浏览器复验仍需遵守已确认的本机凭据边界。

完整工具自检（只用于工具，包含直接构造的取消回执 FK 夹具，不代表业务取消通过）：

```powershell
& "$taskRoot\scripts\Test-Story32Environment.ps1" `
    -Name 'c-s32-d-retest-01' -JavaHome 'D:\JAVA\jdk17'
```

自检应在 C 浏览器操作前、环境干净时运行，它会重置该新隔离环境。用户不要求 C 重复 B 已完成的工具自检；此入口供评审和需要时使用。

浏览器预检完成后，C 停止本次 Vite，再依次执行：

```powershell
foreach ($action in @('Stop', 'Reset', 'Verify', 'Stop')) {
    & "$taskRoot\scripts\Story32-Environment.ps1" @p -Action $action
}
```

任一步失败停止后续动作并保留记录；使用既有 Stop 处理该环境拥有的进程，不删锁、不关闭保护、不广杀进程。失败的 C 原现场不在本工具修复中重置或删除。若 Prepare 未完成，不调用要求 prepared 环境的 Reset/Verify。不得将这次工具链通过标为 D1/D2/C 或 Q-14 通过。
