# 条件Session恢复正式协议与验证（2026-11-20）

状态：作者验证PASS，独立复核待执行；不宣称故事完成。本轮仅本地，无提交、推送、PR消息。

基线51b2f8adb3c15ee13274cb2ec5464a3d940bb2e9。A/B批准协议变更后，成功登录POST返回本次LoginAuthentication捕获的X-Auth-Context；前端必须仍以GET me建立身份，并验证两者一致。旧历史“POST无header”是当时真实契约，不能用于本轮新协议；旧证据保持原样。

SessionCoordinationFilter在SecurityContextHolderFilter之前，对稳定HttpSession对象持锁直到整个安全链/响应结束，覆盖login/changeSessionId、认证保存、CSRF读取/重置、普通logout、条件recover和ExpiredSessionFilter失效路径，不按Session ID锁。条件恢复冲突在CSRF之前重读Session保存认证并409，未触碰认证、CSRF、Registry或Cookie。目标一致经既有CSRF校验后撤销认证及Registry，保留Session并记录退休目标；同Session无当前身份且目标等于退休记录时允许幂等204。无Session、不同Session、存在新代次均不推断撤销成功。

前端绑定原POST目标执行/api/auth/recover，禁无条件logout。POST响应丢失/头非法保持UNKNOWN；恢复普通401/403不等于成功。409停止旧撤销，后续恢复GET me重新同步；GET401权威回登录入口，有身份则重新校验身份及CSRF；其他失败保持UNKNOWN并隐藏账号数据。ADMIN401保持本操作busy收尾，旧代次仍不能结束新登录busy或清理新身份。

作者前端验证：28文件345执行，0失败；构建成功。新增SessionRecovery两项参数化声明共9执行（原6加3），包含ADMIN401、me网络/JSON/header、确认身份后CSRF失败、离线UNKNOWN、缺POSTheader、恢复409、恢复响应丢失重试。既有身份竞态/allowlist回归包含于全套；执行次数不是断言数，expect总数NOT_COUNTED。

真实隔离MySQL8.4+Boot HTTP最终7执行：6个方法声明（1个两次参数化），全部通过。双方向使用测试专属Filter/Interceptor及CountDownLatch，不用sleep替代：旧恢复锁前暂停→新同/异账号login提交→旧恢复409；旧恢复持锁→新login的CSRF前置请求到达→释放恢复→新login成功。409检查认证context、服务端真实CSRF token、Registry对象未变且未过期、无Set-Cookie。另验不同Session拒绝、普通logout后me401、同目标撤销响应丢失后重复204且me401。测试同步点无生产公开端点。

HTTP两轮失败保留：首次对Spring随机mask CSRF响应文本作错误稳定性比较，已改为Session真实token布尔比较；交付http-first-redacted.txt明确脱敏，非声称原样输出。首次原文仅限.local，不提交。反向同步点初版等待login POST但新流程先取CSRF，超时失败保留http-reverse-gate-failure.txt；修为实际前置请求到达同步点后通过。最终http-verified/summary.json记录源哈希、方法执行与清理：Boot/MySQL进程0、端口关闭、环境恢复true。Maven同时-gs/-s，未碰日常库，不跑无关后端全量。

边界：跨标签浏览器Cookie应用真实时序没有被HTTP并发替代。D双标签、StudentEventBrowser真实时序、Q-14仍按原状态NOT_RUN，不改故事或sprint-status。手工步骤：同配置文件两个标签登录同/异账号，延迟旧恢复响应，再确认当前身份及菜单、旧数据清除和UNKNOWN恢复路径；不得以本轮自动化写为真人验收。

## 409即时重同步补记
最终修正：条件恢复409立即在同一次恢复调用内GET me并刷新CSRF，不再要求用户第二次点击。失败仍UNKNOWN，未恢复无条件logout。新增断言自动恢复即当前identity/context、一次recover及三次me读取。完整前端full-409-sync.txt为28文件345执行全过，build-409-sync.txt构建成功。本次仅前端变更，后端HTTP契约及源码不变，复用http-verified七执行真实证据，未重跑。

## 独立复核生命周期阻断后续
失效Session等待者与替换对象边界已增量修复，实际19次定向执行和容器边界见 ../C-session-lifecycle-20261120/report.md 。本记录原结果保留，增量独立复核待执行。
