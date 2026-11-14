# Story2.8 合并主线最终贯通验收

固定主线 `e2b5e22eac5a2c20a8ab02f7d404ce48c5de1e15`，运行 `eb8afb71f637`。一次定向贯通批次通过195条内部断言，失败0；不是195个新增验收用例。未重跑PR33的42项或PR50的14项并发/回滚套件。实际结果见 [summary.json](summary.json)，当前范围见 [results.json](results.json)；[构建日志](build-log.txt)与[Boot迁移日志](boot-log.txt)保留原文，常规编译插件/Flyway兼容提示不冒称不存在。

PR50已由C在 `8cc3f56c24745e518489c65b3ef87210052451c2` 正式APPROVED并合并，见 [批准回执](pr50-review-receipt.json)。原归档的PENDING_C继续作为历史执行状态保存，当前索引登记其正式批准。C已在PR51复核 `244de02b0eac0da4ee40c38e9e6c7aca94b425c1`，确认主线证据及六条AC充分、Story2.8具备done条件，见 [完成条件回执](pr51-completion-receipt.json)。当前故事已按该意见统一更新为done；PR51尚未合并，状态同步增量及正式PR批准仍待C核对。此次仅同步状态，不补测，不扩大完整NFR及后续故事范围。

## 实际链路

全新源码副本构建JAR，空库真实Boot自动应用V1–V9；独立随机MySQL8.4实例及端口，真实数据库账号登录、Session轮换及登录后CSRF。活动通过真实创建/审批接口发布，管理员以真实HTTP取消一次；报名采用C既定MIXED夹具，并不冒充真实学生取消或首次报名HTTP生成的数据。

- [公开查询取消前](public-before.json)、[取消后](public-after.json)：普通列表、标题搜索和社团搜索中目标活动由可见变隐藏，total正确；公开详情200→404；另一活动仍在列表/搜索且详情200。公开读取七表零写入。
- [本人取消前](personal-before.json)、[取消后](personal-after.json)：六个独立学生会话与数据库身份映射见 [identities.json](identities.json)。EFFECTIVE/PROMOTED/WAITLISTED变EVENT_INVALIDATED，版本恰+1；原轮次、序号及报名时间不变。已主动取消/已失效记录不变，无本人记录的S6始终无数据。no-store生效，不返回他人身份或内部审核意见。
- [取消结果](cancellation-result.json)、[新增历史](s01-new-histories.json)：一次取消恰三条EVENT_CANCEL，真实管理员、同一UTC毫秒、公开原因与NULL结构化字段一致；无当前有效/候补残留，队列77不变，原历史及全部请求关联保留。
- [拒绝HTTP原文](rejected-http.json)：伪造userId/registrationId为400，匿名401，负责人/管理员403；没有本人结果、身份及内部字段。对应 [前快照](rejected-before.json)、[后快照](rejected-after.json) 的原值在本地比较完全一致。
- [原因HEX](reason-hex.json)：中文及emoji的公开原因与数据库UTF-8字节一致。学生主动取消记录返回的公开原因为活动级字段，不改写其主动取消历史。

七表取消前后见 [before.json](before.json)、[after.json](after.json)。共享副本只移除响应令牌并替换审核/取消审计最后一列嵌套snapshot；所有零写入比较均在完整原值上执行，不用脱敏后相等代替原值比较。账号密码、Cookie、CSRF、日常数据库配置不进入共享证据。活动级正式审计亦直接核对活动对象、真实管理员、CANCEL动作、同一服务器UTC时间和公开原因，见 [activity-audit.json](activity-audit.json)。

## 复现、环境与范围

`pwsh -NoProfile -File scripts/Test-EventCancellationMainAcceptance.ps1 -MySqlHome <实际MySQL8.4程序目录> -Offline`

运行完成后执行 `pwsh -NoProfile -File scripts/Export-EventCancellationMainEvidence.ps1 -RunDirectory <本次.local/story28-main-acceptance/随机目录>`，导出可提交的脱敏副本并重建manifest；打包工具原样副本见 [exporter.ps1.txt](exporter.ps1.txt)。它只接受成功且清理完成、无failure.json、运行器字节匹配的本仓库独立运行目录，拒绝将失败记录打包为通过。

[运行器原样副本](runner.ps1.txt) 与summary的sourceFiles记录绑定；源码目录和构建副本前后集合/哈希一致，JAR哈希已记录。成功记录仅在环境逐项恢复、独立PID/启动时间核对退出、进程残留0之后发布。未接触日常数据库；较早使用不存在的安装路径导致准备失败，未启动业务测试，不计通过。运行器现对固定基线的受控生产输入（含未跟踪文件）做差异检查，并如实记录执行时故事状态；断言或最终清理/CIM失败均保存脱敏failure.json及阶段/errorType，不记录密码或完整进程命令。初轮176条检查和补强后的诊断复测不累计，最终同一批次195条通过。

本批验证的是主线指定活动/me数据接口。完整“我的报名”列表/历史页面、跨社团名单、Excel分别留Story3.2/3.5/3.6，缺少的接口不伪记PASS，也不扩大Story2.8验收范围。U01/U02沿用已签认的限定恢复分支，不冒充全部断网/存储/会话组合；项目级P95不在本批计通过。逐文件字节校验见 [manifest.json](manifest.json)。

内部审查11项修复及最后静态复核见 [internal-review.md](internal-review.md)，没有延期项；该内部审查不代替C的正式最终复核。

当前完成状态由C的PR51评论及本目录results.json登记。summary.json、原样运行器/打包器及历史日志继续保留执行时review/PENDING_C状态；打包器复现的是初始执行证据，后续正式评审状态以当前索引和回执为准，不改写测试结果。
