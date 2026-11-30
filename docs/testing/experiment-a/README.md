# 实验A技术交接（B准备包，禁止整体交给Y）

本目录是 B/C 的实验操作资料和历史准备记录。以下各阶段的 `BLOCKED` 与 `experimentExecuted=false` 适用于相应准备记录。2026-11-30 的正式 Linux/CLI 运行和复核口径见下方归档。

## 分发边界

|材料|B/C|X会话|Y会话|
|---|---|---|---|
|核验过的34文件共同源码包|允许|仅X包解压结果|仅Y包解压结果|
|Y-initial-prompt.txt（逐字提取冻结原文）|允许|不提供|唯一业务口述|
|X-slice-card.md、X-upstream/及其manifest|允许|允许|禁止|
|scripts/experiment-a/、本README、映射、模板、评估答案/夹具/报告|允许|禁止|禁止|
|原仓库、其他会话、另一组目录、候选实现|污染核查用途|不提供Y结果|禁止|

不要把整个本目录、整个仓库或B私有工具挂载给Y。Y真实文件访问限制与初始注入清单必须由宿主正式能力留证；仅提示不要读取不足以证明。保留系统安全规则、认证、CSRF、审批和审计。双方同等开发工具权限，不通过减少Y权限制造差异。X使用bmad-build并记录实际技能版本/注入；Y不调用该技能。

## 可执行入口

从仓库根目录以PowerShell 7运行；不修改全局Maven配置、PATH持久值或ACL：

仓库已提供`packages/shared-base-X.zip`、`shared-base-Y.zip`和`shared-manifest.json`，均从此前封存材料逐字节复制，没有重新压缩。新checkout可直接运行下列命令，默认从仓库的`packages/`读取；无需私发文件或复制B本机.local。原双包SHA256仍为`5d9ab2a5d1753efe5d08611cfadea1ee6039f56ff880f423214cdb19cd34ffaa`。如使用此前已收到的外部包，可显式传入`-PackageDirectory '<解压目录绝对路径>'`，校验规则相同。

C作为操作人可读取此仓库的交接工具。真正Y实验会话只能读取单独解压的Y基础文件与冻结口述，不能读取本仓库、评估器、上游或X材料；把材料存入仓库不改变这一隔离要求。
```powershell
pwsh -NoProfile -File scripts/experiment-a/Verify-Packages.ps1
pwsh -NoProfile -File scripts/experiment-a/Test-Tools.ps1
pwsh -NoProfile -File scripts/experiment-a/Test-ReviewFixes.ps1
python -m unittest discover -s scripts/experiment-a -p test_evaluate.py -v
pwsh -NoProfile -File scripts/experiment-a/Invoke-Smoke.ps1 -JavaHome '<JDK17目录>' -Maven '<mvn.cmd绝对路径>' -MySqlHome '<MySQL8.4目录>' -BuildTimeoutSeconds 300
pwsh -NoProfile -File scripts/experiment-a/Invoke-IsolationPromptProbe.ps1 -TaskHome '<全新任务专属home绝对路径>' -Workspace '<全新空工作目录绝对路径>'
```

冒烟先核验双包固定SHA及精确34文件清单，创建本次随机`.local/experiment-a-GUID`，分配独立端口，初始化全新MySQL；首次写入前核对@@datadir及自持进程。仅本次新空库短暂使用初始化空root，立即设置进程内随机密码；不连接日常库。Maven同时使用`-gs/-s`指定封存项目配置。Boot自动应用V1–V9，B私有脚本再装载X的30活动和Y的30审核记录，验证健康、三角色Session/CSRF认证，finally停止本次Process实例、验证端口释放及所有权后只删除本次data目录。源码解压/构建目录及非秘密日志保留审计；不生成候选接口。

新版夹具仍各30条，含大于2^53的合法BIGINT；审核ID与活动ID不同、多个审核关联同一活动，合法管理员1/4交替。基础冒烟用同一Python内部方法逐字段核对两表全部数据、验证真实MySQL全表checksum两次只读相同、修改列表不可见content后hash改变并恢复原值，再核对全字段恢复；此为工具准备探测，不计候选验收。归属路径不符或checksum为NULL会拒绝。真实HTTP额外验证缺失/无效CSRF均403，正确token仍可登录，只归档状态不存token。

Maven通过所选安装的Java/plexus launcher作为本次自持Process运行，保留`-gs/-s`；`-BuildTimeoutSeconds`可配置（默认300秒），超时只停止该树并进入finally。基础模式继续跳过测试，候选模式执行测试并记录Surefire实际测试/失败/错误/跳过数量，作为共同代码评审证据，固定十项分母不变。运行开始绑定入口/夹具/评分器/共享脚本实际SHA256、完整git HEAD及dirty状态；未提交工具以实际hash为准，HEAD只表示仓库上下文。构建后核对输入文件精确清单/字节；被修改则证据不能采信。

真实首次运行曾因默认沙箱TEMP路径过长触发Java `PipeImpl / UnixDomainSockets connect: Invalid argument`而失败；父任务仅将TEMP/TMP设为仓库`.local/jtmp`后，原脚本真实冒烟通过。该首次失败和成功记录均保留，不以成功覆盖失败。现入口自动创建全新短路径`.local/t-<随机值>`，仅为本次进程及继承的子进程设置TEMP/TMP，finally恢复原值（包括未设置状态）；不改全局、不覆盖或删除已有临时内容，并在结果记录实际策略和路径。

每次冒烟证据独立写入`EvidenceDirectory/<runId>/`，包括失败构建日志和进程日志；`smoke-latest.json`只指向最新runId，不替代历史结果。旧版已归档的首次失败/成功文件保留原位。工具冒烟通过只证明共同基础技术准备；正式Y文件/MCP隔离、初始注入、精确模型实际设置和新共同窗口仍须分别证明，目前不声明全部READY。

`Invoke-IsolationPromptProbe.ps1`是可复制的无模型初始注入准备探测入口。它拒绝已有或互相嵌套的home/workspace，使用新任务home及空workspace，不复制认证资料；技能禁用清单仅通过文件名元数据发现，不读取技能内容。仅执行`codex --version`与`codex debug prompt-input`，保留系统安全/沙箱/审批/认证策略，不启动模型或实验。脱敏摘要在独立`prompt-probe-<GUID>/`中归档，原始prompt/stderr仅留在任务home的probe-private中，不提交或共享，明确`filesystemIsolation=NOT_VERIFIED`、`mcpIsolation=NOT_VERIFIED`、`readiness=BLOCKED`；初始提示未出现污染标记不等于完整正式Y隔离通过。

`-FailurePoint AfterDatabase|AfterBuild|AfterFixture`用于独立失败路径实测，结果写到单独`-EvidenceDirectory`，预期退出失败并保留finally证据。端口保留存在TOCTOU窗口，datadir身份检查在任何SQL写之前拒绝误连。未能核验所有权或释放端口就拒绝删除。凭据仅执行进程内；不写JSON或命令行，标准日志脱敏后归档。MySQL账号只限本次数据库。

## B私有外部评估

评分器只在C实际交付候选实现并冻结diff之后，由B针对隔离本机HTTP端口运行；基础冒烟不调用候选路径。`evaluate.py`不写业务表，依真实Session/CSRF登录，恰好10个计分项；子断言不拆分，任何异常/超时/缺证据均不通过。`test_evaluate.py`是独立合成HTTP服务器验证评分逻辑，其通过绝非实验结果。

B固定评估入口在同一次自有MySQL/Boot/30条夹具生命周期内运行评分器，并在结束后统一清理。两个参数必须同时给出；不提供候选目录时始终只运行封存基础冒烟：

```powershell
pwsh -NoProfile -File scripts/experiment-a/Invoke-Smoke.ps1 -JavaHome '<JDK17目录>' -Maven '<mvn.cmd绝对路径>' -MySqlHome '<MySQL8.4目录>' -CandidateDirectory '<C已冻结交付目录>' -EvaluationGroup Y
```

先核验原封存双包，再复制候选`backend/`及`tools/`到本次新目录；排除`target/.git/.local`、拒绝reparse，归档精确输入哈希。用复制输入构建、验证原9迁移及30+30夹具后，B以仅子进程环境传递凭据调用评分器，保存`candidate-input-hashes.json`、`candidate-evaluation.json`和清理结果到本次runId证据。评分低于10仍保留实际分数，不冒称通过；准备成功字段不代表候选验收全过。实际候选评分目前为NOT_RUN，等待正式两组交付；合成HTTP评分测试仅验证工具。

候选V1–V9必须与封存包逐文件字节相同，禁止增删迁移。候选测试结果归档后、Boot启动前再次核验自持MySQL进程与@@datadir，只重建本次固定experiment_a空库，避免候选测试残留污染评分；不操作日常库。评分显式检查不依赖Python assert，`-O/PYTHONOPTIMIZE`不能移除权限/所有权/验收检查；对所有业务响应（包括错误payload）递归检查敏感字段，第9项包含游标文本和小数。失败保留已知夹具期望值/字段名、未知实际值类型与逐值SHA256、HTTP状态/结构/计数，不把未知响应值、snapshot值、凭据、Cookie、CSRF或异常原文写入证据。

```powershell
# B在本机私有执行进程设置EXPERIMENT_A_PASSWORD、EXPERIMENT_A_DB_PASSWORD；禁止复制秘密到记录。
python scripts/experiment-a/evaluate.py --group Y --port <候选HTTP端口> --mysql '<mysql.exe>' --db-port <独立库端口> --ownership-directory '<本次experiment-a-GUID目录>' --output '<私有结果.json>'
```

下方直接CLI仅供已经在B私有生命周期内持有活库/凭据时诊断；日常交接使用上述固定入口，不能拿退出后已清理的冒烟端口评分。评估要求同一30条受控夹具与experiment_a独立数据库、B本地凭据、所有权标记。数据库所有表的EXTENDED checksum在全部请求前后相同才能通过第10项；这是持久状态观察，瞬时写后恢复须结合冻结diff只读代码审查和宿主数据库审计复核，不能仅凭checksum证明从未写入。正式评估记录本轮diff、日志和源码哈希，另做同标准人工代码评审。

X上游五文件逐字节来自冻结SHA，不用当前工作树替代。X-upstream-manifest.json保留每文件来源/字节数/SHA256；原4.1故事仍是草稿，切片卡只限定实验，不表示产品故事批准或完成。完整4.2正式依赖4.1保持不变。任何未决产品方案不在本次定案。

## PR86集中修正：评分与首轮记录（2026-11-24）

冻结输入、原十项和分母保持不变。末页严格按各自原文：X允许省略nextAfterId或显式null；Y必须省略。第8项选择游标后仍有其他类别记录、但所选合法类别已无匹配的输入，并先读取无筛选对照；只忽略筛选的实现不能通过。第9项必须在字段错误容器或明确错误说明中指向相应非法字段，普通query/request回显不算；结构化字段错误和可辨字段的文字说明均可，不限定候选DTO格式。第10项分别验证学生和社团负责人伪造角色/操作者参数均无法提权。

两组共同首轮处理：候选构建或测试未过、超时、准备或评分器阻断时，本次candidate-evaluation.json仍保存原十项，每项status=NOT_RUN、passed=false、scoreable=false和安全的不可计分原因；总计denominator=10、passed=0、executed=0、notRun=10，不把未执行计为通过或已执行失败，不生成“验收通过”的结论。耗时及返工仍按原冻结规则记录，不能用更换runId抹去首轮失败。实际Surefire计数、构建日志和阻断阶段另存，finally清理照常执行。evaluator输出先存candidate-evaluation-attempt.json，成功且结构有效后才成为正式本轮评分文件；异常尝试材料保留。正式评分执行后的子项失败仍按原十项计分，不追加分母。

新增定向入口：`pwsh -NoProfile -File scripts/experiment-a/Test-BlockedEvaluationRecording.ps1`。该测试使用状态模拟和两个真实包校验失败入口，不启动候选、MySQL或Boot；合成HTTP与记录测试只验证工具，绝非实验X/Y结果。完整修正及新运行输出见[PR86增量记录](../../verification/B-experiment-a-readiness/pr86-review-fixes/README.md)。原真实冒烟和历史失败证据不改写，该阶段的正式实验仍为 BLOCKED。

## 正式桌面现场核验增量（2026-11-25）

用户已提供Codex桌面宿主及2026-11-27 14:00–19:00（北京时间）计划。参见[正式现场交接与固定离线核验入口](formal-preflight.md)、[记录模板](formal-preflight.template.json)。这补齐采集与检查入口，不冒充C现场证据或READY；原冻结包、方法与评分器不变。

## 2026-11-26候选宿主后续

用户已确认C可现场使用B本机及11月27日14–19时窗口。B本机MXC无模型canary通过，正式桌面仍待B/C联合核验；详见[现场交接与固定入口](../../verification/B-experiment-a-readiness/host-followup-20261126/README.md)。不代表实验开跑批准或成绩。

## 2026-11-30 正式实验归档

正式 Linux/CLI 运行按 Y→X 执行，两组首轮均为 9/10，返工后均为 10/10。C 已核对实验记录及逐项评分索引，同意合并归档。正式完成耗时仍待登记，原始评分文件入口和各轮候选版本绑定可后续补齐。见[正式运行记录](../../verification/B-experiment-a-readiness/experiment-a-20261130-b-002/experiment-a-results-for-c-20261130.json)和[C 在 PR #100 的复核](https://github.com/83985151/BMAD-Project/pull/100#pullrequestreview-6112876575)。
