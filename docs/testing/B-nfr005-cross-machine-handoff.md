# NFR-005：README 跨机独立复现交接

历史交接日期：2026-11-24。B交接，C执行并提交原始结果。当时状态：NOT_RUN；另一台真实电脑、操作人和可用时间均未确认。不得以同机新目录或新会话冒充跨机，不传递B本机凭据。

## 当前进展（2026-11-25）

上述NOT_RUN及设备待落实为2026-11-24历史交接状态。C已在[PR90](https://github.com/83985151/BMAD-Project/pull/90)归档原固定版本跨机记录，结论为“排错后通过，README待修订复验”；不是仅按原README首次成功。B修订README的Git HTTP/1.1/本机代理、npm原缓存重试、verify前停机及运行态检查前重启顺序。该文档修订本身不等于C复验通过，受影响步骤已由C在原跨机电脑复验并经A批准，PR96已合并；定向结论PASS。详见[复验报告](../verification/C-nfr005-cross-machine-20261125/readme-recheck.md)及[B登记](../verification/B-nfr005-recheck-registration.json)。固定产品与说明版本分别保留，不扩展为最新main全项目验证。

C复验只取本次PR的README修订并记录其完整SHA；原产品基线仍为 `c73d1ce57b3b43a7f4f622a384070ae91d7b29b9`，不要静默换成当前main重跑后混算原版本结果。可从修订提交读取README作为操作说明，保留原工作树产品及锁文件。记录原失败、重试、警告、执行/跳过数量和清理结果；只复验受影响步骤，不重跑无关全量专项。代理使用该机已授权地址，缓存沿用该机原缓存；不传递他人凭据，不修改全局配置或既有数据。

## 固定输入

本次交接冻结已合并的主线提交 `c73d1ce57b3b43a7f4f622a384070ae91d7b29b9`（PR85合并）；这是本次复现版本，不宣称项目已发布最终版本或NFR全部通过。

- [该版本README](https://github.com/83985151/BMAD-Project/blob/c73d1ce57b3b43a7f4f622a384070ae91d7b29b9/README.md)
- [该版本工程约定](https://github.com/83985151/BMAD-Project/blob/c73d1ce57b3b43a7f4f622a384070ae91d7b29b9/project-context.md)
- [Story3.4正式签收](https://github.com/83985151/BMAD-Project/pull/85#pullrequestreview-6039475839)：只登记功能AC1–AC6，未关闭剩余验证。

在另一台获授权电脑选择一个全新且未占用的目录。以下命令从该目录的父目录执行；目标已存在时停止，不覆盖文件：

```powershell
git clone https://github.com/83985151/BMAD-Project.git BMAD-NFR005
Set-Location BMAD-NFR005
git checkout --detach c73d1ce57b3b43a7f4f622a384070ae91d7b29b9
git rev-parse HEAD
git status --short
```

核对HEAD完全一致且工作树干净，后续按检出版本README执行，不混用其他分支的脚本或实验A冻结包。不复制现有.local、数据库数据目录、Cookie或DPAPI凭据。

## 按README执行与记录

1. 记录电脑代号、操作系统、PowerShell/JDK/Maven/Node/MySQL实际版本，以及执行人和时间；使用README的环境要求，不预填“通过”。
2. 按“本机一键启动（项目独立数据库）”安装前端依赖，传入该机MySQL 8.4程序目录启动项目独立实例。默认端口3307/8080/5173须可用；已占用时记录卡点，不终止他人进程或改用日常数据库。数据库迁移以实际Flyway结果为准，不按旧文字假定迁移数。
3. 按“为A准备登录开发账号”在该机初始化dev_student/dev_manager/dev_admin；密码由C在该机安全输入或生成，不使用跨机统一默认密码。加密凭据仅在同Windows用户/安全上下文内使用，原始结果不得包含密码、Cookie、Session或CSRF值。
4. 按“检查与证据”执行scripts/verify.ps1、README所列后端测试及Test-LocalDev.ps1，记录精确命令、退出码、原始输出、执行/跳过数量。普通构建跳过MySQL专项不算真实数据库通过；按该README相应专项入口执行或准确记录NOT_RUN/阻断，不把基础测试扩大为所有核心业务/NFR通过。前端测试与生产构建使用该版本frontend/package.json中的脚本，并记录入口。
5. 完成后按README执行Stop-Dev.ps1，核对本次进程与端口；保留本次日志和数据库，不删除或重置现有数据。如需额外Reset，只对明确属于本次、且工具正式支持的隔离实例执行。

本交接中的命令只提供固定版本获取；产品初始化、启动和测试以固定README为被测对象。如README步骤缺失或失败，记录原始卡点及临时处理，不把临时处理后的成功冒称“仅按README首次成功”。需要修正文档/工具时由B处理，再绑定修订版本定向验证。

## 设备与排期尚待落实

B需协调设备所有者确认：另一台实际电脑、获授权操作方式、操作人及具体日期/时段。C确认拿到这些条件后开始执行。尚未得到实际安排前保持NOT_RUN；不要求C在原机器重复跑，也不回问已签收的业务规则。

## 结果交付

C反馈实际SHA、README入口、电脑/环境、步骤与原始结果、卡点及绕行情况、测试执行/跳过统计、初始化/启动/账号/健康检查证据和停止清理记录；敏感值脱敏。B汇总NFR-005结果，功能签收和剩余NFR分别登记。历史功能测试不重跑来重新证明PR85签收，压力与浏览器E2E仍按原任务边界单列。
