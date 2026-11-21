# Story3.4既有证据归档及跨故事映射

2026-11-17；本地整理，待独立证据复核。未运行产品/并发/性能/实验测试，未改故事或sprint-status，未提交/推送/发布消息，未触碰C-3。源工作区F:/BMAD-C-story34-ac3只读；归档使用既有F:/BMAD-Project/.local/C-acceptance-audit-20261117/story34-archive。fetch已按Clash7890及HTTP/1.1完成，origin/main仍1264f923ae97b4a03c9362fc585d3929330e52a3；不依赖PR64。

## 归档结果与绑定

17份选取材料（含日志、源码、摘要及PR63历史引用），provenance.json区分源字节SHA256与脱敏归档字节SHA256；binding.json逐文件对照Git对象。manifest.json列本包全部文件校验值（不含自身）。原包未移动/删除/覆盖。没有复制my.ini、数据库、XML系统属性、整个.local或凭据。日志本地工作区/用户目录替换为占位符；测试中的固定夹具口令/BCrypt属于测试源码，不是用户凭据。业务requestId、fixture学生ID、测试取消确认receipt保留用于核验，不是认证凭据。PR63共享来源是固定提交Git文件，不依赖私人目录。

实际基线233950940ee256a81f2403b944d4f84a17072241（PR61合并，当前main祖先）。不能把当前main或后来PR63实现当AC3实际被测源码。后轮runtime-summary的111个已跟踪源码/配置条目，与基线Git blob转换为CRLF后的SHA256相符：CRLF_EQUIVALENT；原字节Git blob哈希不同，未冒称逐字节一致。测试文件Story34Ac3HttpMySqlTest.java为未提交叠加，SHA256=8f613c5d7482ceb31aaf92f6a93b499ddffbed32b5b4188cffeb2e03e6ecae52。首轮测试源码另存first-run-preserved，不与后轮测试混同。source-hashes.json的108项为原包清单，不能单凭它断言首轮执行时完整树未变；首轮完整运行时源码绑定UNKNOWN/PARTIAL，不以文件时间推断。

## 运行分层（全部为历史作者执行，本次无新增执行）

|轮次|输入/观察|结果及边界|
|---|---|---|
|首次258f766a7737|同一参数化方法EXPAND/SHRINK两次；真实HTTP报名及负责人递补准备，随后SQL只将容量置4形成缩容空间；目标扩至6/缩至3。取消先持锁，容量与新增竞争；两条club_event PRIMARY 1真实等待；before/after为八表快照，响应/状态保存|EXPAND PASS，取消200/容量200/新增201；SHRINK FAIL，取消200/容量400/新增201。首轮日志明确2执行1断言失败0错误/跳过，不能称两项通过。failure.json原文件未复制，其runId由日志数据库名明确绑定，不靠时间。顶层SHRINK.json保留失败，不覆盖|
|修正59c59847b4e4|仅SHRINK，一方法一次；源码改为接受合法400下限拒绝，并核对锁内occupied=4、target=3、明确错误码/消息及拒绝后八表快照；同一活动两等待连接14/15阻塞于12|PASS。容量400为符合下限规则的拒绝，不是成功缩容；取消200、新增201；记录before/capacityLockedBefore/after。后轮summary的tests=1，不可拿顶层summary冒充首次两项成功；后轮没有重跑EXPAND|

首次失败原因可直接追溯到保存源码只接受容量200或409；实际合法400触发第417行assertTrue失败。修正源码增加400下限断言及锁内观察。仅能说明本次断言修正链，不推导不存在其他缺陷。首次EXPAND仍引用首轮证据，不包装成修正后共同一轮通过；共2种参数场景、3次历史执行、一个参数化方法，不是3个新增验收用例，断言数不作用例数。

清理：首次cleanup.json声称ownedProcessesRemaining=0、portListening=false、子进程退出父环境未变，并明确首轮失败无成功runner摘要；后轮runtime-summary记录隔离MySQL停止、端口关闭、精确配置残留0、环境恢复及cleanupChecksPassed=true。均为历史记录，本轮未重新启动/停止或冒称当前进程扫描。首轮独立清理记录的操作者身份无签名链，归为历史辅助记录，不能当独立产品测试。

## 关键证据限制与最小补证

1. 首轮EXPAND完整运行源码/配置哈希未在成功运行摘要中保存，UNKNOWN。已有保存测试/脚本、日志与场景输出可复用，先查同期原清单/独立记录，不补造；若A必须要求严格运行源码可追溯且找不到原记录，只定向补一次EXPAND，不重跑取消/容量全套。本阶段不运行。
2. 后轮CapacityObservation测试Bean在adjust前调用super.read，并在同一外层事务保留活动锁，再super.adjust。这是白盒观察包装，改变了最先获取容量锁的路径；不称纯生产adjust直接取锁实测。若需证明未经此包装的实际写入口竞争，只对SHRINK的三写者一场景定向补证，在原生产adjust锁后非侵入观察，不预读取锁；继续保留本次历史PASS，不改写。
3. lock记录含等待/持锁连接、表/索引/主键及WAITING/GRANTED；但没有把两个等待连接逐一标成容量/新增请求连接。可证明两等待者同目标锁，不称每条业务连接身份已精确匹配。优先从原连接记录查证，找不到则与上一项同一最小SHRINK补证合并采集，避免为两缺口各跑一轮。
4. 原始source-hashes及后轮summary scope仍写Story3.3，这是复用运行器文字，不覆盖suite=Story34Ac3HttpMySqlTest/实际一项结果；不改原文，以本摘要解释。首轮无成功摘要不等于未运行，后轮成功不抹除首轮失败。

结论：AC3归档材料已定位并保存，可供评审的限定证据PARTIAL；严格首轮源码绑定与无包装路径/连接业务归属仍有上述缺口。不是整AC3或3.4通过，不把历史独立验证计入本次执行。

## PR63跨故事映射（历史引用，不重跑）

固定实现063eac43349ee415a4b9cffce7905277ab70211a，实际合并1264f923ae97b4a03c9362fc585d3929330e52a3。作者HTTP11方法15执行、前端98及构建；独立HTTP11方法15执行及新名单组件15项，分别记录，不相加。历史A正式批准见 https://github.com/83985151/BMAD-Project/pull/63#pullrequestreview-5935641312 。本轮未发布新评审。

|目标|PR63已有证据|保留缺口/建议登记|
|---|---|---|
|3.3 AC8名单子项|实际关闭→本人取消后有效减少、候补不转正、新增拒绝，负责人名单读取与本人写结果一致|名单子项已有技术证据；旧BLOCKED可建议B登记为“名单限定子项已补证、待联合收尾”，不自动关闭整AC8。真实浏览器联合验收仍NOT_RUN|
|3.4 AC5名单子项|关闭保留候补/取消不递补；活动取消当前两组零，历史与公开原因保留|名单子项已有证据；资格拒绝/原竞争及回滚直接引用原专项，不声称本轮重验整AC5|
|3.4 AC6名单子项|混合EFFECTIVE/PROMOTED/WAITLISTED/主动取消→活动取消，EVENT_CANCEL fromState正确，原主动取消保持，历史原因准确；新查询零写入|名单子项已有证据；活动取消原子竞争/失败回滚复用先前证据，整AC6仍PARTIAL；导出仍BLOCKED/NOT_RUN，等待3.6，不设计、不实现、不依赖PR64决定|

共享固定来源：https://github.com/83985151/BMAD-Project/blob/063eac43349ee415a4b9cffce7905277ab70211a/docs/story35-manager-roster-local-results.md 。本包historical-pr63保存交付记录及作者/独立HTTP摘要、独立复核结论；不冒称这些验证由本轮重新独立执行。旧前端8失败为基线复现，名单子项证据不等于全量测试通过。

## 后续A评审范围及B登记建议（未发送、未改状态）

A可正式核对：首次失败与修正的断言合理性、首轮EXPAND限定结果、后轮SHRINK锁内400合法拒绝/八表不变、源码及CRLF绑定、探针局限、PR63名单覆盖。先安排独立证据复核本包来源/哈希/映射；不是要求A重新批准PR63代码或重复确认已有业务决定。

B建议统一登记：3.4 AC3=PARTIAL（历史EXPAND通过、SHRINK修正通过，源码/探针/连接归属局限保留）；3.3 AC8及3.4 AC5/6“名单限定子项已有证据”；整AC/故事仍未全部验收，3.4 AC6导出BLOCKED于3.6，浏览器NOT_RUN，Q14保持暂停NOT_RUN。无需B额外评审C代码，也不要求B提供C本机原包。

建议交付：README.md、binding.json、provenance.json、manifest.json、author-ac3/全部本次选取文件、historical-pr63/四个固定引用文件；archive_evidence.py作为本地归档方法附件，提交前独立复核脱敏及取证范围。不要交付源.local全包、数据库、my.ini或私人目录。尚未集中提交。

## 可复现说明（本阶段未执行）

本包复现的是证据核验：逐项重新计算manifest SHA256、检查provenance源/归档对应、用git show固定SHA获取源码再明确转换CRLF比较binding。两轮分别使用保存的Java和脚本；运行器依赖固定基线Local-Dev.Common.ps1、项目-gs/-s设置及MySQL8.4，原测试文件未提交须按归档字节恢复到独立验证副本。若未来获准运行才调用保存脚本；首轮选择EXPAND/SHRINK，后轮仅SHRINK，不能用后轮源码声称复现首轮失败。新执行使用全新runId隔离MySQL并验证子进程/端口/环境恢复，绝不运行原数据目录。本阶段不调用这些命令。
