# 登录失败Session恢复本地验证（2026-11-20）

状态：PARTIAL，保留跨标签协议阻断，未提交或推送。

ADMIN账号列表401由登录流程受代际保护地处理并抛出，走当前操作清理及busy收尾。新增可变Session mock验证6种场景：ADMIN401、GET网络/JSON/header异常、身份确认后的CSRF刷新失败、恢复通信失败。前5种显式CSRF/logout后Session不再认证并可重试；离线场景保留Session可能有效的事实，显示会话状态未知并禁止普通登录，需重试撤销。恢复pending时本标签login/logout不启动；loadMe和业务请求在非ready恢复状态拒绝进入。

作者执行：完整前端28文件342次执行通过（原336加新增6）；构建成功。342为测试执行数，不是断言数；断言数未单独统计。full.txt原始失败为新增CSRF故障注入时点mock错误，修正为实际第三次csrf读取；full-fixed保留中间失败；full-final为最终通过。未修改旧证据。

真实HTTP：隔离MySQL8.4+Boot定向2方法2执行通过，显式有效CSRF logout后同客户端GET me401；POST登录无身份header、GET me建立身份仍通过。http/summary.json包含环境清理与源码绑定。首轮Maven2通过但脚本旧计数要求1导致发布失败，保留http-run.txt及http-first-maven.txt；更新新脚本计数2后第二次成功，非掩盖产品失败。没有执行后端无关全量测试。

限制/阻断：logout接口对当前Cookie Session撤销，无服务端expectedContext原子比较。本标签恢复串行可避免本标签新登录与在途旧logout并发，不能保证其他标签同时建立的Session不受影响。generation检查无法撤回已经发出的HTTP请求。因此第二项完整跨标签安全边界仍阻断，不能宣称整体闭合，需要团队确认现有协议边界或另行设计共享契约；本轮未改后端协议。

D双标签真实复验、StudentEventBrowser真实时序、Q-14保持NOT_RUN/原状态。本轮自动化与真实HTTP不替代真实浏览器验收。独立复核待C-评审与证据执行，不标故事完成。

## 本次PR阶段更新与独立复核

ADMIN accounts 401阻断已在限定范围闭合；失败Session收尾仅本标签限定范围通过。跨标签旧恢复请求与新登录可能操作同一HttpSession的协议风险未闭合。顺序HTTP测试不能证明跨标签并发安全。本次为PARTIAL阶段更新，不能据此合并或宣称完整修复。

独立静态复核：复算16项SHA吻合，独立运行产品测试0次；作者测试结果不冒充独立执行。风险是旧请求已绑定的HttpSession对象可能随后被login旋转ID并替换认证，旧logout继续注销该对象；不是网络中Cookie自动被替换。CSRF先验检查不能替代身份代次原子保护。

### A/B协调事项（提案，未批准）

A请确认未知状态暂停普通登录并可恢复、冲突不自动退出新身份而要求重新确认/进入的页面口径。B请确认登录成功时提供不透明目标代次凭据，以及恢复撤销与login身份替换/changeSessionId在稳定Session级串行机制中原子比较的工程影响；明确409零认证/CSRF/Registry/Cookie副作用、旧目标已失效的幂等语义和401含义。GET me本身失败时也必须能定位原登录目标，不可仅依赖GET me提供的context。

两人分别确认各自职责范围及差异后，再统一实现方案；未启动共享接口修改。后续定向验证应覆盖旧logout过CSRF后暂停→新登录→释放、反向顺序、同账号重登、不同Session及断网重试。当前不宣称这些并发已验证。

证据入口：[哈希清单](manifest.json)、[完整前端原始输出](full-final.txt)、[构建](build-final.txt)、[真实HTTP摘要](http/summary.json)、[HTTP原始输出](http/maven-output.txt)。D、StudentEventBrowser与Q-14状态不变。

## A/B批准协议后的后续记录
此前PARTIAL结论保留为历史；正式条件恢复实现及新契约、作者验证和边界见 ../C-conditional-session-recovery-20261120/report.md 。独立复核待执行，未改故事状态。

## 最终集中记录
最终错误语义、历轮阻断映射、357前端和31后端执行、源码哈希及边界以 ../C-session-recovery-consolidated-20261120/report.md 为当前入口；旧各轮结果仍为历史，不删除或改写。
