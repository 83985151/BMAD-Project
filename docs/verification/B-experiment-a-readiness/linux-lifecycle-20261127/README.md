# Linux入口准备自测记录

本次只验证工具，未执行正式实验、未实现候选业务、未改变故事状态。发行版为既有 `BMAD-ExperimentA-Preflight`，操作面为Windows操作员终端调用WSL Python/CLI；不冒称Codex桌面隔离已通过。

`selftest.py` 为实际执行的非候选测试驱动，`selftest-result.json` 保存两组完整动作结果。最终Y与X均完成start/status/auth-check/test/rebuild/auth-check/stop/重复stop，HTTP UP、迁移V1–V9、两张夹具各30行且逐字段核对、三角色真实Session/CSRF登录通过。所有服务和构建为各组普通用户，控制socket对普通身份拒绝，两组supervisor退出码0。Maven日志记录BUILD SUCCESS；基础包测试任务通过不代表候选业务通过。

`experiment-a-injected-*` 保存真实MySQL启动后受控普通子进程exit17的原始stderr、退出码、日志哈希及自动清理结果。另对普通用户Python及其sleep孙进程注入超时，确认进程组停止；错误data符号链接及owner标记拒绝清理，sentinel原文保留。所有失败前后证据追加保留，真实MySQL数据清理后仍保留日志。日志在内存脱敏后才写入，归档仅JSON与txt，不复制tmp或数据库。

Windows首次23项定向回归有1错误：临时目录经沙箱映射后非规范路径触发所有权检查，见 `unit-tests.txt`；将测试临时根路径resolve后复跑23/23，见 `unit-tests-rerun.txt`，未放宽运行时所有权检查。评分器13项包含合成HTTP服务，固定分母10、失败/超时缺证据不得通过；不生成正式候选成绩。CLI新增回归将profile和全部check哈希重绑到新session，但保留有效旧config字节及哈希，仍返回INCOMPLETE/BLOCKED。Linux回归及最终端口/数据目录复核见 `linux-regression.txt`。

最终自测前的第一轮两组生命周期也完成；发现正常SIGTERM退出supervisor产生KeyboardInterrupt traceback，修正捕获后用最终版本重跑两组，最终退出码0。第一轮WSL记录仍在原run目录，未覆盖或删除；最终归档以selftest-result指向的run为准。

部署工具源码与本仓库版本一致；C仍需现场分发核对、真实登录与初始上下文隔离核验、精确模型/设置一致、同权限/工具及共同窗口确认。完整记录最高只返回PENDING_JOINT_REVIEW。当前正式实验仍BLOCKED，本次工具自测不代替B/C共同签收。

Linux额外全套23项尝试有1项因发行版未安装pwsh而报FileNotFoundError（评分器旧PowerShell边界检查），原输出保留在linux-regression.txt；不能将该次宣称全过。随后单独运行Linux原生生命周期7项与CLI核验3项，10/10通过，见linux-targeted-regression.txt。评分器完整13项实际通过证据来自Windows的23/23复跑。全套Linux尝试最后独立检查portsReleased与dataRemoved均true。

原始rawEvidence索引只检查元数据格式，不验证原始文件或其哈希；B/C必须人工逐项核对原件，当前MANUAL_UNVERIFIED。

修复评审后仅对改动入口及CLI检查器运行定向回归：Linux18/18，见review-fix-targeted-final.txt；包含真实leader退出后后代清理、中断后孙进程停止、受控stage符号链接拒绝、正确哈希越界/链接拒绝。新输出捕获每管道最多保留1MiB，持续排空并标记TRUNCATED，截断处丢弃秘密最大长度以上的尾部。数据库root、应用及认证密码分别随机生成，仅应用密码进入候选服务环境；三类均脱敏。

按验收补充要求更新WSL安装并重跑两组各8项生命周期动作和故障注入，全部通过，最新证据独立保存在review-final/，旧证据未覆盖。review-final/installed-hashes.json记录安装源码SHA256，入口为83228bb50b66fa69d4497aee2cb8247a0b403d08b0f96e2f91c964bee922e617，CLI检查器为616cf40c910764a0db87f635398203674682445f9f8f47bb88b9a8396b21f62f。原log文件已逐字节复制为可跟踪txt，包括最初失败和通过记录。

第二轮评审将session扫描替换为每个受控命令独占的root所有cgroup v2。专用发行版实际提供rw cgroup2和cgroup.kill（cgroup-availability.json）；不改全局限制，无支持时启动前拒绝，不回退。root启动器以隔离Python启动，先进入unit，再降权exec并关闭管理fd；CLI和supervisor不迁入unit。finish核对unit目录inode及root归属，cgroup.kill后等populated=0才删除；清理失败保留unit引用。最终生命周期定向14/14见cgroup-final-source-tests.txt，包含leader退出后setsid后代持续fork期间清理、无关sleep存活及CLI cgroup不变。强化fork测试首次因测试脚本引号错误失败，原始输出保留在cgroup-targeted-final.txt，修正后通过记录见cgroup-targeted-rerun.txt。最终源码SHA256为fb8e347de42b2e7bc84fe7352b3d8003fcdf2a751d14efc1bb25fafe7f38d92a。最新两组真实生命周期、故障清理及安装源码/剩余unit复核另存cgroup-final/，先前review-final仍为历史证据。
