---
title: 'Story 1.1 CSRF 请求头与退出错误可见性修复'
type: 'bugfix'
created: '2026-11-09'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
context: []
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** 前端发送的 CSRF 请求头与后端会话型 CSRF 仓库默认接收头不一致，真实令牌登录会被拒绝；退出失败错误仅在未登录区域渲染，登录用户看不到。

**Approach:** 前端统一使用后端默认的 `X-CSRF-TOKEN`，后端测试按真实 `/api/auth/csrf` 响应取令牌并用同一请求头登录；错误提示移动到登录和已登录区域都可见的位置。

</frozen-after-approval>

## Implementation Notes

- 修改范围仅限 Story 1.1 的前端认证请求与认证控制器测试；不修改数据库迁移、报名模块或 PR 合并状态。
- 前端登录、退出请求统一使用 `X-CSRF-TOKEN`；错误提示移至认证状态分支之外，退出失败时保留身份且提示可见。
- 后端测试从 `/api/auth/csrf` 响应读取真实令牌，复用同一 Session 并通过 `X-CSRF-TOKEN` 完成登录。
- 审查后补充：退出前确保令牌存在、退出按钮防重复提交、登录前真实令牌登录后失效、登录后刷新令牌可实际退出，以及明确的令牌获取失败提示。
- 验证命令：`mvn -q -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml -Dtest=AuthControllerTest test` 通过；`mvn -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml test` 结果为 85 项、0 失败、0 错误、9 项真实 MySQL 测试按默认配置跳过；`npm --prefix ../frontend run build` 通过（Vite 11 modules transformed）。

## Review Triage Log

- `medium`：退出时令牌可能为空，已在请求前按需刷新。
- `medium`：重复点击退出可产生竞态假错误，已增加独立退出状态并禁用按钮。
- `medium`：真实请求测试未覆盖登录后令牌退出，已补充同一 Session 的新令牌退出成功断言。
- `high`：旧令牌测试此前仅使用固定伪造值，已改为保存登录前真实令牌并验证登录后被拒绝。
- `low`（拒绝）：项目无前端测试框架；为单个模板位置引入整套依赖超出本轮最小修复，已用公共提示位置和生产构建验证。
- `low`：CSRF 获取错误可能为空，已补充非 2xx 与空令牌提示。
- `low`：验证记录不具体，已补充命令和结果。
