# 真实数据库与本地联调记录

日期：2026-10-30。验证时间：2026-10-30T11:11:17+08:00。本地仓库：`E:\Users\Administrator\Documents\GitHub\BMAD-Project`。分支：`feat/B-project-foundation`；未暂存、提交或推送。

## 实际结果

MySQL8.4.13 已作为项目独立进程在127.0.0.1:3307运行。后端8080与前端5173完成真实连接；开发页面为工程检查页，尚无业务功能。完整停止后再次启动成功。11项运行检查全部通过：

| 检查 | 实测结果 |
| --- | --- |
| 数据库版本/端口/绑定 | 8.4.13，3307，127.0.0.1 |
| Flyway V1 | success=1，记录数1 |
| 项目数据库账号连接 | 可读取本项目数据库与Flyway历史表 |
| 系统账号表访问限制 | club_dev读取mysql.user被拒绝 |
| 后端健康接口 | 200 UP，真实SELECT 1 |
| 前端文档 | 200 |
| 前端代理健康接口 | 200 UP |
| 未认证访问业务路径 | 401 AUTH_REQUIRED |
| 实际停止数据库 | 503 DOWN |
| 重启数据库恢复 | 200 UP |
| 重启后迁移记录 | 仍为1，不重复迁移 |

原始结构化证据见 [local-runtime-checks.json](verification/local-runtime-checks.json)。之前前端构建与3项MVC测试仍有效，范围见 [integration-report.md](archive/integration-report.md)。未将健康页、认证拦截或迁移基线认定为登录、活动、报名故事完成；未执行核心业务并发或性能验收。

## 本机运行配置

- MySQL官方ZIP解压位置：`C:/Users/Administrator/Documents/Codex/2026-10-28/3090-a100/work/mysql-runtime/mysql-8.4.13-winx64`。此目录供当前项目运行，不在交付ZIP中；移动后应人工核对本机配置，脚本不会自动切换已有数据所属的二进制路径。
- 项目数据与配置在 `.local/mysql/`；凭据在 `.local/credentials/`，采用Windows当前用户加密；进程记录与日志同在忽略目录 `.local/`，不随交付ZIP分发。
- 单独创建 `club_events` 与 `club_dev` 本机开发账号，授权仅限该数据库；未操作旧MySQL8.0数据、未注册系统服务、未修改防火墙或全局Java/Maven配置。
- 当前只有Flyway历史表；V1仅检查连接，领域表在对应故事中新增版本迁移。开发账号为本地迁移与开发使用，不代表生产权限方案完成。

## 本轮修复与停启验证

1. Windows临时路径导致Java网络选择器初始化失败：为项目Java进程设置独立 `jdk.net.unixdomain.tmpdir` 后启动成功，不修改系统设置。
2. 本机Java入口会另起实际JVM：解析 `java.home` 并直接启动真实java.exe，以准确保存/停止实际后端PID。修复后执行了完整停止与重新启动。
3. MySQL监听端口关闭早于进程退出：等待已核实归属的原进程真正退出再重启，避免InnoDB文件暂被占用。数据库中断恢复与完整停启均通过。

启动/停止脚本仅管理已核实命令行归属的本项目进程；端口冲突或凭据缺失直接停止，不重置已有数据。使用方式见 [README.md](../README.md)。

## 下载核验

从 [MySQL官方8.4下载页](https://dev.mysql.com/downloads/mysql/8.4.html) 获取8.4.13 Windows ZIP；MD5与官方公布值一致，另存SHA256，见 [mysql-download.json](verification/mysql-download.json)。参考 [MySQL初始化说明](https://dev.mysql.com/doc/refman/8.4/en/data-directory-initialization.html) 使用安全初始化，随后替换随机临时口令。Java临时目录处理参考 [OpenJDK17 Windows PipeImpl](https://raw.githubusercontent.com/openjdk/jdk17u/master/src/java.base/windows/classes/sun/nio/ch/PipeImpl.java)。

## 下一步与未完成项

A实现故事1.1/1.2；B维护冲刺/依赖并评审A代码；C在自己的电脑复现并评审B工程。Excel库、剩余生命周期/停用/排序/导出口径、异常动作与NFR条件继续按规划文件确认。当前未创建登录账号，也未完成三人跨电脑验证、PR与交叉评审。六项已确认规则继续生效，不重复确认。
