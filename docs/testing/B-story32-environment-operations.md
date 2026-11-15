# Story3.2 隔离环境操作

本工具只承担B侧部署、账号和受控数据准备。C仍负责ID-D1及查询功能的实现、单元/组件/真实Session HTTP测试，A负责正式评审。环境准备核验不增加产品验收通过数，12轮Q-14仍NOT_RUN。

## 准备及使用

在仓库根目录使用PowerShell7.5、JDK17、Maven及MySQL8.4。`Prepare`必须显式提供MySQL程序目录，不读取日常3307配置；`Revision`推荐使用完整固定Git SHA。源码经Git归档重新构建，源码和JAR各留SHA256，Maven同时指定项目`-gs/-s`，不改全局配置。

```powershell
./scripts/Story32-Environment.ps1 -Action Prepare -Name q14-final -Revision <完整Git提交SHA> -MySqlHome '<MySQL8.4解压目录>' -Offline
./scripts/Story32-Environment.ps1 -Action Start -Name q14-final
./scripts/Story32-Environment.ps1 -Action Verify -Name q14-final
./scripts/Story32-Environment.ps1 -Action Stop -Name q14-final
./scripts/Story32-Environment.ps1 -Action Reset -Name q14-final
```

若需复现环境工具自身检查，在已Prepare且未用于正式测量的隔离Name上执行`./scripts/Test-Story32Environment.ps1 -Name <Name>`。它会故意改变该隔离夹具的社团/截止/队列数据，验证拒绝后恢复并停止环境；不操作计时账号的HTTP登录，不验证ID-D1。

首次可省略`-Offline`，由项目镜像配置下载缺失依赖。准备完成后默认停止所有本次启动的进程；仅`Start`成功时保留运行。重复`Start`、运行时`Reset`均拒绝，保留已有运行环境。`Verify`只读取业务数据、检查密码是否匹配，不建立HTTP登录；会为本次核验启动并随后停止数据库，已有运行环境则保持运行。

`Reset`必须先`Stop`，它先将七张业务表保存为带时间的本机UTF-8快照，再在事务中恢复两个活动和报名夹具。所有操作检查本工具目录、端口、实际datadir及数据库归属标记；不提供任意连接串参数，不使用日常3307。已存在环境不允许再次`Prepare`覆盖，换固定集成版本时使用新Name。

停止独立扫描MySQL子进程，操作前复核PID、创建时间和命令行；数据库优先正常SHUTDOWN，未完成初始化的本工具进程可按精确身份停止。不清理其他Java/MySQL进程，不递归删除数据目录。

## 私有文件及账号

环境位于忽略目录`.local/story32-environment/<Name>/`，`runtime.json`记录端口、datadir、源码提交、JAR哈希及账号别名。密码仅在当前Windows用户可解密的DPAPI XML中保存；不上传XML、数据库目录、原始连接诊断或包含密码摘要的用户表。

- 计时账号：`q14_p01_r1`至`q14_p06_r2`，共12个，独立随机密码、独立BCrypt摘要，角色STUDENT、状态ACTIVE。
- 占位账号：`s32_seed_1`至`s32_seed_4`，仅构成满额受控夹具。
- 开发管理员/负责人由既有初始化CLI创建，凭据也仅在本地加密保存。

初始化工具不登录计时账号。后续若人工或其他工具使用过某账号，不能凭重置断言它从未登录；正式计时前由组织者核对账号使用记录并提供全新浏览器会话，必要时用新环境/账号替换。当前工具不招募学生、不采集知情同意、不填写测量结果。

## 固定数据

| 活动ID | 夹具 | 准备状态 |
| --- | --- | --- |
| 1 | OPEN | ACTIVE社团、PUBLISHED、截止2090年、容量3、有效0、候补0、队列高水位0 |
| 2 | FULL | 同等开放资格、容量2、2条EFFECTIVE、2条WAITLISTED，候补键3和8、高水位10 |

四条受控报名同时具备REGISTER历史及请求关联；序号空洞和高水位来自明确的SQL夹具，不宣称真实历史点击。期望新报名在FULL取得键11及动态位置3，这一产品行为仍由C的功能测试和后续集成证据验证；环境工具只核对准备基线。正式学生的结果必须经现有报名入口产生，不能预写本人报名冒充操作成功。

本轮固定主线准备构建为`25a34da041bf7386f58dece5ec2ff2b835c829bf`，并非C最终ID-D1/Story3.2构建。未启动前端或修改共享代理；C交付固定集成提交后，在新Name下重新Prepare，再对接页面和代理。当前CSS视口、网络观测、真实参与者及排期仍待正式执行前落实。
