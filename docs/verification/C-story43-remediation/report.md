# Story4.3 本地集中交付与作者验证记录

2026-11-23。状态：实现及本轮作者验证已完成，待A正式代码评审；不标故事完成，不执行独立复核。本阶段二未提交、推送、创建PR或发布消息。

## 阶段与基线

阶段一已明确提交/推送原方案分支codex/C-story43-remediation-plan：8601da69953302156adf87c57ae5da1138f91898，仅D2方案、Story确定AC、共享契约三文档。A/B固定决定来自PR76 review6004267523与comment7061650766，已落实社团停用不阻递补、规范化原因、V11、结构化转正、真实审计回执、RR/RC、v2游标及隐私；不再回问已决事项。Q-05仍独立未决。

阶段二工作区F:/BMAD-C-story43-remediation，分支codex/C-story43-remediation。实际HEAD=d2320ac027b654bac40630ee29a8063f0d2bb2ab；已核最新origin/main=eca4baae346c2e115b5212da0d3d3cdaa21d2d36，PR76/PR78及8601da6为其祖先。为保护既有脏产品工作树没有reset/stash/覆盖切换：三份批准文档与main逐行一致保留原字节，PRD先断言本地未改等于HEAD后仅同步main正式条款。不能把origin/main或HEAD冒称已包含本轮产品，实际被测工作树由manifest源码哈希绑定。原工程入口/其他worktree及历史未跟踪/stash未移动删除。

## 集中实现范围

- AdminRemediationController：ADMIN优先、精确活动及报名ID、严格重复键/未知字段/字符串轮次版本/唯一动作类型、规范化原因、CSRF/no-store与身份上下文。空body也先授权。GET独立管理员当前/候补/历史，POST不可任意改状态。
- AdminRemediationService：独立RR初查；首次RC活动锁→锁后再查回执→稳定报名主键/候补锁→锁后重读时间、资格版本→ADMIN_CANCELLED、最多FIFO一递补、历史、审计receipt和首次投影原子提交；命中或唯一竞争回滚后结束写事务再独立RR确认。真实JDBC连接autoCommit/readOnly/isolation均有断言。操作者+精确requestId跨活动/轮次唯一，不按当前状态伪造旧成功。
- V11追加扩V4当前/历史动作/前后态、V9来源及结构化NOTNULL约束；一表registration_admin_remediation兼审计和成功回执，V1–V10未修改。直接ADMIN_CANCEL历史为真实管理员、原因NULL、executor/trigger NULL；PROMOTE为SYSTEM/ADMIN_CANCEL/真实触发管理员。
- PUBLISHED且锁后now<deadline，当前EFFECTIVE/PROMOTED/WAITLISTED可处置；关闭后只退出不递补；社团停用不门禁；截止/取消/其他生命周期拒绝。ADMIN_CANCELLED不能自助重报或恢复，学生CANCELLED规则保持。
- 4.2真实REGISTRATION来源、对象报名ID及独立eventId，详情abnormalType实际读表；EVENT不增无关字段。rank2/1/0、v2游标、旧无版本400及页面首屏刷新入口。学生主动历史不伪装管理员动作。
- 管理员菜单独立报名处置页面，history只读不提供动作，eligible=false禁按钮、未知写保留同requestId手动核实；精确前后端auth scope与metadata/identity代际，Vue代理身份以toRaw核对。
- 本人/负责人状态及历史显示、Excel状态标签、本人筛选新终态与报名决策同步。通用学生/负责人历史不返回内部原因、异常分类、内部操作者；真实HTTP Excel以POI检查无内部字段，仅自动解析不宣称桌面打开。

## 实际作者验证（原始输出）

| 范围 | 最终执行与结论 | 证据 |
| --- | --- | --- |
| 真实Boot HTTP、隔离MySQL | 1文件10方法声明22执行，0失败/错误/跳过 | http-delivery/maven-output.txt、summary.json |
| 受影响后端定向 | 3文件27方法声明77执行：audit MVC5、报名决策68、xlsx writer4，全过 | backend-targeted-delivery.txt |
| 完整前端 | 33文件389执行，全过，maxWorkers=1 | frontend-final.txt |
| 生产构建 | 成功 | build-final.txt |
| 前端作者定向 | UI身份/未知/精确scope/历史只读等原始定向输出，已被完整套件覆盖 | ui-*.txt等，不能和全量累加成独立场景 |

测试文件SHA及静态声明计数在test-inventory.json；前端源码test/it声明正则计数258，不等于参数化389执行；后端本轮方法声明10+5+18+4=37、执行22+77=99，不能称99项真实HTTP。assert/expect总数未统计。不运行无关后端全量。

22项真实HTTP覆盖：三参与态转换/有效或候补名额影响；关闭、停用社团、截止、取消、非发布；规范化同参旧成功确认/异参跨活动；历史、递补、receipt、首次投影四阶段注入失败全回滚；真实授权、CSRF、空body优先鉴权；真实管理员写到REG审计/详情/异常类型；同时间57混合记录分页rank与v2旧版本拒绝；本人/名单/实际下载xlsx隐私及禁止重报。

并发使用两个独立Session和可控InnoDB锁：外部持活动锁，观测performance_schema.data_lock_waits中实际两个等待者后释放，覆盖同key、不同key、跨活动和新学生报名；锁等待期间推进服务器Clock到截止后拒绝零写。额外在首次receipt插入后持事务，另一活动同操作者精确key在uq_admin_remediation_request真实等待，释放后输家回滚再RR异参409；一份回执、最多容量和队列顺序不被重复作用。不是sleep或顺序请求冒充并发。

升级证据：测试先真实Flyway到V10并写sentinel、保存十项checksum，再Boot升级V11；断言旧数据保留且V1–V10 checksum全同。没有用新建最终schema冒充升级兼容。

## 失败保留与范围

首轮真实HTTP15 errors为测试夹具缺registration_request.created_at，http-first-maven保留；二轮11失败为新controller路径参数未显式命名导致500，修复后第三轮唯一非发布活动异常500再统一409，旧输出全保留；第四轮15、后续20/21/22的成功摘要分别另存，不覆盖失败。回滚注入故意产生500，测试断言完整回滚，不冒充运行异常全部应成功。

前端首次1失败源于新页面常驻抢了既有club-app首form/table，修复为独立adminSection菜单，不改旧断言；后续388全过。最终delivery轮有admin-audit-app一项超时、单方法实际626秒/全套661秒，工具host同期重置；只能说观察到host异常，不能确定产品根因。原输出frontend-delivery.txt保留，未改测试或超时阈值，随后同源码同maxWorkers=1重跑39.65秒33文件389全过；不把超时删掉或归成已证明产品缺陷。

## 环境清理、哈希及评审入口

隔离脚本scripts/Test-Story43RemediationHttp.ps1同时使用项目-gs/-s，不改全局配置，不接日常库。最终MySQL独立实例PID9336、BootPID19196均退出；端口关闭、精确配置残留0、environmentRestored/cleanupChecksPassed=true，详见http-delivery/summary.json。日常进程不停止。敏感扫描sensitive-screen.json仅输出文件级筛查结论不输出原值；模式0命中不等于穷尽秘密证明，作者另核对无密码/Cookie/token/认证标记原值。

manifest.json绑定当前源码（含所有投影/迁移）、全部测试文件、脚本与项目配置和原始证据；每项SHA256已复算。被测源码为未提交工作树，基线/main两个SHA不得混用。供A正式评审及后续独立核验的入口为本报告、manifest、真实HTTP原始输出/清理summary、前端全量/build及backend定向；本轮只作者自查，没有独立评审结论。

## 仍未执行/不能扩大结论

- 真实浏览器新处置页及跨标签身份/网络中断交互、真人验收未执行；组件mock/HTTP会话不替代。
- 本轮新xlsx没有另做桌面软件打开，只有实际HTTP下载后POI内容/隐私检查；旧Story3.6桌面证据仅其原范围。
- 学生取消/活动扩容/关闭/活动取消与管理员处置的每一对专门交错未全部另测；本轮实际并发明确限上述等待与竞争，既有共享活动锁静态复用不等于所有交错已运行。
- NFR容量正确性本轮少量受控并发通过，不宣称负载/延迟/生产HTTPS或大规模压力达标。独立复核及A正式代码评审待安排。
- Q-14沿当前main既有验收状态不改；D、StudentEventBrowser真实时序等项目保持原边界，故事与sprint-status不标完成。

## 提交前核查

本报告上文“未提交”为作者验证快照状态；现已获提交推送授权，仅提交本轮产品与清单引用证据，不创建PR或发布消息。前端33文件389次与构建通过，后端真实HTTP22次来自AdminRemediationHttpMySqlTest；定向77次来自另三个测试文件，文件集合不包含HTTP文件，但均覆盖部分共同业务，不相加冒充99个独立验收场景。239项既有清单核验匹配，源码未变不重复测试；本机路径同时对应仓库相对文件，固定提交报告及原始输出可由团队获取。浏览器、新xlsx桌面、物理断网、更广成对并发及压力未执行，状态不扩大。

## Pending恢复修复与历史人工材料归档

本轮pending分类及sessionStorage持久化修复：定向19执行、完整前端33文件403执行及构建通过，见[修复报告](../C-story43-pending-recovery-20261123/report.md)与[43项manifest](../C-story43-pending-recovery-20261123/manifest.json)。后端22HTTP及77定向仅历史复用，非本轮执行。旧上下文存储记录为隔离保留，不写成已删除；同标签sessionStorage生命周期内旧key可保留，确定结果才清所属记录，不能清除时阻止新写，原因仅管理员私有，未写证据原值。

[历史浏览器/WPS最小脱敏包](../C-story43-browser-desktop-20261123/report.md)绑定dfac8ebd80afd9af043d94a074aa8b92c4b336b9；未附含本机信息原图，不宣称新pending已做真实浏览器。结构完整旧游标、HTTP状态/响应头、物理断网、压力等缺口保留，故事状态不扩大。
