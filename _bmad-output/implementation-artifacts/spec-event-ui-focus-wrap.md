---
title: '活动管理界面焦点与长文本修复'
type: 'bugfix'
created: '2026-11-13'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
---

<frozen-after-approval>

## Intent

修复已由独立浏览器复现且用户要求修复的两处界面问题：关闭报名确认打开后聚焦确认按钮，退出后返回入口；取消活动页面的合法连续长标题、内容及公开原因应换行，不撑宽窄屏页面。保留业务逻辑、请求、权限和迁移；不改变 Story 2.7/2.8 的整体完成状态，不混入 PR42 文档。

</frozen-after-approval>

## Implementation Notes

- 范围：EventRegistrationClosure.vue 的 DOM 引用与 nextTick 焦点恢复；EventCancellation.vue 局部换行及控件宽度约束。
- 证据：.local/ui27-28/results/summary.json，19 项中 4 个断言对应两类问题。用同一浏览器脚本复测并运行相关 Vue 测试和生产构建。
- 环境：uv 在 Windows 沙箱中访问临时目录/仓库被拒绝；经授权的沙箱外同一渲染命令成功。没有修改系统 ACL 或全局配置。
- 已实现确认按钮聚焦及主动退出后的入口焦点恢复；取消组件使用 scoped overflow-wrap:anywhere 和控件 max-width，其他页面样式不受影响。
- 验证：独立 Edge 浏览器 19/19，通过实际组件及生产 CSS、隔离模拟请求；Vue 192/192；生产构建通过；git diff --check 通过。没有执行后端数据库验收，完整 Story 2.7/2.8 状态不变。

## Review Triage Log

- low / defer：存储失败或开始提交后移除确认按钮仍可能丢失焦点，是原有提交路径问题；本次明确覆盖打开及主动退出确认，另记后续改进。
- maybe-false / reject：读屏器是否播报组内说明未经实际读屏验证，无法认定缺陷；按钮及组已有可访问名称，本次没有更改确认说明。仅作为低影响验证建议，不扩大实现。
