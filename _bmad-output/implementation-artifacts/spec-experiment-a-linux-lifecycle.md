---
title: 实验A的Linux统一操作入口
type: chore
created: 2026-11-26
status: done
baseline_commit: 55281e1d487711b6ecd73f23272d22e9579bc72a
route: dispatch
review_loop_iteration: 0
context:
  - docs/testing/C-experiment-A-plan.md
  - project-context.md
---

<frozen-after-approval reason="待用户批准本次工具实施规格">

## Intent

现有Linux冒烟结束即清理，不能支持持续实施及外部评分。补齐一个操作员入口，完成启动、状态、重建/测试、评分、停止和记录核验；全部自测后才交C统一核验。

## Boundaries & Constraints

沿用固定34文件基线、原夹具及恰好十项评分。两组同机WSL/CLI、工具和权限相同；仅X有获准上游与BMAD。不得实现候选业务、改变指标、故事状态或正式执行实验。

复用现有专用发行版，不修改日常库或全局设置。随机数据库、端口及进程由本轮持有；凭据只在进程内及受控子进程环境中，不写文件、命令行或日志，不复制B登录凭据。管理通道只允许操作员身份；候选构建及服务以各自普通用户运行，不能借管理通道执行任意root命令。

停止须验证进程归属、数据目录、标记及端口释放；重试幂等，失败保留原证据。只删除本轮经验证的数据目录，保护已有目录及失败记录。评分只在明确操作员命令后进行，联通测试用基础包或合成服务，不产出正式成绩。

CLI核验明确记录真实surface，不伪填desktop。保留原检查器和会话绑定、哈希、相同模型/设置及共同窗口要求；完整也只返回PENDING_JOINT_REVIEW。方法确认和C真实登录/初始上下文不能用工具自测替代。

## I/O & Edge-Case Matrix

|场景|输入|结果|失败处理|
|---|---|---|---|
|生命周期|新runId、固定组别|健康、迁移、夹具、端口记录|finally停止自有进程|
|管理调用|错误身份/路径/标记|拒绝且无副作用|不传秘密诊断|
|重建/评分|本组候选路径|普通用户执行，评分分母10|缺证据不计通过|
|停止|本轮或重复请求|清理归属明确、幂等|归属不明拒删|
|CLI核验|真实配置与会话证据|检查完整性|缺项BLOCKED|

</frozen-after-approval>

## Code Map

- `scripts/experiment-a/evaluate.py`：复用evaluate、fixture、snapshot；保持评分规则；运行根沿用experiment-a-*、.experiment-owner及root/data所有权约定，不删断言迁就旧smoke目录。
- `.local/experiment-a-b-host-20261126/linux-http-smoke.py`：已验证的Linux启动/认证/清理参考，不直接发布临时脚本。
- `.local/experiment-a-b-host-20261126/fixed-preflight-tools/`：固定desktop检查器来源，仅借鉴，不改写固定副本。
- `docs/testing/experiment-a/`：冻结输入不变，新增Linux交接说明。

## Tasks & Acceptance

- [x] `scripts/experiment-a/linux_lifecycle.py`：统一操作入口、受控管理通道和生命周期。
- [x] `scripts/experiment-a/check_cli_preflight.py`：CLI证据核验，拒绝伪造平台。
- [x] `scripts/experiment-a/test_linux_lifecycle.py`、`test_cli_preflight.py`：边界回归。
- [x] `docs/testing/experiment-a/linux-handoff.md`：唯一入口、分发、现场步骤与剩余门槛。
- [x] `docs/verification/B-experiment-a-readiness/`：实际自测、失败注入及清理证据。

Given固定输入，When启动/状态/停止，Then完成真实HTTP/MySQL检查与清理。Given故障或错误归属，When重建/评分/停止，Then拒绝危险操作且保留原始结果。Given跨会话配置，WhenCLI核验，Then返回INCOMPLETE/BLOCKED。

## Implementation Notes

调查基线：55281e1d487711b6ecd73f23272d22e9579bc72a。待审清单不涉及产品或迁移。

## Spec Change Log

## Review Triage Log

|来源|判断|处理|证据与措施|
|---|---|---|---|
|B1|high|patch|候选tmp下root写文件可跟随链接，修复受保护暂存。|
|B2|high|patch|凭据复用暴露root和角色秘密，拆分。|
|B3|medium|patch|leader退出仍可能留后代，修复归属收尾。|
|B4|medium|patch|日志无界内存，限制捕获并标注。|
|B5|medium|patch|status健康异常触发stop，改无副作用。|
|B6|medium|patch|native中断留子进程，finally清理。|
|B7|medium|patch|回复断连会退出supervisor，连接内处理。|
|B8|medium|patch|共享实际settings未比较，补对照。|
|B9|low|patch|原始证据由B/C人工核对是既定边界；补显式未核验说明，不伪称原始hash已验证。|
|B10|medium|patch|gitignored日志未交付，转为tracked txt。|
|E1|high|patch|同B1，候选可写路径root写入。|
|E2|medium|patch|同B6，SIGTERM构建清理。|
|E3|medium|patch|同B3，leader退出后代。|
|E4|medium|patch|同B3，后代持有stdout引发超时。|
|E5|medium|patch|同B7，客户端断连。|
|E6|medium|patch|同B8，共享settings。|
|V1|medium|patch|路径逃逸与链接拒绝缺回归，补正确hash边界测试。|

## Verification

Python定向回归；专用WSL两组真实启动/状态/停止、失败注入与端口复核；评分器合成测试和原生接口联通，不宣称候选通过。证据核验缺项仍BLOCKED；不自动授予READY。

2026-11-27实施补证：Windows定向回归23/23；Linux原生工具回归10/10；专用WSL两组各8项动作全部通过，另完成真实失败、超时孙进程与错误归属注入。Linux全套额外尝试有1项缺pwsh，原失败保留。实际记录见 ../../docs/verification/B-experiment-a-readiness/linux-lifecycle-20261127/README.md。全部工具任务已实施，status保持in-progress等待独立review及B/C现场核验；未执行正式实验。

最终复核：上述patch全部完成；B3/E3/E4追加cgroup v2修正并独立复核通过。无延期发现。最终Windows31项发现、28执行通过、3项Linux专属跳过；Linux生命周期14项及CLI4项通过。两组真实链路与故障清理通过，源码/安装哈希一致，详见cgroup-final。正式实验仍BLOCKED，原件人工核对未被工具替代。
