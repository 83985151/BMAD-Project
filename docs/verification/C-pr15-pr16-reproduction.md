# C 对 PR #15 / PR #16 的独立复现证据包

整理日期：2026-11-10。分支 `docs/C-pr15-pr16-reproduction` 从本轮成功fetch后的 `origin/main` 提交 `59e7b54b4a7b1ea64982285c89ad5b3dc72ec14c` 创建。这个提交是证据整理基线，不能替换下面两份原始被测提交。本次仅整理既有真实复现结果，没有重跑测试或修改业务代码。

| 对象 | 原始被测完整提交 | C 实际结果 | 验证边界 |
| --- | --- | --- | --- |
| PR #15 | `6aee9849ecb431628c15fa611381dca4c12d15ae` | 后端141项中109通过、32跳过；社团MySQL15及MVC5包含在109内；真实HTTP28检查通过；前端20项及前后端构建通过 | 仅独立隔离MySQL/Session/CSRF及组件测试；跳过账号9/活动锁12/报名存储11不记通过；负责人业务HTTP范围授权仍未端到端覆盖 |
| PR #16 | `49b2460a4b71632113e1d4ee1788883254c1eb71` | 生命周期18＋策略组合14＋既有报名策略67，共99通过，0失败/错误/跳过 | 纯Java；非MySQL、真实身份或C生产报名写入集成；四代码方案的历史确认范围保留 |

## PR #15 待处理问题

**历史发现时状态：待 B 修复/反馈、待 C 独立复核（当前证据边界见下方修复跟进）。** 原审查提交的 `Test-ClubManagement.ps1:147`、`Test-ClubManagementHttp.ps1:126` 会将原本不存在的环境变量恢复为空字符串。C 已用无秘密探针确认。建议显式保留null并在finally后检查恢复结果。上述为最初证据整理时状态；原始业务证据和问题经过保留，不以main基线或业务测试通过推断问题关闭。

真实HTTP中的归属即时更新用例是管理员下一次读取；负责人同身份旧/新社团范围由真实数据库＋统一授权器测试覆盖，不能扩大成负责人业务HTTP端到端。V5在被测版本拒绝有旧活动的库；本次没有升级长期开发库。

## PR #15 环境恢复修复跟进（2026-11-10）

**修复代码已只读核对；20项测试结果依据此前提供的执行结论，未附专项原始日志，本证据包无法独立核验该次执行。**，被复核修复提交 `55a1d7d3f6cb0724f675201b2d87848b90417887`。用户本轮明确提供：环境恢复专项已独立执行20项通过。本次仅追加实际结论及只读核对修订，未重新执行专项或全量业务测试。范围仅环境恢复辅助函数及两份脚本的finally路径；PR15原109项/HTTP28项/前端20项与PR16的99项仍是各自历史提交的记录，不移作55a1d7d上的全量复测结论。

[专项结构化记录](C-pr15-review/environment-restoration-recheck.json)、[原报告及追加跟进](C-pr15-review/review.md)。本次未提供专项原始日志，未补造；原问题和已有原始业务日志均保留。

## 历史及原始记录

报告、原始日志和摘要整理入库；Git 入库可能规范化换行，不承诺与来源工作区字节相同，B原有证据文件不纳入、不覆盖。PR15中离线缺缓存、中文路径MySQL初始化和Vitest加载失败仍按实际记录；实际ASCII源码目录重试后通过。原先 `storage-console.txt` 是0字节，未收入证据包：首次初始化失败经过仅有报告/当时工具输出说明，没有可用的该文件原始日志，不补造内容。其他失败日志保留。PR16报告描述的“未fetch”限定当次复核，不与本轮为创建证据分支fetch main混淆。

[文件哈希清单](C-pr15-pr16-manifest.json)记录两份被测提交及每份材料最终暂存区 Git blob 原始字节的 SHA-256 和 bytes（不含 blob 头）。各摘要的源码哈希指向原被测提交的文件，不要求证据整理分支包含那些业务修改。报告中的本机绝对路径是历史运行位置，不是供PR读者使用的仓库链接；下列相对链接才是本包导航。

## PR #15 文件清单

- [frontend-ascii-build-output.txt](C-pr15-review/frontend-ascii-build-output.txt)
- [frontend-ascii-test-output.txt](C-pr15-review/frontend-ascii-test-output.txt)
- [frontend-test-output.txt](C-pr15-review/frontend-test-output.txt)
- [http-console.txt](C-pr15-review/http-console.txt)
- [http-summary.json](C-pr15-review/http-summary.json)
- [independent-summary.json](C-pr15-review/independent-summary.json)
- [npm-ci-ascii-output.txt](C-pr15-review/npm-ci-ascii-output.txt)
- [npm-ci-online-output.txt](C-pr15-review/npm-ci-online-output.txt)
- [npm-ci-output.txt](C-pr15-review/npm-ci-output.txt)
- [package-output.txt](C-pr15-review/package-output.txt)
- [environment-restoration-recheck.json](C-pr15-review/environment-restoration-recheck.json)
- [review.md](C-pr15-review/review.md)
- [storage-console-ascii.txt](C-pr15-review/storage-console-ascii.txt)
- [storage-maven-output.txt](C-pr15-review/storage-maven-output.txt)
- [storage-summary.json](C-pr15-review/storage-summary.json)

## PR #16 文件清单

- [maven-output.txt](C-pr16-review/maven-output.txt)
- [review.md](C-pr16-review/review.md)
- [summary.json](C-pr16-review/summary.json)

## 敏感信息与提交范围

仅C报告、摘要、原始测试/构建/安装日志和本索引/清单。未复制.local数据目录、加密凭据XML、Session/Cookie、CSRF token、账号口令、node_modules、target或源码。日志中的password字段命中是空输入校验（rejected value []），不是密码；源码哈希也不是认证凭据。

原F:/BMAD-Project的feat/C-registration-write未切换、未覆盖、未暂存；两份原审查目录及证据保留。本包不表示B批准、A批准、PR批准或故事完成。当前只做本地整理，不提交、不推送、不创建远程PR。

## R1 / R2 修订核验

校验对象为 Git 暂存区最终保存的 blob。通过 Python subprocess 以二进制读取 git cat-file blob :路径 的 stdout，计算 SHA-256 与字节数，不经文本管道或工作区文件。manifest 不列自身，避免自引用。提交后须以提交 SHA:路径逐项重算全部18条并比对；本轮按要求暂不提交，该项尚未执行。
