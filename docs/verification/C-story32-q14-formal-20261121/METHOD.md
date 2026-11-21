# 冻结方法与取证对应

正式来源见README固定提交链接。本节忠实转录必要方法，不另造验收口径。

## 人员、任务与轮次

6名真实目标学生、非本功能开发/测试作者，匿名P01–P06；资格与同意由用户确认，观察员C。未共享姓名、联系方式或签名。每人两轮，P01–P03 OPEN→FULL，P04–P06 FULL→OPEN；每轮不同账号、新浏览器会话、两轮不同活动名称。正式账号是q14_p01_r1至q14_p06_r2；dev_student仅预检，不占正式样本。

统一中性任务：“使用提供的学生测试账号登录，找到指定活动，阅读详情并提交报名，进入我的报名确认当前结果，告诉观察者你现在是否占有名额；若为候补，指出当前候补位置。”参与者只获指定活动名，不获按钮路径或预期答案，AI不代操作。

## 计时与判据

起点：已加载完成的登录页，统一开始后参与者首次操作时C同步记录T0，不提前登录。终点：本人列表/详情权威状态已显示，参与者准确口述有效/候补及候补位置，C记录T1。使用本机观察员单调计时器，耗时=(t1Ticks-t0Ticks)/frequency，频率10000000；原始墙钟含+08:00，不能拿聊天时间反推。人工同步精度未独立量化，tick数值精度不等于人工打点准确度。

每轮≤180秒、路径完整、准确识别占额/候补及位置，无导航帮助、越权或重复业务写入，才记PASS。登录、加载、思考、错误重试及刷新均计入，不暂停或重新计时覆盖。超时、识别错误、需要提示为FAIL；网络/服务故障记INTERRUPTED，退出记WITHDRAWN，保留原因和已用时间；后续受影响复测另runId，不删除或累计原失败。本批C报告无帮助或异常，12个唯一runId均只保留一次正式计时和一次报名POST201。

原安排约60分钟，经用户确认全部同学同意延长50分钟，约至15:02。只延长组织窗口，未修改每轮180秒标准。准备/交接/恢复时间不计入任务耗时。

## 夹具与恢复

OPEN：活动1“Q14 有空位活动”，容量3、有效0、候补0。FULL：活动2“Q14 满额活动”，容量2、有效2、候补2、持久候补键3/8、高水位10，新参与者本次键11、动态位置3；该预期仅用于观察员核验，不向参与者提示。社团ACTIVE、活动PUBLISHED、未关闭/未取消，截止2090-01-01。所有实际状态以轮前快照为准。

每轮证据先保护，再由准备人员在隔离实例停止Vite、Stop→Reset→Verify→Start并重启Vite。正式账号轮前无报名；已用账号的使用历史保留在本表和原包，不因Reset清空报名就冒称从未登录。原始前/后快照使用READ ONLY REPEATABLE READ，不访问日常库；截图与DB是邻近时间对照，不是同一时刻或同一事务。snapshot-timing.csv的file字段是原包快照名，对应共享data/database-snapshots.json中source字段。

## 共享投影与校验方法

- 截图12张按原字节复制，索引记SHA256。没有AI生成、重绘或修改，精确截图采集时刻UNKNOWN，图片中的报名时间不是截图时间。
- data/timers.json：逐轮原计时文件完整内容、原文件名和原SHA256；重新计算ticks差，不从页面HTTP耗时取代。
- data/requests.json：原逐轮计时窗内请求数组，只含time/method/path/status/testUsername/role白名单。未保存请求体、Headers、Cookie、CSRF或认证标记。源文件名、源SHA256可追溯；只读请求重复不算新增业务用例。
- data/database-snapshots.json：原24个TSV按段解析，保留目标活动、相关当前/历史/队列、本轮合成账号userId及正式账号当前记录总数；去掉物理datadir、环境owner UUID及无关活动/账号行。每条包含源文件名、原始字节SHA256、快照UTC与归属检查结论，不补造新数据库结果。
- data/test-account-map.csv：首次轮前快照的12正式账号和4种子账号最小映射，无密码摘要和参与者身份。round-comparison.csv逐轮映射账号、状态、键、动态位置、一次POST201和me身份；原始数据仍可查前述投影。
- trials.csv除evidence字段改为包内入口外，其余记录与原包一致；observations.csv保留C报告原话和报告记录时间，不把补充报告时间当实际口述时间。P01首轮第一次回传的是任务说明，后由C补充“占有名额”，没有重跑或改计时。
- ports/launch-records.json与process-records.json保留原绑定/进程记录值及源SHA；vite-ready-original.log按源日志块保留原文，transition-records.json保留原交接日志，不把固定工具输出“Q14仍NOT_RUN”当成人工正式轮次状态。

哈希核对：以manifest.json／SHA256SUMS.txt重算归档文件；以source-provenance.json与各raw/projection条目的源SHA对照作者保留的原包；单独核对12个runId、账号、计时、快照和图片一一对应。此核对不需启动产品、MySQL或重跑浏览器验收。

本目录.gitattributes仅对本证据包设置 * -text，避免core.autocrlf转换改变原始证据与哈希；不修改机器全局Git设置或产品目录。Git diff仍可按文本查看JSON/CSV/Markdown。

包内.gitignore仅放行本包选定的两份原始.log，避免仓库默认日志忽略规则漏交；不放行任何.local或其他任务日志。
