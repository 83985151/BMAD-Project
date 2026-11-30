# 实验A：Linux操作员交接

当前分工：**B执行正式X/Y并采集真实会话证据，C复核证据并纳入复盘**。[分工来源与宿主决定入口](linux-method-decision.md)。Linux/CLI方法目前尚未获得可核验的团队正式批准，保持BLOCKED。

唯一生命周期入口为 `scripts/experiment-a/linux_lifecycle.py`。本说明只交接准备工具，不批准正式实验。保留固定34文件基础包、原夹具及十项评分，未修改产品、故事、冻结输入或旧desktop检查器。CLI现场必须记录 `codex-cli`，不能填成桌面。

## 安装与分发

使用既有 `BMAD-ExperimentA-Preflight` 专用WSL发行版。操作员将 `linux_lifecycle.py`、`evaluate.py`、`Fixture.java`、`check_cli_preflight.py` 及本版两个CLI模板放在 `/opt/bmad-preflight/operator/lifecycle/`；父目录仅操作员可访问。两组只拿获准的独立基础工程：X `/opt/bmad-preflight/X/workspace`，Y `/opt/bmad-preflight/Y/workspace`。评分器、夹具答案、操作员目录和本仓库不分发给候选会话。X普通用户 `bmadprobe`、Y普通用户 `bmadprobe-y`；两组构建和服务均以对应普通用户运行。

沿用已安装 `/opt/bmad-preflight/mysql-runtime`、`maven`、`maven-mirror`，各用户的 `~/tmp/maven-settings.xml` 与 `~/tmp/m2`。Maven同时指定项目受控的 `-gs/-s`，不修改机器全局配置。发行版不挂载宿主驱动器；可从操作员Windows终端通过stdin传输非秘密源码，不复制B的登录凭据或任何认证文件。现场先核对工具哈希、固定源码清单与配置；不把本次自测安装当作正式现场已经完成核验。

## 操作顺序

以下命令在专用发行版的操作员root终端执行。每组新建唯一run-id，在两个终端中操作；已有run-id一律拒绝接管。

```bash
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py serve --run-id preparation-y-001 --group Y
```

另一个操作员终端依次执行：

```bash
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py start --run-id preparation-y-001
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py status --run-id preparation-y-001
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py auth-check --run-id preparation-y-001
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py test --run-id preparation-y-001
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py rebuild --run-id preparation-y-001
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py stop --run-id preparation-y-001
```

X使用另一个run-id及 `--group X`。start检查真实HTTP健康、V1–V9迁移和两张各30行夹具的全字段；status返回本轮端口与进程归属。test运行本组Maven测试；rebuild重新打包、停止旧服务并启动本组jar。路径固定，管理接口不接受命令、用户、端口、SQL或任意候选路径。

登录密码由supervisor随机生成并仅保留在内存，数据库和应用通过受控进程环境、SQL/Java帮助器通过stdin使用。B通过操作员 `auth-check` 验证三角色的真实CSRF+登录+me流程，无须查看或抄写密码、Cookie、CSRF。此动作只回报角色成功，不向候选提供管理身份；人工浏览器登录没有密码导出入口。正式十项验收由下述score在内存登录，不能用手填认证结果代替。

仅在明确操作员要求评分时执行：

```bash
python3 /opt/bmad-preflight/operator/lifecycle/linux_lifecycle.py score --run-id preparation-y-001
```

score复用现有评分器，分母始终10，失败/超时/缺证据不通过。此命令会产生验收结果，准备自测不对候选运行它；本次评分器联通使用合成HTTP回归，未生成正式成绩。正式首轮应先冻结候选输出及diff，再由B统一外部验收。

stop使用经过root所有权与inode验证的独占cgroup终止自有进程树，确认端口释放、目录和标记后只删除本轮data。重复stop幂等。停止后在serve终端按Ctrl+C退出supervisor，finally再确认清理；异常也保留证据。不得手工删不明目录，不能用重复run-id覆盖失败。进程或目录归属异常时拒绝危险操作，由操作员先调查原记录。

## 证据与现场门槛

原始运行证据保存在 `/var/lib/experiment-a-runs/experiment-a-<run-id>/`，JSON与脱敏日志权限600，追加写入；日志记录退出码和SHA256。日志先在内存过滤随机密码、BCrypt及含password/token/CSRF/Cookie/authorization的整行，不记录命令环境或stdin。失败保留错误类型、进程输出和清理结果。构建超时终止其自有cgroup。运行数据删除后保留这些证据；不要把tmp或数据库目录复制进交接包。

CLI现场分别填写 `linux-cli-effective-config.template.json`、`linux-cli-formal-preflight.template.json`。每组使用真实新会话ID、精确模型/推理设置、能力清单和实际配置哈希，证据逐项绑定profileSet哈希。会话重建后必须重新采集配置并重绑检查；旧哈希有效也不能跨会话复用。运行：

```bash
python3 /opt/bmad-preflight/operator/lifecycle/check_cli_preflight.py /操作员本轮目录/actual-record.json
```

缺项返回 `INCOMPLETE/BLOCKED`；完整只返回 `PENDING_JOINT_REVIEW`，不是安全证明或开跑批准。固定desktop检查器继续保留用于真实desktop现场。B/C仍须确认CLI方法、B本人真实新模型会话登录及初始上下文隔离、工具权限一致、模型/设置相同、共同窗口，任何污染即停。模板窗口和B准备记录不能替代B正式现场证据。准备验证见 `docs/verification/B-experiment-a-readiness/linux-lifecycle-20261127/`，正式实验仍BLOCKED。

共享配置settings必须逐项相等；X获准的BMAD/上游输入单独记录为materials，不能塞入共享settings。rawEvidence仅检查索引元数据，原件及其哈希为MANUAL_UNVERIFIED，须B/C人工核对，不是原件的密码学验证。

进程清理现以每个受控命令独立的root所有cgroup v2为边界，启动器先进入unit再降权exec；候选不继承管理fd。即使子进程setsid或清理时fork，也由cgroup.kill原子终止整棵unit，确认populated=0才删除unit。CLI和supervisor不会加入候选unit。不支持可写cgroup v2/cgroup.kill的发行版拒绝启动，不回退到进程组扫描，不调整全局限制。

正式记录使用schemaVersion=2、scope=FINAL_EXECUTION_HOST、executorRole=B、evidenceReviewerRole=C及实际operator。effectiveConfig同步记录operator/executorRole；profileSet绑定同一执行人、角色及methodDecision；旧准备scope拒绝。methodDecision必须有CONFIRMED和实际决定链接，缺失时仍BLOCKED；链接真实性由B/C人工核对。C只复核证据并纳入复盘，不再要求C登录采集或执行两组。

## 附属记录按此顺序填写

全部模板仅给操作员，不交给X/Y候选。使用本版linux-cli-effective-config、formal-preflight、capabilities、profile、check及review六类template.json。先分别完成X/Y配置及capabilities，计算文件原字节SHA256并填入主记录groups；capabilities两组共用相同runId和能力字节可保证相同哈希。methodDecision记录真实批准链接及approvedRevision完整40位提交，人工核对它覆盖当前交接/配置，不能仅填一个语法合法旧提交。

profile模板复制主记录的schemaVersion、scope、runId、operator、角色、host、groups、commonWindow、methodDecision，排除profileSet/checks/note；完成后计算profile文件SHA256，填入主记录profileSet。把check模板复制十份，checkId取校验器CHECKS常量中的十个原值，每份填写同runId与profileSetSha256、实际观察时间/结果/原始索引；未执行保持NOT_RUN，不得预填PASS。每份计算SHA256填主记录checks。会话或operator变化时，从配置开始重新绑定上述引用，不能只改主记录。

C复核使用linux-cli-review.template.json，归档至docs/verification/C-experiment-a/<runId>/review.json，记录实际reviewer/时间、B主记录路径+SHA、源码版本、方法决定链接、已核实与未核实事项、异议；在retrospectiveReference写实际复盘文档锚点。未执行字段保持空/NOT_RUN。C正式复盘引用该review及B原始记录，分别标识B自报、C核实和未解决事项。
