> 当前结论更正（2026-11-20）：前轮对“整个普通登录已在CSRF成功后发布身份”的结论错误；其357次测试只证明当时覆盖范围，不能证明普通登录发布顺序。本次修复后以30文件369执行及生产构建为最终作者结果，后端31次仅历史复用。此前报告原文另存report-before-publication.md；旧manifest.json保留，新的manifest-publication-final.json为当前绑定。独立增量复核待执行。
# PR74 登录与Session失败恢复集中交付记录

2026-11-20；工作区F:/BMAD-C-login-contract-fix，分支codex/C-login-contract-fix，基线51b2f8adb3c15ee13274cb2ec5464a3d940bb2e9，当前未提交工作树以本目录manifest绑定。作者验证通过；C-评审与证据增量独立复核待执行，不宣称故事完成。本轮未提交、推送或发布任何PR消息。

## 最终错误与恢复语义

仅目标比较的AUTH_CONTEXT_CHANGED409属于零认证/CSRF/Registry/Cookie副作用冲突，前端停止该旧目标写入并立即GET me。SESSION_CHANGED409代表生命周期中断，可能已有部分服务端副作用；未知409、非法错误JSON、网络及5xx均UNKNOWN：隐藏identity/accounts/context/CSRF、保留原撤销目标、不自动GETme、不以普通未登录入口放行、不重放撤销写。

明确“重新确认当前会话”按钮执行独立权威读取：GETme401清旧账号数据，显示已确认当前未登录但原恢复仍可能未完整执行；GET200须先校验身份/header并成功获取CSRF，之后同一同步步骤发布可信身份；me/JSON/header/CSRF失败全部维持UNKNOWN。新GETcontext不成为旧写入的新目标，不自动重放写。登录POST5xx或响应丢失也可能已提交Session，保持UNKNOWN且不无条件logout。

## 历轮阻断逐项映射

| 问题 | 最终代码入口 | 直接证据与结论 |
| --- | --- | --- |
| POST真实契约及同账号新代次 | AuthController.java:51；App.vue login | 后端POST返回本次局部context，前端同Session GETme匹配；HTTP contract及前端identity tests通过。历史POST无header证据仅代表变更前版本，不改写。 |
| ADMIN401忙状态/自己清理与被新操作取代 | App.vue login、clearClientSession:81 | SessionRecovery admin401、LoginFailureRecovery及App-identity-sync回归；清旧身份、busy复位、错误可见、可重试，过期操作不结束新busy。 |
| 旧撤销不得作用新Session代次 | SessionCoordinationFilter:14、AuthController recover:106 | 实际Boot双向屏障、同/异账号、不同Session；目标冲突409零认证/CSRF/Registry/SetCookie副作用。 |
| 锁等待期间失效/对象替换 | SessionCoordinationFilter:14、requestwrapper:19 | 生命周期四路径模拟及真实logout/ExpiredSession/外部invalidate等待者409，新Session有效；首次csrf、ID旋转、异常释放通过。 |
| 裸引用属性、写入与旋转窗口 | SessionCoordinationFilter controlled:47、changeSessionId:25 | 真实attribute/rotation/write-window及模拟属性读写删除；无500/误204，Registry先移除的部分副作用不称零副作用。 |
| MVC包装/响应已提交 | SessionCoordinationFilter:38、conflict | 专用ServletException cause识别；committed直接/包装异常保留已发内容并IOException，不伪造204。业务异常仍传播。 |
| 二次失效检查不证明异常起因 | SessionCoordinationFilter uncertain:58 | 混合业务属性IllegalState→外部invalidate→二次检查交错实测，保留同一原Throwable为cause；诊断originUncertain=true，仅操作/异常类，不记录消息、Throwable栈参数或认证值。不声称严格排除业务原因。 |
| 两409错误语义不能混用 | App.vue recoverSession:23、错误JSON:65 | RecoveryOutcome对SESSION_CHANGED/未知409/非法JSON/network/500验证不自动同步、不能普通登录；AUTH_CONTEXT_CHANGED仅一轮立即同步。 |
| 确认身份须CSRF成功再发布 | App.vue synchronizeCurrent:32 | RecoveryOutcome明确确认401/200、csrf-fail/network/json；失败identity/context均null且UNKNOWN。 |
| 旧恢复异步结果与新状态 | App.vue recoverSession逐await generation | 恢复pending实际阻止新login写；测试注入被较新代次取代的上下文后释放旧读取，断言identity/context/error/busy不被旧回写。该注入是组件竞态测试，不伪装真实浏览器登录。 |
| 原allowlist和403/启动代际 | auth-context.js；App.vue loadMe/clubRequest | 全前端包含auth-context及identity-sync和EventCreation/MyRegistrations/ManagerRoster/Export回归通过；StudentEventBrowser实现未修改。 |

## 本轮作者实际执行

完整前端29文件、357次执行、0失败。test-inventory.json记录逐文件SHA及235个test/it或each源码声明匹配（正则计数口径，非357执行、非assert计数）；新增RecoveryOutcome有4项声明12执行。原套件与定向重叠，不相加为独立场景数。最终原始输出frontend-delivery.txt；生产构建build-delivery.txt成功。

后端定向2文件、19方法声明31执行，0失败/错误/跳过：真实BootHTTP 8声明13执行、模拟11声明18执行。原始输出http-complete/maven-output.txt及summary.json。真实并发仍通过CountDownLatch同步点，不用sleep或顺序请求冒充并发；同Session锁、条件409及生命周期窗口回归均实际重跑。Maven项目-gs/-s、隔离MySQL8.4，本次Boot/MySQL进程0、端口关闭、environmentRestored及cleanupChecksPassed=true。未跑无关后端全量，未触碰日常库。

本轮首个前端输出frontend-first.txt真实9失败：旧LoginFailureRecovery mock返回ok但没有真实协议status204，严格成功码检查后保持UNKNOWN；仅补mock为实际204，不放宽安全校验。随后frontend-final355执行与frontend-complete357通过均保留；最终delivery为最后提示保护修改后的同357通过。旧所有失败/历史原始记录保留，未覆盖。

## 复核入口与自查

manifest.json绑定当前相关后端/前端源码、29测试文件、配置、执行脚本、所有本轮原始输出及引用历史证据。HTTP summary有其当次后端被测源码绑定；最终前端稍后仅提示保护修改，由delivery输出和最终manifest绑定。基线HEAD不是已含本轮修复提交。

集中检查范围：锁前/等待/锁后/属性访问/响应已提交；raw稳定锁与facade身份；替换和ID旋转；普通logout；目标零副作用冲突与部分执行生命周期；原cause保留及脱敏诊断；前端clear/catch/finally/busy与每个await代际；未知重试入口与先CSRF后身份发布。未新增共享接口或业务规则，沿用此前A/B已批准条件恢复方向；本地复核报告不是双方回复原文，本轮不独立宣称重新核验固定批准链接。

## 尚未执行及限制

C-评审与证据独立增量复核待执行。真实浏览器双标签Cookie应用时序、真实断网、容器定时过期扫描未执行；受控真实Tomcat Session.invalidate不是定时扫描、忽略响应及mock不是物理断网。D、StudentEventBrowser真实时序、Q-14保持原状态，不改故事/sprint-status，不把本轮自动化扩成真人或完整故事验收。

同Session完整链串行成本保留；容器失效不遵守应用锁，代理在操作失败时只证明二次检查已失效，故保留原cause和来源不确定诊断，并以未确认语义处理，无法回滚既成Registry等副作用。响应已提交时只能中断，不能保证事后可改状态码。



## 普通登录发布顺序阻断闭合（最终增量）

普通login改为parseMeResponse仅解析/校验候选identity/context，候选保持局部；随后readCsrfCandidate以同一登录generation读取局部token，每次await后检查current，最终一次同步写入identity/authContext/csrf。POST成功后立即废弃旧csrf，避免等待期间另一轮登录误用登录前令牌；登录初始CSRF获取亦以局部token和current提交。候选未发布前不会挂载私有角色组件或发角色请求。

同类核对：403原有apply-before-CSRF也改候选+同代际局部token后发布，CSRF失败仅current可清理；旧token不回写新身份。显式恢复和AUTH_CONTEXT_CHANGED409继续沿用先CSRF后发布的已修规则，无生命周期未知语义回退。启动onMounted的初始CSRF跨await也捕获启动generation，过期既不写csrf、不启动后续loadMe、不写错误；loadMe直接调用仍按自己的generation/identity/context快照校验，不改其既有读取契约。

新增LoginPublication.test.js为7项声明、12次执行：三角色CSRF pending无identity/context、私有stub未挂载且无角色请求，成功后发布；网络/非成功/非法token三类失败不泄候选、既定恢复及busy/error保持；旧CSRF成功/拒绝晚到新登录不改新identity/context/error/busy；logout取代旧登录，以及logout后重登再释放旧CSRF；403晚到token不污染新身份的后续写请求；启动初始CSRF迟到不得在新login候选pending期间启动身份读取。

注销及重登交错经组件方法调用触发，普通未登录UI并无logout按钮；记录为组件时序注入，不包装成真人点击验收。挂载检查使用私有stub mounted计数与实际fetch调用记录，未启动真实浏览器。

作者最终执行：定向3文件29执行PASS（publication-targeted-v2.txt），完整30文件369执行PASS（frontend-publication-v2.txt），生产构建成功（build-publication-v2.txt）。新增期间中间9/11/12执行及366/368/369输出全部另存，旧失败和原始357证据不覆盖、不改写。publication-test-inventory.json记录30文件逐一SHA及源码声明数；执行数不是断言数，assert总数NOT_COUNTED。后端源码未改，http-complete/原31次真实Boot/模拟输出和清理摘要复用，未重跑。

原业务规则、Session共享、条件恢复协议、精确allowlist、D/StudentEventBrowser/Q-14/真实断网和定时扫描边界保持；独立增量复核待执行，不标故事完成，无提交推送。


## 提交前交付核查

最终独立复核为静态及哈希核对，独立产品执行0次；作者本轮前端30文件369次执行及构建通过，后端31次为对应源码绑定历史复用，不重复执行。提交前发现早期http-first.txt含安全令牌比较原值，原文仅本地保留、不提交；最终发布manifest移除此原文条目，已有http-first-redacted.txt保留失败及脱敏信息。该变更仅影响交付清单与说明，源码和测试输出未改。旧manifest原文的本地副本保留；旧历史清单不作为当前发布文件全集。

## 登录POST409最终增量

A指出POST409 SESSION_CHANGED可能已部分执行，不能与普通凭据失败混用。修复、最终受限worker执行和新源码绑定见[本项报告](../C-login409-20261120/report.md)及[增量manifest](../C-login409-20261120/manifest.json)。本轮前端结果取代旧369计数用于此增量；后端31次仅历史复用，旧输出及清单保持原样。
