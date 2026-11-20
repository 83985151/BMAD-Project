# Session协调生命周期增量修复（2026-11-20）

基线51b2f8adb3c15ee13274cb2ec5464a3d940bb2e9，当前未提交工作树；仅本地，独立增量复核待执行。

## 最小实现

捕获Session后取得对象锁，再验证getCreationTime有效且request当前Session引用严格相同；已失效或对象已换统一409 SESSION_CHANGED，终止安全链，不在旧锁下创建替换Session，不视为成功撤销。ID旋转只改ID且保持对象，允许继续。首次无Session的login/csrf显式创建对象后进入同一规则；无Session恢复409且不创建Cookie。

链内requestwrapper绑定捕获对象：后续getSession(true)或changeSessionId发现对象失效/替换则抛专用异常，过滤器409终止；getSession(false)仅返回null而不创建对象，使正常logout主动失效后框架只读收尾保持204。只捕获专用生命周期异常；filter自身Session属性读取的IllegalState转换为生命周期异常，其他业务链IllegalState继续传播，不以catch当撤销成功。已提交响应后遇异常不伪造409或204，抛IOException明确恢复未确认。

## 作者执行

后端定向两测试文件，12方法声明、19次执行，0失败/错误/跳过：真实Boot+隔离MySQL LoginContractHttpMySqlTest为7声明10执行；MockHttpSession模拟SessionCoordinationFilterTest为5声明9执行。次数不是断言数，expect/assert总数未统计。

真实HTTP通过可控屏障：普通logout在控制器持锁暂停，recover捕获同对象等待，logout失效后recover409无Set-Cookie；账号expireNow标记后ExpiredSessionFilter的isExpired检查持锁暂停，recover等待，过期失效后409；测试线程直接对真实Tomcat Session调用invalidate模拟容器外部失效，在不遵循对象锁条件下等待者409。每项随后新建Session登录203仍有效。最后一项是实际容器Session对象的受控外部invalidate，不是容器定时过期扫描，不夸大为真实定时expiry验证。

同时保留前轮同/异账号旧目标409、双方向并发、Registry/CSRF/Cookie不变、退休目标幂等重试。真实首次登录POST无CSRF返回403；GETcsrf创建Session后正常登录；同账号重登证明Session对象相同、context更新（未输出原值）。

模拟屏障验证四条auth路径的失效等待者、有效captured对象被另对象替换时拒绝进入且新对象数据不动、首次login/csrf链内持锁、链中失效不得创建替换Session，以及业务异常传播后另一线程仍可取锁。

首轮失败真实保留first-maven.txt：正常logout结束后框架getSession(false)被过度阻止导致204变409；修正只读返回null后通过。second-run为中间通过；final-run及http-final/maven-output.txt、summary.json为最终源码验证。Maven使用项目-gs/-s；HTTP10+模拟9合计19执行。环境清理：本次Boot/MySQL进程0、端口关闭、environmentRestored=true，详见summary；未触碰日常库。

## 边界与复用

容器自身超时/外部invalidate不自动遵循应用对象锁。修复保证获取锁后检查及框架经包装request访问不悄悄创建新对象；不声称冻结容器生命周期，或将已发生写入回滚。容器定时扫描真实时序NOT_RUN，外部invalidate屏障与expireNow场景分别记录。普通业务读请求同Session串行成本保留，不扩性能重构。

前端源码和构建产物未改，复用C-conditional-session-recovery-20261120/full-409-sync.txt（28文件345执行通过）及build-409-sync.txt，不默认重跑。原证据、失败记录及10个历史未跟踪文件保留；无提交推送，不改故事状态。D真实双标签、StudentEventBrowser真实时序、Q-14保持原状态；自动化不替代真人验收。

## 属性访问窗口后续
后续独立复核识别的裸Session属性窗口已增量修复，参见 ../C-session-access-20261120/report.md 。本报告原19执行保持历史，最新30执行另存；独立增量复核待执行。
