# C 对 PR #20 的两轮独立复核证据

整理日期：2026-11-10；独立分支docs/C-pr20-reproduction，基于本地origin/main的6f856491d8cc50a61c272a2ee73ccaf948c3708e，本次未fetch、未重跑测试。不得将整理基线代替被测提交；不加入PR17、不改业务代码或故事状态。

| 轮次 | 完整被测提交 | 实际范围 | 结论边界 |
| --- | --- | --- | --- |
| 首轮 | f47ec583059a6a2d991bf33d1494d0762757b236 | 后端17（MySQL9/MVC5/输入3）、真实HTTP47、前端39及构建、环境恢复26通过 | 发现并发等待仅按库/表统计，未绑定双方连接和目标主键；原问题保留 |
| 修复复核 | 3ecc88a4faab7419b1b00b0e6ac05eed79bea9f8 | 本轮实际重跑后端17、环境恢复26通过 | 精确匹配三场景连接、表、PRIMARY键、WAITING/GRANTED及放锁前Future未结束；问题已修正并独立执行复核 |

业务代码、前端和迁移在两版间未变，因此修复轮未重跑HTTP、前端或全量回归，不把首轮47/39等移作修复提交上的重跑结果。两轮各自的17项不相加声称更多业务覆盖。均不代表NFR、完整报名/审核发布已验收或PR已批准。

原报告、原始日志、摘要保留在各自目录；B自带event-creation-checks材料不纳入也不覆盖。原审查目录、PR17及报名开发工作区不变。下列相对链接为本包导航；报告内绝对路径只是历史运行位置。

## 首轮文件

- [environment-output.txt](C-pr20-review/environment-output.txt)
- [frontend-build-output.txt](C-pr20-review/frontend-build-output.txt)
- [frontend-test-output.txt](C-pr20-review/frontend-test-output.txt)
- [http-build-output.txt](C-pr20-review/http-build-output.txt)
- [http-console.txt](C-pr20-review/http-console.txt)
- [http-summary.json](C-pr20-review/http-summary.json)
- [independent-summary.json](C-pr20-review/independent-summary.json)
- [mysql-console.txt](C-pr20-review/mysql-console.txt)
- [mysql-maven-output.txt](C-pr20-review/mysql-maven-output.txt)
- [mysql-summary.json](C-pr20-review/mysql-summary.json)
- [npm-ci-output.txt](C-pr20-review/npm-ci-output.txt)
- [review.md](C-pr20-review/review.md)
## 修复复核文件

- [environment-output.txt](C-pr20-lock-fix/environment-output.txt)
- [independent-summary.json](C-pr20-lock-fix/independent-summary.json)
- [maven-output.txt](C-pr20-lock-fix/maven-output.txt)
- [mysql-console.txt](C-pr20-lock-fix/mysql-console.txt)
- [mysql-summary.json](C-pr20-lock-fix/mysql-summary.json)
- [review.md](C-pr20-lock-fix/review.md)

## 哈希与提交范围

[Git blob清单](C-pr20-manifest.json)以最终暂存区blob原始字节为准，由Python subprocess二进制读取git cat-file blob :路径，计算SHA-256和bytes；不经PowerShell文本管道，不以UTF-16字符数或CRLF工作区大小代替。Git可规范化换行，清单不承诺与源工作区文件字节一致。清单不列自身以避免自引用；提交后可按提交SHA:路径重新核验。

只纳入两轮C报告、摘要、日志及本索引/清单；不纳入源码、target、node_modules、.local数据库/凭据、Cookie或token。源码哈希指向对应被测版本文件，不要求整理分支文件全部一致。当前仅本地整理并暂存，未提交推送、未创建PR或批准合并。
