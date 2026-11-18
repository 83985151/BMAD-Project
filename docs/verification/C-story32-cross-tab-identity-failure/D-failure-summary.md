# Story32 浏览器联合验收 D 场景失败摘要

状态：FAIL（跨标签身份串扰）。E 暂缓，Q-14=NOT_RUN。本次仅补充三张真实浏览器脱敏截图；未继续操作、未修改产品代码或故事状态。

## 截图与操作顺序

1. 标签1以学生身份显示 Q14 活动及本人报名结果：`images/D-tab-student.png`。
2. 标签2以负责人身份显示当前账号无权执行相关操作：`images/D-tab-manager.png`。
3. 切换/刷新后，学生页面显示本人报名记录，体现两个标签共享会话状态下的实际结果：`images/D-tab-switch-result.png`。

截图可确认标签身份和页面结果，但不能确认精确时间、HTTP 401/403 状态、登出、网络/控制台摘要或数据库快照；这些保持 UNKNOWN/PARTIAL。截图只证明跨标签场景出现身份/权限结果不一致，不能单独确定根因，也不能扩大解释为完整 Session 缺陷。

## 环境绑定

- 工作树：`F:\BMAD-C-s32-preflight-20261118-02`
- 固定源码 SHA：`db0716aca42cd79e79b03adc5c5ce53667086`
- JAR SHA256：`21a310ea88d109f548122186fc9692b48d92d74f7ef3bc4f24ccd765ced14763`
- Boot API：3384；MySQL：3383；Vite：5174
- 浏览器：ChatGPT in-app browser；具体版本 UNKNOWN
- 未记录密码、Cookie、Session、CSRF token、个人敏感信息

## 待确认责任

- A：确认用户可见行为、跨标签验收口径和失败判定边界。
- B：判断共享 Session、认证上下文、请求代际保护或前端工程归属。

## 截图 SHA256

- `images/D-tab-student.png`: `B508CD866F45DC98D8C84100D002D168E278D493A5437CCE93E852B024A50BBE`
- `images/D-tab-manager.png`: `81B4A2CEAF988B315034F07621F9E02CFFEBDE73BEA4E6544BD7793F5C15092E`
- `images/D-tab-switch-result.png`: `39D1486AC0A1A03C74F571AE120D21E7BE54246355435B18CDA9459A825B2C58`

作者验证、独立复核和正式评审保持分开；本提交不把 HTTP、脚本、mock、单元测试或技术预检累计为 D 通过。
