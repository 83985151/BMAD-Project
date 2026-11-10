# Story 1.2 验证摘要

- 日期：2026-11-10（Asia/Shanghai）
- 分支：`feat/A-story-1.2-access-control`
- 基线：`e504c5d578e9ce16fdf9b609b80e94a4e7ebb37f`

## 后端

命令：`mvn -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml test`

实际结果：110 项，0 失败，0 错误，21 跳过，BUILD SUCCESS。跳过项为默认未启用的 9 项账号真实 MySQL 测试和 12 项活动锁真实 MySQL 测试；未描述为通过，也不作为真实数据库验证完成的证据。原始输出见 `maven-test-output.txt`。

Story 1.2 的 7 项安全基础测试、5 项 MVC 授权测试与 6 项认证控制器回归测试均执行且通过，覆盖数据库主键 Principal、三角色映射、错误 Principal、单/多角色、本人归属、社团归属、401/403/404 语义、成功授权路径、伪造 Session/userId/role、Session 和 CSRF。

## 前端

命令：`npm --prefix frontend run build`

权限反馈测试命令：`npm --prefix frontend test`。实际结果：7 项通过，0 失败、0 跳过；通过挂载真实 Vue 组件覆盖三角色标签、401 清除旧身份并回到登录区、403 保留当前已认证身份并提示无权。保留 403 身份不会展示其他用户内容，因为身份只来自当前服务端 Principal；具体受限操作仍停止。原始输出见 `frontend-test-output.txt`。

构建实际结果：Vite 8.3.5，12 modules transformed，构建成功。原始输出见 `frontend-build-output.txt`。

## 明确保留

- 未创建社团表、未修改 V1/V2、未增加 `app_user.club_id`。
- 未实现活动、报名、候补、名单或 Story 1.3/1.4 业务接口。
- 未决定 Q-12 的禁用账号既有 Session 撤销时机。
- Story 仍等待 B 评审，不标记 done。
