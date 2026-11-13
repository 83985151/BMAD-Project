# C｜NFR-002／Story 2.4、2.5｜查询性能验收

被测提交：2b31b1413b0f834ba67132075017e09932e41465（本轮fetch后的main）。main历史含PR31、32；PR28 API确认已合并；PR31 API查询超时，未读取PR32在线评审状态，不冒充已核实。

执行命令：`pwsh -NoProfile -File scripts/Test-StudentQueryPerformance.ps1 -MySqlHome 'C:/Program Files/MySQL/MySQL Server 8.4'`。脚本先以项目tools/maven-central-settings.xml同时传-gs/-s，离线-DskipTests package打包当前源码。真实学生登录，学生查询Service也强制STUDENT角色；正式采样前数据库/HTTP核验1000活动、800发布200待审、固定关键词FixedKeyword返回100条，正文短文本均满足5000 Unicode限制、registration_current为0、详情occupiedCount=0且remainingCapacity=50，隐藏ID1000返回404。脚本为未来重复运行补充显式登录角色断言，此断言为运行后脚本增强，本轮没有为此重跑。

三组各100串行，无专门预热、并发或重试，预检不计正式样本。统一HTTP超时10秒，Stopwatch单调时钟从HTTP调用前到完整Invoke-WebRequest响应返回，随后业务校验；失败保留并以无穷值参与最近秩排序，P95第95项。

|组|实际样本|失败|P95 ms|结论|
|---|---:|---:|---:|---|
|列表 page=0 size=20|100|0|16.0402|≤2000ms|
|搜索 keyword=FixedKeyword page=0 size=20|100|0|12.2726|≤2000ms|
|详情 可见ID1 空报名|100|0|5.8480|≤2000ms|

cleanup.json记录本次Spring Boot及MySQL均退出，Restore-ProcessEnvironmentSnapshot执行成功；进程内秘密清空。未修改业务源码、规则或故事状态，不影响日常数据库；无提交、推送、PR或发布操作。机器与软件实测在summary.json，私有数据库目录仅留系统Temp本次GUID目录，不随证据分发。此前中文worktree路径MySQL初始化失败，均发生在采样和服务启动前，不算性能失败或通过；最终使用C:/Windows/Temp独立GUID目录成功运行。

本结果限本机loopback和本数据集空报名只读接口；不代表公网、并发报名、Epic3非空报名统计集成、浏览器完整页面、完整故事或项目全部NFR完成。建议最小提交文件：本报告、summary.json、cleanup.json、requests.jsonl及scripts/Test-StudentQueryPerformance.ps1；不提交.local、凭据XML、Cookie或数据库目录。
