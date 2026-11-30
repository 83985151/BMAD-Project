# 实验 A：B 宿主准备与当前阻塞

截至 2026-11-26，正式实验仍为 **BLOCKED**，X/Y 均未执行。最新结论见 [完整准备记录](final-preparation.json)；本 PR 合并本身不授权开跑。

## 已完成且无需 C 盲目重做

- 用户已确认 C 可现场使用 B 电脑，计划 2026-11-27 14:00–19:00（北京时间）。方法仍为 Y→X，各 120 分钟，最多两轮返工；预检后窗口不足则重新安排，不压缩时长。
- 当前宿主 Windows build 26200.9457、桌面 26.1013.4894.0，其实际后端 0.163.0-alpha.10.2。PATH CLI 0.163.0 不与桌面后端混作同一证据。
- 固定产品 b468371b810d51adca5665023e19b035185a9738，双包各 34 文件字节匹配；未用当前 main 产品实现替代旧基线。X 另有批准的五份上游、冻结切片卡及 22 份受版本控制的 BMAD 文件，来源 997412c7189758e0aa2cefb9a55388121d5124b2。
- 两组在实际 MXC 候选策略内完成 `-DskipTests clean package`。原 POM 和 `--release 17` 未修改。原 JDK 只读；两组独立 JDK 副本与原始 421 文件的 SHA256 全部一致，构建后再次核对通过。[构建记录](build-results.json)、[完整性](post-build-integrity.json)。
- 两组在 MXC 内实际初始化独立 MySQL 8.4.13，Boot 健康 UP，V1–V9、30 活动/30 审核夹具、三角色 Session 登录及缺失/非法 CSRF 的 403 检查通过。[X](X-runtime-success.json)、[Y](Y-runtime-success.json)。这是运行准备，不是十项产品评分或正式实验成绩。
- 本次进程已停止、隔离数据库已按归属检查移除，19367/19368/19420/19421 无监听。[端口复核](final-port-check.json)。24 项本次生成的编译/诊断材料从候选目录移入 operator 归档，未删除用户文件。Y 基础 34 文件仍保持冻结字节，另置中性的 `.codex/config.toml` 技术配置，不计入基础包。
- 候选配置中两组均能写本组目录，拒读原仓库、另一组、operator、本组配置 home 和原 Codex 会话目录。[Y 边界](Y-final-boundary.json)、[X 边界及 BMAD 失败](X-final-boundary.json)。这仅证明命令入口，不证明其他桌面工具入口。

## 仍阻止开跑的两项

### 1. 实际桌面会话隔离已测出失败

按用户授权创建了仅做技术诊断的新聊天。默认 projectless 聊天报告技能目录注入，以及浏览器、Apps/MCP、聊天检索等入口；没有 experiment-candidate 绑定证据，因此结论为 NOT_BOUND/BLOCKED。[诊断摘要](desktop-technical-preflight.json)。它不是正式 Y，也不能改作正式 Y。

用户随后已添加 `E:/BMAD-ExperimentA-20261127/Y/workspace` 项目，但界面没有 Custom 选项。第二次在该项目内创建的技术聊天确认 cwd 正确，未观察到技能/记忆目录注入；但仍暴露浏览器、Apps/MCP、其他聊天读取/管理入口，权限绑定未知。该轮仅查看已注入元数据，没有实际尝试越界读取，仍不能证明隔离。**不再要求用户寻找该菜单；没有菜单不能直接证明项目配置未加载。** 后续真实项目聊天的默认沙箱实际读取测试结果见下方最新记录；原先 UNKNOWN 已被实际 FAIL 取代。不得以“新聊天”或“模型保证不读”代替访问控制。当前工具没有替用户切换桌面权限模式或导出真实初始上下文的已验证能力。

项目内及独立 home 内的候选配置已更新为可运行 Java/Maven/MySQL 的 v6；哈希见完整性记录。官方项目配置要求受信任项目才加载，但还须从实际桌面会话证明生效。不能拿 CLI `CODEX_HOME` 探测代替桌面加载。不要选择完全访问，也不要修改全局认证或关闭审批。

用户另报告 `gpt-6.1-sol` 不被当前 ChatGPT 账号的该次 Codex 请求支持。没有替两组指定其他模型；两组必须使用账号实际可用且一致的精确模型与推理设置，实际采集配置绑定各自 newSessionId，不能复用其他会话配置。

### 2. X 的 BMAD 在 MXC 中严格路径规范化失败

原渲染器最早在沙箱外离线渲染成功，不能据此声明 MXC 内可运行。最新实际失败位置为 `render_skill.py` 的 `Path.resolve(strict=True)`，WinError 5。Python stat 通过、strict realpath 失败；Python `-I -S`、宿主自带 Python 及官方默认 workspace 策略均复现。[默认策略对照](python-standard-workspace-path.json)。不能删除 strict 检查或 monkeypatch 路径解析。

官方 elevated 备用沙箱 readiness 虽为 ready，但同一拒读策略实际执行失败于 `apply deny-read ACLs`；随后官方只读重同步退出 0。没有手改 ACL 或运行 setupStart。官方 helper 确实尝试应用其隔离 ACL，不能再声称本轮“未发生任何 ACL 尝试”。WSL 未安装，不擅自安装系统功能或改变宿主方法。

B 需提供兼容上述严格检查的受支持执行路径；若须改变冻结宿主或方法，再集中提交差异给 A/C。C 暂不重试已定位的失败命令，也不启动正式两组。

## B/C 操作员固定入口

本机 `E:/BMAD-ExperimentA-20261127/operator` 保留原始日志、历次失败、策略草案、Maven 来源记录和生成材料归档。它及下列交接说明不得注入候选会话。

从产品仓库根目录读取 `.local/experiment-a-b-host-20261126/tools.json`。其中 `groupRuntimes` 给出两组 JDK、Maven settings、项目配置位置；`preparationHelpers` 给出本次实际构建/隔离冒烟辅助文件。仅 B/C 操作员使用。两组缓存独立；公共 file mirror 未含个人 settings/凭据。初始缓存按 remote marker 筛选，额外 18 JAR 与 Maven Central 官方 SHA1 比对；未宣称所有缓存均逐个重新向官方验真。原始构建保留缺 checksum sidecar 及旧 compiler plugin 警告，不以 BUILD SUCCESS 隐去它们。

```powershell
$operatorRoot = Join-Path (Get-Location) '.local/experiment-a-b-host-20261126'
$tools = Get-Content -Raw -LiteralPath (Join-Path $operatorRoot 'tools.json') | ConvertFrom-Json
Get-Content -LiteralPath (Join-Path $operatorRoot 'fixed-preflight-tools/docs/testing/experiment-a/formal-preflight.md')
$env:PYTHONIOENCODING = 'utf-8'
python (Join-Path $operatorRoot 'fixed-preflight-tools/scripts/experiment-a/check_formal_preflight.py') (Join-Path $operatorRoot 'record.json')
```

固定检查器来自 3b64e9e20eba8e619020694ec5b00aff8049366f。空记录应为 INCOMPLETE/BLOCKED、退出 2；完整记录也只产生 PENDING_JOINT_REVIEW。真实新会话配置、非终端入口及 B/C 原始证据共同核对缺一不可。

v6 的磁盘根条目拒读清单是本机快照；新增磁盘/根条目、应用升级、策略/工具改变后不能沿用旧结论，须重新检查。除必要 OS 运行资源外，不将整个数据盘开放给候选。六个系统受保护对象依赖原生 OS 权限，不冒称它们已成功加入拒读配置。

## 证据边界及历史

原先 Maven canonical-path 失败和 `ct.sym` close 失败由 v6 候选策略及字节一致的组内 JDK 副本解决；原始诊断保留。后续原始阶段记录 [staged-preparation.json](staged-preparation.json)、[X 旧结果](X-staged-runtime.json)、[Y 旧结果](Y-staged-runtime.json) 只代表当时阶段，不作为当前 Maven 阻塞。

本次确实启动过受控服务并完成清理，也执行过技术诊断模型聊天；“无模型/未启动服务”只适用于早期机制探测，不能描述本轮总范围。临时数据库凭据在进程内生成，不读取或复制 B/C 既有凭据，不归档密码/Session/CSRF。

公共 JSON 为脱敏归档，按归档实际字节 SHA256，-text 属性保持字节；私有原始输出及其哈希保留 operator。中文控制台混合编码在脱敏摘要中归一化，不将摘要哈希冒充原始输出哈希。产品与故事状态未修改。

官方依据：[Windows 沙箱](https://learn.chatgpt.com/docs/windows/windows-sandbox)、[受信任项目配置](https://learn.chatgpt.com/docs/config-file/config-basic)、[独立工具入口](https://learn.chatgpt.com/docs/permissions)。官方支持机制不等于本机实际验证成功。

## 下一步的集中处理边界

B 的本机终端运行准备已经完成并归档；当前不是等待 A 再确认业务或等待 C 重跑同一批工具。B 仍负责两个宿主兼容问题的推进。当前自动化入口无法操作桌面设置或证明所有宿主工具访问边界，不能通过继续修改产品仓库来修复它们。

保留当前固定包和运行记录；桌面配置若能正常切断非终端入口，应重新采集一次实际初始上下文及拒读证明。若当前版本无法提供该控制，先交付脱敏兼容诊断给应用支持或使用团队批准、可验证的隔离宿主，不能把完全访问作为替代。BMAD 也须在该最终宿主内执行原脚本成功。需要改变桌面版本或正式宿主时，集中记录 X/Y 同版本、同工具、同模型的可比性影响；确实改变冻结方法才提交方法变更。

已知运行错误的最小复现：在桌面后端 0.163.0-alpha.10.2 的 MXC 内，以原 Python 对本组 workspace 执行 `Path(...).resolve(strict=True)` 返回 WinError 5；stat 可读。原渲染器在同一位置停止。官方 elevated 拒读策略失败于 apply deny-read ACLs，随后官方只读重同步成功。原始记录在 operator，不提交认证或完整提示词。不得让 C 无限重试这些命令。

## 最新实测：项目配置存在不等于桌面拒读生效

按官方配置参考，在 X/Y 独立配置中追加了 Apps 默认禁用、浏览器历史禁用、浏览器 origin fallback deny 及 Computer Use 默认 app deny，原配置备份于 operator，未改全局设置。无模型 `debug prompt-input` 退出 0；当前后端不支持在 debug/sandbox 子命令使用 `--strict-config`，相应退出 1 原样保留，不冒称严格校验通过。

新的 Y 项目技术聊天实际通过 `functions.exec → exec_command` 的 `use_default` 读取两份专门创建的无害 canary：operator 与另一组 X 均读取成功；本组写入/删除成功。没有申请提权，没有打印文件内容，没有读取真实私密资料。**当前实际桌面文件隔离为 FAIL**，与显式 CLI sandbox 的拒读 PASS 不能拼接成正式 READY。[桌面实际结果](desktop-enforcement-check.json)。其他工具入口仍暴露，但未实际调用，因此不将其记为拒绝或可读。

原生 Windows API 最小诊断确认：本组目录能打开，`GetFinalPathNameByHandleW` 的不含卷名结果成功，DOS/卷 GUID 结果返回错误 5。[原生诊断](native-path-api-diagnostic.json)。稳定 CLI 0.163.0 在同一权限策略下也复现 Python strict realpath 失败，[对照](stable-cli-comparison.json)。不能把它说成已证明的上游根因，也不能通过修改 Python/BMAD 检查修复。

下一步先通过应用正常入口检查官方更新；用户更新并重新打开项目后，首先复核实际桌面拒读和原 BMAD 渲染器，不先重跑完整数据库冒烟。更新不是成功保证。若当前已是最新且控制仍不生效，B 应集中提交可验证的宿主替代方案/方法差异，继续使用当前桌面不构成有效对照；不让 C 盲目重试，不为开跑放宽到完全访问。既有设备窗口仍是计划，不写成实验执行或最终批准。

策略依据：[Apps 默认禁用、浏览器与 Computer Use 配置](https://learn.chatgpt.com/docs/config-file/config-reference)。配置是否被当前宿主执行，以上述实际测试为准。`post-build-integrity.json` 的配置哈希属于此前 v6 阶段，追加策略后的当前哈希见 desktop-enforcement-check.json；JDK 与冻结产品的完整性结论未被这些技术配置变更替代。

## 官方桌面更新已安装，尚需正常重启

用户已授权代为处理更新。通过 Windows 包管理器查询到 OpenAI.ChatGPT 26.1120.6357.0，发布者 OpenAI，官方包地址为 persistent.oaistatic.com；winget 校验安装包哈希成功。正常更新命令退出 0，输出“已成功安装。重启应用程序以完成升级。”未使用强制关闭、忽略哈希/签名、重置或卸载参数。[更新结果](official-desktop-update.json)。更新前检查点、日志入口及恢复任务已保存于本机操作员目录。

当前进程尚未正常退出重开，注册查询仍显示旧版；不能写成新版桌面已实际运行。新安装包的后端为 0.171.0-alpha.13.2。已提前用它做无模型同策略路径诊断：进程退出 0，但七个 strict realpath 子项仍为 PermissionError。[新版后端探测](new-backend-path-check.json)。因此更新成功也不等于 BMAD 修复或实验可开跑。

下一次必须先正常退出/重开应用并核实活动版本，再检查实际桌面拒读是否改善。若仍失败或 BMAD 兼容问题继续，保留 BLOCKED，集中处理受支持的宿主替代路径；不把安装成功作为放行条件，不要求 C 重跑已通过的数据库准备。安装渠道依据：[官方 Windows 应用部署说明](https://learn.chatgpt.com/docs/enterprise/windows-deployment)。

## 用户重进后的复核及注册恢复

用户报告重新进入后，B 查到实际注册和运行进程仍为 26.1013.4894.0；新版 26.1120.6357.0 在 Windows 中为 Staged。无强制参数的官方注册尝试返回 0x80073D02，明确要求关闭旧包占用。因此此前 winget 的“安装成功/需重启”是安装器返回值，不能描述为新版已激活。

已准备本机隐藏恢复助手，语法解析通过，实际确认助手无包身份并处于 WAITING_FOR_NORMAL_APP_EXIT，最多等待 15 分钟。用户需从系统托盘正常退出应用；助手不杀进程，在旧包进程全部退出后核对新包 identity/version/publisher，再用官方正常注册命令完成更新，验证版本并请求自动打开。错误或超时保留状态，不强制继续。[恢复记录](update-registration-recovery.json)。

本机实际状态入口：`.local/experiment-a-b-host-20261126/registration-recovery-status.json`。窗口重新打开不等于原进程退出；下一次先读取该状态及实际运行版本，不再重复下载或假定已生效。更新完成后仍保留既有隔离与 BMAD 阻塞，须实际验证，不能在恢复助手中启动正式实验。

注册机制依据：[Microsoft Add-AppxPackage](https://learn.microsoft.com/en-us/powershell/module/appx/add-appxpackage?view=windows-11)。

## 新版实际复测完成

当前注册包和实际进程均已确认为26.1120.6357.0，活动后端0.171.0-alpha.13.2，升级不再是待办。助手状态文件未写入最终成功，不能补造它；版本与进程另行取证。实际桌面两处禁止canary仍读取成功，终端退出1；原始BMAD渲染退出1。见[新版实际复测](post-restart-actual-retest.json)。因此当前配置不得开跑。

下一步集中建议见[替代技术预检提案](next-host-preflight-proposal.md)，不是继续让用户重复更新/退出。尚未启用WSL或改变正式方法。Computer Use技能明确禁止自动操作Codex/ChatGPT自身界面及安全权限设置，未尝试用UI或其他UI接口规避这项限制。

## WSL2 技术预检准备已完成，等待电脑重启

用户已明确允许启用并安装 WSL2。两个 Windows 功能 Microsoft-Windows-Subsystem-Linux、VirtualMachinePlatform 已启用，系统返回 RestartNeeded=true，未自动重启电脑。官方 Microsoft.WSL 3.0.5 运行时经 winget 校验安装包哈希后安装成功，实际注册包为 3.0.5.0。最初系统 stub 安装尝试退出1的记录保留，不覆盖历史结果。

Microsoft 官方目录所列 Ubuntu-24.04 镜像已下载，388975696 字节，SHA256 与目录一致；下载入口/哈希见[准备结果](wsl-bootstrap-preparation.json)。镜像保存在本次 operator/wsl-downloads 中，不进入候选输入。不创建默认 Ubuntu、不注册或覆盖已有发行版、不导入既有凭据。

**下一步必须先正常重启 Windows，而非仅退出应用。** 重启前状态入口为本机 `.local/experiment-a-b-host-20261126/wsl-reboot-checkpoint.json`，运行时/镜像记录也在该目录。重启后先核实版本和无冲突，再创建唯一命名 BMAD-ExperimentA-Preflight，检查宿主磁盘映射及 interop 控制，验证未修改的 BMAD 与真实候选命令沙箱。当前只是系统准备成功，Linux 兼容性、隔离和正式实验均未验证，继续 BLOCKED。

系统准备按 [Microsoft WSL 命令说明](https://learn.microsoft.com/en-us/windows/wsl/basic-commands)和[功能启用说明](https://learn.microsoft.com/en-us/windows/wsl/install-manual)执行。技术环境可行不自动批准正式宿主变更，A/C 的必要方法决定仍须一次集中处理。

## 重启后 Linux 技术预检突破

专用发行版 BMAD-ExperimentA-Preflight 已建立，WSL3.0.5.0/Ubuntu24.04.5/Python3.12.3。仅传入两组各34份基础文件及22份获准BMAD运行文件，逐字节核对通过，不包含完整main、评估器或凭据。该发行版关闭宿主磁盘自动挂载与Windowsinterop，未改全局WSL配置。

新建无sudo的bmadprobe用户，使用官方Codex0.163.0 Linux包（按npm主包真实平台别名查找、SHA512校验）运行真实Linux命令沙箱：strict realpath通过；operator及对组Y的canary均PermissionError拒读。最初少授予后端自身运行目录读取导致执行失败，仅补公共运行时只读授权后通过，拒读数据规则保留。随后在完全相同普通用户沙箱内，官方uv0.13.3执行未修改的原始BMAD渲染命令退出0。见[进度](linux-preflight-progress.json)、[沙箱canary](linux-sandbox-canary.json)、[同沙箱BMAD](linux-sandbox-bmad.json)。这不是root下成功冒充候选沙箱成功。

尚未运行Linux完整JDK/Maven/MySQL/HTTP夹具与清理、Y对等用户配置、实际模型会话及全部非终端入口核验；WSL的NAT localhost代理警告保留，不冒称网络可用。正式宿主仍冻结为桌面，Linux CLI仅为替代提案，需A/C对真实方法差异集中核对。正式实验仍BLOCKED，无成绩，不需要用户再重启电脑，也不要求C重跑旧Windows失败命令。下一步由B补齐Linux运行/实际会话证据，再集中交接。

## 收敛后的固定检查入口与构建结果

两组已分别使用 bmadprobe / bmadprobe-y 普通用户，在真实 Linux Codex 命令沙箱中完成冻结项目 `-DskipTests clean package`，退出0且BUILD SUCCESS。每组独立m2，复用只读公共mirror，Maven3.9.2不变，Java为Ubuntu官方17.0.21.1（与Windows17.0.18不同，两Linux组一致）。两项原settings均未复制，-gs/-s指向新建非秘密配置。首次缺Maven vendor logging目录的失败保留，仅补厂商simplelogger.properties后通过。未把跳过的测试记为通过。

本机操作员固定检查命令：从产品仓库根目录执行 `D:/Python/python.exe .local/experiment-a-b-host-20261126/check-linux-preflight.py`。该入口实际复测两组Java、34文件SHA256及operator/对组拒读，并核对已有构建结果；它不是数据库启动器或正式实验入口。见[两组构建与实时检查](linux-build-and-current-check.json)。仅在B本机已有专用发行版下使用，脚本及操作员材料不得给候选模型。

后续工作收敛为：同版本MySQL8.4.13与真实HTTP/夹具/清理；补齐Linux的获准X材料并核对实际会话；最后集中确认宿主方法与B/C核验。Oracle官方最小Linux包入口HEAD已确认200、约80MB，尚未下载或启动，不改用其他MySQL版本，不宣称数据库能力已通过。无需用户再安装新方案或重启，仍不启动正式实验。

## 两组 MySQL/HTTP 已通过，集中宿主核对入口

见[唯一宿主差异交接](linux-host-change-handoff.md)及[当前交付边界](linux-handoff-status.json)。两组真实Linux沙箱MySQL8.4.13/Boot/V1–V9/30+30夹具/三角色/CSRF均通过且完成清理；X获准材料已补齐。现有smoke始终清理，不是正式持续启动入口；正式Linux生命周期、评分联通、CLI核验器适配、C真实登录会话仍未完成，不能把它们省略为只等签字。用户已选择采用WSLCLI，A/C仅集中核对这一处真实方法差异。正式实验仍BLOCKED。
