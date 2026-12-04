# 交付版 V12 回归

2026-12-04，B 执行。产品源码基线为 `0e59d716a3a0685f379739a184c5f3c2af140b97`，包含 #109。本轮在独立工作树核对，变更限于测试、验证脚本和文档。环境为 Windows、Node 24.18.0、Java 17.0.18、Maven 3.9.2 和独立 MySQL 8.4.13。

| 验证 | 结果 | 范围 |
| --- | --- | --- |
| 前端 `npm.cmd ci --prefer-offline`、`npm.cmd test`、`npm.cmd run build` | 34 个测试文件、415 项通过，构建成功 | 可复用锁定依赖的完整前端回归 |
| 后端 `mvn.cmd -o -gs <项目 settings> -s <项目 settings> -f backend/pom.xml test` | 552 项登记，251 项通过、301 项条件跳过，0 失败、0 错误 | 普通构建与测试，真实数据库证据见下两项 |
| `scripts/Test-EventCreation.ps1 -MySqlHome <MySQL 8.4 目录> -Offline` | 32 项通过，0 跳过 | 独立实例迁移到 V12，验证可空字段兼容及报名开始时间在数据库和活动锁读取中的一致性 |
| `scripts/Test-RegistrationHttp.ps1 -MySqlHome <MySQL 8.4 目录> -Offline` | 43 项通过，0 跳过，隔离实例清理通过 | 真实 HTTP、MySQL、Session 和 CSRF。开报前一毫秒返回 409 且无报名写入，到达开始时刻返回 201，未设开始时间的活动仍可报名 |

普通后端首次运行暴露了活动审核列表的「不取锁」断言在详情请求后才检查的问题。将断言移到列表请求后、详情请求前，保留两个入口各自的行为，重跑通过。报名专项增加了时间边界用例，并同步脚本预期计数。原 42 项 HTTP 历史证据保留。本轮 43 项运行摘要的 SHA-256 为 `aeaadd1fc6b8b3892d9e041d7151872707bec1f771c38939bba9c34cb58f90f7`。

本轮覆盖最终交付新增规则及相关回归，既有 NFR 证据按各自版本和范围保留。
