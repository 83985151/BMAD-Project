# 隔离核验：B主机机制通过，正式Y尚未通过

2026-11-24。本文件区分“机制可用”和“C的实际执行环境已经满足冻结方案”，不把两者等同。未调用模型、未启动X/Y、未读取或传输认证材料，未改ACL或全局配置。

## 实际证据

- `initial-prompt-probe.json`：codex-cli 0.163.0，任务专属CODEX_HOME；禁用自动项目文档、记忆、bundled及已发现的82个技能路径。经正式审批后debug prompt-input退出0，JSON含测试提示，未检测到项目AGENTS/BMAD、技能目录或记忆标记。原始上下文只留本地，公开摘要只保留哈希；这些标记检查不是任意污染的完整证明。
- `filesystem-probe-success.json`：官方MXC profile、managed配置、根拒读；仅允许当前PowerShell/JDK/Maven精确目录读取。允许canary读取成功、禁止canary以UnauthorizedAccessException拒绝；没有读取真实上游材料或其他会话。
- 同任务CODEX_HOME中`codex mcp list --json`返回`[]`，apps=false。它证明本次探测没有配置的MCP，不代表未来模型会话所有工具路径已经审计。
- 失败保留：首次沙箱不能canonicalize任务home；第一次审批重试因未授权PowerShell运行目录而未启动canary。仅添加精确运行目录read后通过，没有放开仓库或用户根目录。详见两个failure JSON。

## 固定入口

从仓库根目录运行，两个探测目录都必须是全新目录。具体参数见脚本帮助/README；只允许为探测创建目录，不覆盖原证据。

```powershell
& ./scripts/experiment-a/Invoke-IsolationPromptProbe.ps1 -TaskHome '<新任务home>' -Workspace '<新独立工作目录>' -SkillRoots @('<宿主实际技能目录>')
pwsh -NoProfile -File scripts/experiment-a/Invoke-IsolationFilesystemProbe.ps1 -ProbeRoot '<另一新探测目录>' -PowerShellPath '<实际pwsh.exe>' -JavaHome '<JDK17>' -MavenHome '<Maven目录>' -MySqlHome '<MySQL8.4目录>'
```

## 正式开展仍须补齐

1. B与C在C的实际宿主重验同一版本配置。真正Y目录必须位于产品仓库之外；拒绝产品仓库、X、上游、评估器和其他会话路径；共享工具/依赖缓存/loopback数据库的正常使用也须实测。当前canary profile关闭网络，只用于拒读探测，**不可直接当开发配置**，尚未证明JDK/Maven/MySQL在正式隔离配置中的完整操作权限。
2. 同一最终配置同时检查初始注入、文件权限、MCP/Apps/浏览器等工具清单和官方审批策略，不能拼接不同探测配置当作完整Y证明。X、Y使用相同工具级别及认证/数据库权限，只在允许规划材料和BMAD工作流上存在预定差异。
3. 执行者自行使用官方登录，不复制B的auth文件；正式会话不resume本聊天。两组精确模型ID、推理设置、配置哈希、宿主/工具版本必须实际记录。模板中的null不是有效配置值。
4. X所用BMAD技能及其渲染依赖还须在允许材料范围内安装并记录版本、实际注入，不能给X放开整个当前产品仓库。原始五份规划材料已按冻结SHA封存，但不等于BMAD运行环境已验证。
5. 2026-11-16未开展，不补填日期。B/C落实新的同日执行和共同评审窗口后才可填写。任何一项无法证明即保留BLOCKED，不退回A重复确认既定业务。

## 官方依据

[配置参考](https://learn.chatgpt.com/docs/config-file/config-reference)、[记忆配置](https://learn.chatgpt.com/docs/customization/memories)、[权限配置](https://learn.chatgpt.com/docs/permissions)、[Windows沙箱](https://learn.chatgpt.com/docs/windows/windows-sandbox)。官方机制可用性与本次实际探测分开记录，不能只引用文档宣称现场隔离成功。
