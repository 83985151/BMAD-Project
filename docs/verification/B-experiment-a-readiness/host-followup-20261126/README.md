# 实验A：B候选宿主与现场交接（2026-11-26）

正式实验仍 **BLOCKED**，X/Y均未执行。针对PR98的宿主阻塞，本轮已找到B本机可运行MXC的候选路径，并由用户确认：**C可在2026-11-27 14:00–19:00（北京时间）现场使用B当前电脑**。这是设备和计划窗口确认，不是现场隔离或开跑批准。C原机失败记录原样保留，不反推其已修复。

## 本轮实际完成

- B本机Windows build 26200.9457；已安装桌面包26.1013.4894.0，CLI 0.163.0。安装包版本不等于已确认的当前桌面运行版本。与C原机桌面26.1120.50957不同，现场需登记实际版本并核对可比性。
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

当前设备可用不等于宿主差异已获方法批准。A/B/C应确认C原机到B本机及桌面版本差异是否影响可比性；若需更改冻结条件，先集中确认再执行。实际桌面能力不足时保留具体阻塞，不转交C无限重试。

## 清理与责任

本轮没有启动服务；仅在新增.local目录写canary、非秘密配置与探测证据。B保留原记录及工具副本供C现场核对，不删除C原机证据或用户文件。以后运行冒烟或正式候选时只停止该次创建并记录的进程、核验释放的端口，按既有归属检查清理本次隔离数据，保留失败日志及原始结果。B承担配置/工具协助，C执行与归档，A处理必要方法变更及正式口径；不把B主机探测当C正式验收。

官方依据：[Windows沙箱](https://learn.chatgpt.com/docs/windows/windows-sandbox)、[权限与独立工具入口](https://learn.chatgpt.com/docs/permissions)。本机MXC路径已可探测，当前无需安装elevated备用方案；未修改全局配置。
