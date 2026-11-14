# C首组共享证据：B只读核对

日期：2026-11-14（Asia/Shanghai）。未发送评论、未上传材料、未启动业务测试。
证据提交：8f5f12a633d745c38c120a0ff202cdb89eb57879。
被测主线：832b7ff0c4f2a284ab8427710729272e09d20a44，与B首组相同。
入口：docs/verification/C-story28-joint-first/SUMMARY.md。

## 核对结果

- INDEX的5个文件均按git cat-file blob原始字节核对，长度和SHA256全部一致。git archive检出可能转换换行，不能以其工作区字节代替索引定义的blob字节。
- C报告48条内部断言全部通过，并提供进程退出、环境恢复及独立PID复查记录。此处核对的是共享证据，不冒称B重复执行了C测试。
- 从前后快照逐条复核5条当前报名：前三条EFFECTIVE/PROMOTED/WAITLISTED变EVENT_INVALIDATED、version7→8、round2及wait_seq10/11/12不变；原CANCELLED及EVENT_INVALIDATED逐字段不变。
- 原请求全部行及字段、queue99原样；旧历史前缀原样保留。S01后与S03后完整脱敏业务快照相等。
- HTTP材料含真实取消200和公开查询隐藏结果。整个Q01仍因本人结果缺失而未完成。
- 构建清单89文件中C/B有2文件物理字节SHA不同：InitializeDevelopmentAccounts.java与V2__accounts_and_roles.sql。已用固定主线blob计算LF/CRLF变体，精确确认C的SHA对应CRLF、B对应LF，未发现内容变更；不将其误报为V2迁移被改写。

## 尚需补证的一个具体点

business-snapshots.json的after-S01.json及after-S03.json中，club_event.public_cancellation_reason、event_cancellation_history.public_reason及三条新增registration_history.reason含U+FFFD替换字符，例如“���ز����ã��ȡ����”。同一文件的HTTP业务响应publicReason为正常中文“场地不可用，活动取消。”。

这使共享快照不能证明数据库报名历史、活动公开原因与HTTP原因逐字相同。当前证据不能区分原始数据库值问题与SQL客户端/导出解码问题；不能凭此判定业务代码或数据库已经损坏，也不能自行把乱码替换成期望文本当证据。

建议C提供原始可核验UTF-8快照，或对这些列补HEX/数据库端JSON等不会丢失编码的信息，沿用同一取消样本、记录提取方式并更新INDEX。优先补原始材料，不要求重做整组。若原始字节已丢失，由B/C协调最小定向补证，不擅自伪造修复历史证据。

## 当前协作状态

C已提供首组资料，不再是“等待C首组材料”。B已做共享证据核对，但因中文原因字段限制，C首组S01暂登记为“主要不变量已核对，原因逐字一致性待补证”，不无条件签认全部字段。B自己的UTF-8首组证据可独立支撑本次基线功能，但不能替代对C这份材料的真实性核对。

C仍等待B的R03/R04材料。B先前交接包应继续准确标注R03/R04为PARTIAL：精确锁等待和最终计数已通过，逐条版本、完整历史及请求关联竞争场景缺口仍需补证，不能因为C首组已通过而补记PASS。

本记录写于B对C证据只读核对阶段；现随独立证据PR共享。此PR不代替C补证或C对B材料的复核，不发布PR44评论；Story2.8维持in-progress。
