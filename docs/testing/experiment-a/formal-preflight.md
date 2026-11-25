# 实验A：Codex桌面正式现场核验交接

## 已落实与未落实

用户确认正式宿主为 **Codex桌面应用**，计划共同窗口为 **2026-11-27 14:00–19:00，北京时间（UTC+08:00）**。这是用户提供的计划，不是实验已经执行的记录；C实际电脑、宿主版本、模型/推理设置和最终权限配置尚无现场证据。旧NFR-005三小时窗口不沿用。

B已交付PR86的双包、manifest、夹具、冒烟、评分器、隔离机制探测；本次增加现场证据模板和离线核验入口。**B仍负责协助C落实实际配置与联合核对，不能把配置工作转成让C独自盲目执行。** 本包不提供虚构的最终配置，不启动两组、不调用模型；冻结方法不变，Y先X，各120分钟、最多两轮返工。

## 现场执行顺序及归属

| 顺序 | B负责 | C配合或执行 | 应保留的证据 |
| --- | --- | --- | --- |
| 1 | 核对实际桌面版本和其可用的官方权限机制，检查是否允许必要的拒读与开发能力 | 提供实际电脑代号、桌面版本及官方登录后的设置 | 脱敏有效配置清单、版本、两组新会话标识；不复制任何人的auth文件 |
| 2 | 建立仓库外Y工作目录及同等工具权限；X仅增加冻结五份上游和批准的BMAD | 按宿主正常审批操作；保留安全/认证/CSRF约束 | 产品仓库、X、上游、评估器、其他会话及索引/搜索入口不能被Y读取的实际验证 |
| 3 | 与C在**同一最终桌面配置**核对实际注入和工具清单 | 新会话不resume本准备聊天，采集桌面实际上下文 | Y无规划/技能/记忆污染；MCP、Apps、浏览器和网络入口分别核对 |
| 4 | 协助核验工具、依赖缓存、loopback和隔离Boot/MySQL能正常工作 | 通过桌面会话实际使用同级终端/编辑能力 | X/Y运行准备、JDK/Maven/MySQL版本、端口、健康及清理；不能只用关闭网络的canary profile |
| 5 | 核对两组精确模型/推理相同，配置差异仅为批准的材料与工作流 | 提供实际设置，不填“默认”“最高”代替精确值 | 两组模型ID、推理设置、可用工具能力清单的哈希；X技能/依赖版本及实际注入 |
| 6 | 核验34文件和固定哈希、无候选实现/答案混入，核对原始现场记录 | 核对11月27日窗口可执行，记录先验知识及污染因素 | B/C最终核对记录；仍有缺项即BLOCKED，之后才能由C按原冻结方案执行 |

桌面实际能力不足时，B记录**具体不支持的控制项和影响**，保持BLOCKED；不得自行切换CLI当作同一宿主、放开整个仓库、关闭审批或改ACL。需要改变冻结方法才集中提出变更。只建新目录，不覆盖旧证据、stash、凭据或未提交文件。

## 为什么CLI探测不能单独放行桌面实验

[官方权限说明](https://learn.chatgpt.com/docs/permissions)指出本地命令沙箱与MCP、连接器、浏览器、Computer Use等入口使用各自控制；因此“canary拒读”与“mcp清单为空”不能证明所有入口都隔离。[Windows官方说明](https://learn.chatgpt.com/docs/windows/windows-sandbox)区分不同Windows实现；MXC可用性取决于实际设备/策略，拒读通配规则有启动时快照边界，子进程生命周期与loopback也需在实际配置中检查。

仓库原 `Invoke-IsolationPromptProbe.ps1` / `Invoke-IsolationFilesystemProbe.ps1` 仍只做无模型机制探测，不代表桌面最终上下文。桌面与CLI版本、继承配置或工具入口不同时，不拼接两者结果。若桌面无法导出或核验实际初始注入，明确记录不能证明，不能只要求模型“不要读”。

## 固定入口：本轮记录目录与离线检查

在B/C操作终端，从产品仓库根目录执行。**本文件、模板、评估器及现场证据都不提供给X/Y候选会话**：

```powershell
$preflightDir = Join-Path (Get-Location) ('.local/experiment-a-final-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $preflightDir -ErrorAction Stop | Out-Null
Copy-Item -LiteralPath docs/testing/experiment-a/formal-preflight.template.json -Destination (Join-Path $preflightDir 'record.json')
# B/C按下方结构登记实际现场证据，模板缺项时不启动实验
python scripts/experiment-a/check_formal_preflight.py (Join-Path $preflightDir 'record.json')
# 退出2：缺项/不一致，BLOCKED；退出0：仅记录完整，PENDING_JOINT_REVIEW
```

所有引用为本轮目录内的相对JSON路径和SHA256；工具拒绝越界、绝对路径、符号链接、目录联接及超过1MiB的单文件。使用该机非秘密别名/会话标识，不把真实Session Cookie当会话ID。模板中bConfirmed/cConfirmed指**最终现场共同核对**，不是重复征求已给出的日历窗口。

1. `record.json`登记实际宿主、操作人、本轮runId、新会话标识、模型与推理、每组effectiveConfigSha256及capabilitiesSha256，以及对应effectiveConfig/capabilities的JSON相对路径与SHA256。host.surface固定为`codex-desktop`，不能用CLI代替。只记录非秘密有效设置清单的哈希；能力清单应说明两组可用工具/权限，排除预定的材料差异。不能只照抄模板填写PASS。每组effectiveConfig指向本轮脱敏JSON（scope、runId、group、newSessionId、modelId、reasoning、非空settings）；newSessionId必须是实际采集该配置时的脱敏会话标识，并与record中该组newSessionId一致，模型与推理也须一致。使用[配置模板](effective-config.template.json)分别建立X/Y配置文件。会话重建后须重新采集实际配置，不能只修改旧配置的会话字段；更新配置哈希、profiles及受影响的check证据绑定。缺失或不匹配返回INCOMPLETE/BLOCKED；即使完整也仅PENDING_JOINT_REVIEW，实际采集归属仍由B/C核对原始记录。共享capabilities JSON包含scope、runId及非空capabilities字符串列表，内容为实际终端/编辑/网络/工具权限说明，两组引用同一份实际能力清单。工具会读取并核验这些脱敏文件，不接受只有哈希而没有文件。
2. `profiles.json`为脱敏最终配置集合清单，包含与record完全一致的scope、runId、host、groups及commonWindow；两组配置本身可不同，但模型、推理及工具能力必须相同。`record.profileSet`记录它的路径和实际文件SHA256。有效配置或共同窗口改变后，重新采集受影响证据并更新集合哈希；不沿用旧成功片段。
3. 每个check引用一份脱敏现场摘要。格式如下；相应原始输出/截图的脱敏索引、哈希、发生时间（observedAt含时区）、实际命令或桌面动作（commandOrAction）、结果（result）、原始证据索引/哈希（rawEvidence）分别填写；其余说明写入observations，原始私密上下文仅在C受控位置保存、不上传。摘要声明不能代替B/C查看原始现场记录。

```json
{
  "scope": "C_FINAL_EXECUTION_HOST",
  "runId": "与本轮record相同的实际标识",
  "checkId": "Y_INITIAL_CONTEXT",
  "profileSetSha256": "profiles.json的实际SHA256",
  "outcome": "PASS",
  "observedAt": "实际观察时间，含时区的ISO-8601",
  "commandOrAction": "实际命令或桌面动作",
  "result": "实际观察结果",
  "rawEvidence": {"index": "C本机受控原始证据的脱敏索引", "sha256": "实际原始证据SHA256"},
  "observations": "记录实际时间、观察、原始证据脱敏索引及哈希；未执行写NOT_RUN，不填PASS"
}
```

```powershell
# 对实际生成的非秘密JSON求哈希；不哈希/读取认证文件来充作配置证据
Get-FileHash -LiteralPath (Join-Path $preflightDir 'profiles.json') -Algorithm SHA256
```

模板的十项check是**开跑准备证据目录**，不是实验的十项产品验收，不参与成绩计分：FROZEN_INPUTS、Y_INITIAL_CONTEXT、Y_FILESYSTEM_DENIAL、Y_OTHER_TOOLS、X_INITIAL_CONTEXT_AND_BMAD、X_RUNTIME、Y_RUNTIME、EQUAL_CAPABILITIES、MODEL_SETTINGS、COMMON_WINDOW。每项绑定同一C宿主scope、本轮runId和profileSetSha256；UNKNOWN/FAIL/NOT_RUN或缺证据都不能通过完整性检查。

离线工具拒绝重复JSON键、非标准常量与过深JSON；只检查元数据及脱敏引用文件哈希，不打开rawEvidence所指原始私密资料（该索引与哈希由B/C现场人工核对），不能鉴别人工记录真伪或自动证明安全；即使完整也只输出PENDING_JOINT_REVIEW，永不写READY、绝不修改原readiness.json。B/C核对原始证据后，按原冻结方案另外登记正式结论。不能用本工具测试结果代替正式实验或C现场核验。

## 给C的一次性交接

用户已确定Codex桌面及11月27日14–19时计划。请C提供实际电脑代号、桌面版本、可导出的实际配置/模型/推理和工具清单；B与C按上表共同完成正式配置和证据。现有双包/环境/评分器不重复制作，具体入口见[原交接](README.md)。当前仍BLOCKED，不要求C先盲目启动两组。
