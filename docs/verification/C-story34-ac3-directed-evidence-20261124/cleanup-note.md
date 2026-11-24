# runner报错与后续清理核验分开记录

C作者观察记录（本次依据运行会话整理，并非新增执行或伪造同期日志）：测试成功之后，runner最终 `Get-CimInstance Win32_Process` 查询遭“拒绝访问”；failure.json仅保存泛化失败阶段及testsPassed=true，没有把具体CIM错误正文写入文件。因此具体原因来源为当时工具会话观察，本包不声称failure.json自身包含原始CIM异常堆栈。

当时先保存scenarios原始JSON与maven.log，然后finally发出MySQL shutdown，mysql.log明确Normal shutdown/Shutdown complete。后续C另行授权只读执行Win32_Process及Get-NetTCPConnection核查，cleanup-check.json原记录时间15:30:48.2647783+08:00，精确3配置残留0、Boot PID22620残留0、端口58793/58899监听0。该核查是同一作者的分步核验，不是A独立测试或新增内部复核。

独立核验不是改写runner成功；failure.json、summary.json不补写成功字段。原清理核验配置路径用别名替换，其runId及数值保留。测试环境中的密码只进程内使用，完整Surefire properties含凭据风险未纳入，只分享提取结果。无本次环境启动或重跑。
