# PR74 登录409恢复增量

基线e29727acb503259d5a44eb579c4864e34fdc6ba3，未提交工作树。App.vue login在清除postStarted前按明确前置拒绝契约分类：400 DTO校验、401凭据拒绝、403 CSRF拒绝可普通重试；409及其他非成功结果保留可能已执行事实，走UNKNOWN、清理不可信身份/context/CSRF/accounts、阻止普通登录。未知或不可解析409无需解析即可保守处理；没有自动重放或无条件退出。

RecoveryOutcome新增8次执行，覆盖三类409、明确恢复401后可重试、恢复身份+CSRF成功发布、恢复失败保持UNKNOWN、明确凭据失败重试和旧409晚到不影响新代际。既有延迟CSRF/代际回归一起运行。A先前174项及worker错误属不完整环境执行，非产品失败，不计本轮通过。

最终命令与原始记录：npm --prefix frontend test -- --maxWorkers=1（full-final.txt）；定向RecoveryOutcome/LoginPublication/App-identity-sync，同样--maxWorkers=1（targeted-final.txt）；npm --prefix frontend run build（build-final.txt）。最终完整30文件377执行、定向3文件37执行，0失败；生产构建通过。执行数非断言数。首轮376执行及原始输出另存保留。

后端未修改，不重跑，复用集中交付对应源码绑定31执行（HTTP13、模拟18）及当次隔离清理证据。本轮未启动后端/MySQL进程。manifest绑定当前App.vue、全部前端测试文件及本轮输出；旧manifest保留作为历史快照，不宣称旧哈希绑定新源码。

真实浏览器、物理断网、Cookie时序、定时扫描、D、StudentEventBrowser、Q-14及故事状态保持原边界。本轮不提交推送或发布消息，待C仅复核本项关联增量。
