# C首组联合验收脱敏摘要

被测SHA：832b7ff0c4f2a284ab8427710729272e09d20a44。
执行时间：2026-11-14 00:56（Asia/Shanghai）。执行方：C。

## 实际结果

- S01 PASS：真实Boot、隔离MySQL、真实管理员Session/CSRF取消成功。三条EFFECTIVE/PROMOTED/WAITLISTED转EVENT_INVALIDATED，版本7→8，轮次2不变；每条追加一条EVENT_CANCEL。管理员、同次UTC毫秒时间、公开原因与活动审计一致，两结构化列NULL。原学生取消/已失效记录、旧历史、完整请求关联及queue.last_seq=99保留；活动审计恰一条，无参与残留。
- Q01仅公开隐藏子项PASS：取消前学生详情200；同一真实取消活动随后列表/搜索为空、详情404。本人结果BLOCKED（PR33），整个Q01不标PASS。
- S03 PASS：旧token及缺失token两次合法重复取消返回原审计结果；所有观察业务表快照完全不变。
- V1–V9及真实Boot启动通过；取消成功通过唯一适配器门禁并产生真实报名失效。未直接枚举运行时Bean类名，不能把门禁与实际效果扩大为额外运行时探针证据。
- 48条为本次内部断言数，不是48个验收用例；未累计历史结果。

## 夹具及边界

活动创建、管理员审核发布和取消均使用真实HTTP，未用SQL改活动状态代替取消。五条报名及原历史/请求关联、非零队列由C在隔离库SQL夹具构造；不证明报名/学生取消/历史失效完整生产流程。保留ID、轮次、版本、序号及前后整行数据供复核。

本轮不验证容量取消竞争、页面恢复、本人查询、Boot缺表/残留存在时启动失败、名单/导出或完整NFR。B已报告同SHA首组与R03/R04通过，但C尚未收到脱敏原始材料，暂不将其登记为C独立核验通过。不再启动重复测试；发现缺口先报告B，由B统筹定向补测。完整Story2.8不标完成。

## 清理及共享

本次JVM/MySQL已关闭，独立PID复查不存在，环境恢复，日常数据库未触碰。共享包不含密码、Cookie、CSRF、会话及取消快照token、账号表、JAR、数据库目录或完整运行日志；仅保留脱敏业务证据。原始首组证据保持不动。

## B结果待核对清单

R03/R04各自提供：固定SHA/源码与迁移清单；真实容量及取消服务调用与结果；独立事务连接；放锁前club_event PRIMARY目标主键WAITING/GRANTED、持有/等待连接及等待者尚未结束的证据。R03需证明容量先提交产生的PROMOTE随后失效，逐条版本/历史顺序正确；R04需证明取消先提交后容量因生命周期拒绝而无新增PROMOTE。两组均核对最终无有效/转正/候补、旧历史不改、完整请求字段/轮次关联及非零队列保持，及本次清理结果。

## 共享文件索引

嵌套活动审计快照内的非认证editToken/reviewToken/cancellationToken摘要已统一替换为`[REDACTED_SNAPSHOT_TOKEN]`；除该脱敏字段外保留业务整行。前后比较适用同一脱敏规则，原始本地证据未变。索引按Git blob原始字节计算，不以工作区换行作为校验对象。

- [http-results.redacted.json](http-results.redacted.json)
- [business-snapshots.json](business-snapshots.json)
- [checks-cleanup.json](checks-cleanup.json)
- [build-source-manifest.json](build-source-manifest.json)
- [INDEX.json](INDEX.json)
