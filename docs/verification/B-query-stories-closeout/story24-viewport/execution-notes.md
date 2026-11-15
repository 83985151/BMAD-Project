# Story2.4 AC5 桌面与窄屏定向实测

日期：2026-11-15。产品版本：`18af6db2b3fd588b969e21356e0aa3a99f6f378c`，由Git直接导出未修改的32个前端文件，含完整App、列表组件和生产style.css，文件SHA256见source-manifest.json。脚本与配置只在忽略目录，无产品代码改动。本批先集中准备，不单独创建PR。

## 执行与结果

执行 `pwsh -NoProfile -File .local/Run-Story24Viewport.ps1`。Playwright-core 1.56.1 驱动本机既有Edge Chromium（实际版本见results/summary.json），headless真实浏览器、deviceScaleFactor=1、zh-CN、Asia/Shanghai。不是jsdom；桌面和窄屏为CSS视口，不声称真实手机硬件覆盖。

| CSS视口 | 列表/搜索/翻页 | 加载/空结果/失败/重试 | 布局 |
| --- | --- | --- | --- |
| 1366×900 | 通过 | 通过 | 文档无水平溢出，搜索及分页控件在视口内 |
| 375×812 | 通过 | 通过 | 文档无水平溢出，文字换行、搜索与分页可操作 |
| 320×740 | 通过 | 通过 | 文档无水平溢出，文字换行、搜索与重试可操作 |

每个视口5组场景内部检查，共15组通过，不将子断言或三个视口拆成新增故事AC。覆盖开始/截止上海时间、标题/社团/地点/状态、有效与已满文案；加载时搜索禁用且不残留旧列表；翻页沿用已提交关键词；空结果不显示错误；错误不冒充空结果、清旧活动；输入新草稿后重试仍用原失败请求。浏览器未捕获页面脚本错误，业务写请求0。

results目录每视口6张截图，含loading/list/search-page2/empty/error/retry-success。截图为完整纵向页面，图片高度可能超过视口高度；实际CSS视口及布局测量以summary中innerWidth/innerHeight、documentWidth和控件边界为准。本轮人工查看1366列表、375列表和320错误截图，文字及关键操作可见，没有水平裁切。

## 受控数据与边界

API在隔离浏览器context中拦截：/api/auth/me返回明确fixture学生，列表返回两个固定活动，分别展示可报名/名额已满；可控制等待、无匹配及503错误。此为页面响应式/状态反馈定向测试，不是真实数据库登录/Session鉴权、后端查询正确性、性能采样或浏览器到Boot端到端验收。截图中的“登录成功”来自测试身份响应，不称为真实认证成功。

Playwright只对本轮隔离页面执行输入，所有/api写请求都被拒绝且最终计数为0。未连接3307或创建数据库，不调用取消/报名服务，不把异常响应当未知业务写入。先前已通过HTTP/MySQL证据继续保留原基线，不重复累计。

## 归档与清理

- results/summary.json：逐视口、逐场景结果、请求路径、浏览器版本及页面错误；browserClosed=true。
- source-manifest.json：固定main与32文件Git字节SHA256；运行前已逐一核对。
- check.cjs：本次执行的浏览器脚本；Run-Story24Viewport.ps1为外层运行器副本。
- browser-output.txt：本轮15组场景通过原文。
- cleanup.json：只终止本次PID及匹配开始时间的Vite，viteStopped=true；dailyDatabaseTouched=false。
- manifest.json：脚本、摘要、截图及其余本地交付文件SHA256与长度，不包含自身、source目录或临时Vite缓存。

结论仅用于补齐Story2.4 AC5已记录的视口实测缺口，不自动批准整故事done，不代表Story2.5非空性能或完整NFR通过。后续与已有PR31/32、C查询性能及其他收尾说明集中交付。
