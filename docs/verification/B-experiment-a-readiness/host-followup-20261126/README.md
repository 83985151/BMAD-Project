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

### 1. 实际桌面会话隔离尚未证明

按用户授权创建了仅做技术诊断的新聊天。默认 projectless 聊天报告技能目录注入，以及浏览器、Apps/MCP、聊天检索等入口；没有 experiment-candidate 绑定证据，因此结论为 NOT_BOUND/BLOCKED。[诊断摘要](desktop-technical-preflight.json)。它不是正式 Y，也不能改作正式 Y。

用户随后已添加 `E:/BMAD-ExperimentA-20261127/Y/workspace` 项目，但界面没有 Custom 选项。第二次在该项目内创建的技术聊天确认 cwd 正确，未观察到技能/记忆目录注入；但仍暴露浏览器、Apps/MCP、其他聊天读取/管理入口，权限绑定未知。该轮仅查看已注入元数据，没有实际尝试越界读取，仍不能证明隔离。**不再要求用户寻找该菜单；没有菜单不能直接证明项目配置未加载。** 下一次仅针对真实项目聊天核对配置来源、权限和工具入口。不得以“新聊天”或“模型保证不读”代替访问控制。当前工具没有替用户切换桌面权限模式或导出真实初始上下文的已验证能力。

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
