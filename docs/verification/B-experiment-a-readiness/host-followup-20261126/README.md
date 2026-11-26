# 实验A：B候选宿主与现场交接（2026-11-26）

正式实验仍 **BLOCKED**，X/Y均未执行。针对PR98的宿主阻塞，本轮已找到B本机可运行MXC的候选路径，并由用户确认：**C可在2026-11-27 14:00–19:00（北京时间）现场使用B当前电脑**。这是设备和计划窗口确认，不是现场隔离或开跑批准。C原机失败记录原样保留，不反推其已修复。

## 本轮实际完成

- B本机Windows build 26200.9457；已安装桌面包26.1013.4894.0，CLI 0.163.0。补查当前运行进程路径已确认桌面版本为26.1013.4894.0；其后端为0.163.0-alpha.10.2，与PATH中的CLI 0.163.0不同。桌面后端二进制经CLI入口进行MXC canary也通过，仍不等于正式桌面会话隔离通过。与C原机桌面26.1120.50957不同，现场需登记实际版本并核对可比性。
- 现有脚本两次无模型MXC探测通过：最小授权与加入JDK/Maven/MySQL目录读取授权，均允许canary可读、禁止canary拒读。后者没有执行这些开发工具，不能称工具运行通过。
- 独立CLI初始输入探测退出0，无AGENTS/技能/记忆标记，canary存在；只是标记探测，不能证明完整上下文无污染，也不能代替实际桌面会话。
- 冻结双包仍各34文件、字节及哈希相同。没有重新打包，冻结产品SHA保持b468371b810d51adca5665023e19b035185a9738。
- 精确工具版本见[结构化摘要](summary.json)。未调用模型、未启动Boot/MySQL、未读取或复制凭据、未安装elevated或改ACL/全局配置。
- PR93固定版离线工具已从3b64e9e20eba8e619020694ec5b00aff8049366f导出到本机操作员目录。空记录实测为INCOMPLETE/BLOCKED、退出2，未预填现场PASS。

证据：[最小canary](filesystem-minimal.json)、[带工具目录授权canary](filesystem-tools.json)、[CLI输入探测](initial-prompt.json)。公共JSON省略本机绝对路径；原记录留在B受控.local目录。SHA256按归档原始字节计算，该目录已由.gitattributes设置-text，不做换行归一化。

## 现场固定入口（仅B/C操作员，不能注入候选会话）

在本机产品仓库根目录，读取 `.local/experiment-a-b-host-20261126/tools.json`。此文件仅含实际工具路径，没有凭据；C现场可用，不是跨机可移植配置。目录和现有失败现场都保留，不覆盖旧环境。

```powershell
$operatorRoot = Join-Path (Get-Location) '.local/experiment-a-b-host-20261126'
$tools = Get-Content -Raw -LiteralPath (Join-Path $operatorRoot 'tools.json') | ConvertFrom-Json
# 查看固定采集说明、模板；此时不得将本准备聊天作为Y
Get-Content -LiteralPath (Join-Path $operatorRoot 'fixed-preflight-tools/docs/testing/experiment-a/formal-preflight.md')
# B/C填写真实记录后核验；当前空模板应退出2
$env:PYTHONIOENCODING = 'utf-8'
python (Join-Path $operatorRoot 'fixed-preflight-tools/scripts/experiment-a/check_formal_preflight.py') (Join-Path $operatorRoot 'record.json')
```

工具副本是固定PR93版本，不依赖PR93是否已合并；不复制认证文件。实际effectiveConfig必须使用采集时的脱敏newSessionId绑定相应X/Y会话；会话重建须重新采集、更新哈希和受影响证据。完整记录仍只产生PENDING_JOINT_REVIEW。

## B/C现场执行顺序

1. B与C核对实际桌面宿主、版本和批准的权限配置；新会话实际初始注入必须可核验。新建Y目录于原仓库之外，不共享.git、索引、上游、答案和本交接材料。不要在产品仓库里打开Y。不要直接照抄CLI临时配置作为桌面可用证明。
2. B负责协助配置并核查目录拒读及独立的检索/MCP/Apps/浏览器/网络入口；C操作实际桌面会话留证。审批、安全规则和认证不移除，不用完全访问替代隔离。若桌面机制不能强制落实，保持BLOCKED，不盲重试、不启动模型。
3. 两组采用同一实际宿主、模型、推理与同等级工具权限；X仅增加批准材料和BMAD，核对实际技能注入及运行依赖。记录现场真实配置和工具清单，不能把本准备聊天的模型名当正式设置。
4. 对实际桌面最终权限检查工具、缓存、隔离Boot/MySQL、loopback和清理。旧冒烟仅作准备参考，本轮未重跑；不能把无网络canary配置当完整开发配置。
5. B/C共同查看原始证据。条件全部满足后，才按冻结方法Y→X、每组120分钟、最多两轮返工执行。预检和评审也占窗口，如不足以完成原方法则重新约同日窗口，不压缩组时或把跨日当同日。

两组迁往同一B桌面时，B/C按原冻结要求核对同宿主、模型/设置和工具权限；只有实际需要改变冻结方法才集中请A确认，不为一般设备核验另设一轮业务批准。实际桌面能力不足时保留具体阻塞，不转交C无限重试。

## 清理与责任

本轮没有启动服务；仅在新增.local目录写canary、非秘密配置与探测证据。B保留原记录及工具副本供C现场核对，不删除C原机证据或用户文件。以后运行冒烟或正式候选时只停止该次创建并记录的进程、核验释放的端口，按既有归属检查清理本次隔离数据，保留失败日志及原始结果。B承担配置/工具协助，C执行与归档，A处理必要方法变更及正式口径；不把B主机探测当C正式验收。

官方依据：[Windows沙箱](https://learn.chatgpt.com/docs/windows/windows-sandbox)、[权限与独立工具入口](https://learn.chatgpt.com/docs/permissions)。本机MXC路径已可探测，当前无需安装elevated备用方案；未修改全局配置。


## 合并PR99后能否直接开始：不能

PR99交付的是候选宿主、机制探测和操作员资料，并没有完成实际桌面X/Y会话的权限配置接线。尚无已部署并验证的桌面正式隔离配置，不能把下面的现场动作称作仅剩签字。

| 集中核验项 | 当前结论 | 一次性完成的动作与负责人 |
| --- | --- | --- |
| 设备及同日窗口 | 用户已确认 | C现场操作B电脑，11月27日14–19时；无需再询问同一设备窗口 |
| 活跃桌面及后端版本 | 已补查；后端canary通过 | B固定现场实际版本，两组不混用PATH CLI与桌面版本 |
| 桌面正式隔离配置接线 | 未实施/未验证 | B负责协助按官方支持方式将权限落实到实际新会话；不能仅修改CLI临时配置后声明桌面生效。工具未提供自动配置或验证能力时明确记录，不盲重试 |
| 正式Y初始上下文及全部访问入口 | 未验证 | B/C共同查看实际新会话注入和权限；不得使用已污染准备聊天，不向Y注入验收材料 |
| 模型、推理、会话及effectiveConfig绑定 | 待实际新会话采集 | C操作，B记录并一次核对两组；会话重建重新采集，不复用旧配置 |
| X的BMAD实际版本、注入及运行 | 未验证 | B准备获准材料及依赖，C验证实际宿主；仅X使用，Y权限不因此降级 |
| 最终权限下工具、缓存、loopback及隔离服务 | 未验证 | B协助C在实际配置中定向冒烟并清理，不能拿旧冒烟或只读授权冒充本轮运行通过 |
| 离线记录与原始证据共同核对 | 未完成 | 一次集中检查全部check。INCOMPLETE保持BLOCKED；完整仅PENDING_JOINT_REVIEW，B/C确认后才开跑 |

本聊天可运行本地终端与离线探测，但没有已经验证的控制入口可替代实际桌面新会话的配置和上下文采集，也不能替C制造真实会话证据。不得为消除等待把未知项改为PASS。新会话与真实工具能力未验证前，不承诺开跑；若预检占用后无法保留两组各120分钟及评审，重新约同日窗口。

B后续按此表集中解决技术项，并集中提交结果/具体阻塞，不再让C逐项回复同一准备问题。除确实需要改变冻结方法外，不重复找A确认已批准规则。


## 实际目录与草案运行补查（同一PR集中更新）

固定本机入口为 `E:/BMAD-ExperimentA-20261127`，已实际创建，原目录不存在才创建，未覆盖旧文件：

- `Y/workspace`：仅冻结基础34文件，逐文件字节匹配，无.git或当前main；Y口述仍由C按冻结输入提供。
- `X/workspace`：同一34文件，另有批准的五份冻结上游、冻结切片卡及22份受版本控制的BMAD运行文件。未复制当前产品实现、验收答案、个人custom配置或凭据。BMAD渲染器离线成功，但未执行实现工作流或调用模型。
- `X/home/config.toml`、`Y/home/config.toml`：实际配置草案。草案仅允许本组写入、技术工具读取及loopback，原仓库、另一组、操作员目录及原Codex状态拒读；尚未部署为桌面正式会话配置。模型值仍需真实会话采集，不猜填。
- `operator`：B/C原始证据和staging.json，候选配置拒读。操作员现有tools.json也已登记该根路径。

最新草案的CLI输入探测中，Y无BMAD/技能/记忆/原仓库AGENTS标记，X有预期BMAD标记而无原仓库AGENTS或记忆标记；仅是对应CLI入口探测。两组Java编译与运行、MySQL二进制执行、operator拒读、loopback连接和端口释放均实际通过。

**但工具运行仍有实质阻塞：Maven失败，不能开跑。** mvn.cmd和修正后的Java/plexus启动方式都在工作目录real-path规范化失败，尚未进入项目构建。独立Java诊断显示目录属性可读，但Path.toRealPath和NOFOLLOW_LINKS均AccessDeniedException。此结果缩小了触发位置，尚不足以认定具体系统根因；不将其误写成缺依赖、构建通过或只剩签字。未通过放宽整个磁盘或解除禁止路径解决它。

[完整阶段记录](staged-preparation.json)保存配置哈希、BMAD来源与原始失败；[Y运行结果](Y-staged-runtime.json)、[X运行结果](X-staged-runtime.json)记录各子检查，不能以启动器退出0掩盖Maven退出1。完整构建、实际隔离Boot/MySQL及最终桌面入口仍未验证。本轮未启动业务服务或数据库，未产生实验成绩。

当前C无需重复这些失败命令。B应先解决该规范化兼容性或提出符合原约束的替代技术路径，再集中与C做真实桌面核验；如必须改变冻结方法，由A/B/C一次决定。

后续单进程新编译诊断：C盘JDK、D盘Maven及E盘工作目录的Java toRealPath均AccessDeniedException，问题不局限于实验目录；原始输出哈希见staged-preparation.json。仍不能据此断言确切OS根因或承诺正式实验日期。
