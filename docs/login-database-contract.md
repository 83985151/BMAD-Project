# Story 1.1 用户与角色数据库接入说明

维护人：谭园园（角色 B）；日期：2026-11-08。

## 本轮范围

我按 A 的请求增加 `V2__accounts_and_roles.sql` 和显式开发账号初始化工具，保留已执行的 V1。账号结构用于 A 接续真实数据库认证，不包含登录页面、认证接口、Session、CSRF、CurrentUser、注册或账号管理。初始化CLI不注册为Web入口，也不会随普通应用启动自动创建开发账号。

本分支 `feat/B-login-database` 从本次获取的 main `f5d2037528b2346691bedcd29da11e2db7ee091f` 创建；未混入独立活动锁分支。V2 是本次明确要求的迁移号，合并前仍须检查远端是否有人新增同版本。用户正式环境不自动运行开发账号工具。

## 表与字段契约

`app_role` 的主键 `role_code` 保存 STUDENT、CLUB_MANAGER、ADMIN。V2 仅插入这三项非秘密角色，不插用户或默认密码。

| app_user 字段 | 类型及约束 | A 接续用途 |
| --- | --- | --- |
| user_id | BIGINT，自增主键 | 稳定内部身份，Java Long；API中按已讨论方案输出字符串 |
| username | VARCHAR(64)，非空、拒绝纯空格及首尾普通空格，唯一 | 登录名，不替代内部userId；数据库大小写不敏感、重音敏感 |
| password_hash | ASCII VARCHAR(60)，只接受基本BCrypt格式长度及前缀 | 使用现有 BCryptPasswordEncoder 验证；不是明文，不返回客户端 |
| role_code | 引用 app_role 的外键，每用户一个角色 | 对齐 A 的 UserRole；数据库不存 ROLE_ 前缀 |
| account_status | ACTIVE / DISABLED，默认 ACTIVE，CHECK约束 | 对齐 AccountStatus；不据此宣称旧Session即时撤销已实现 |
| created_at / updated_at | UTC DATETIME(3)，默认 UTC_TIMESTAMP(3) | 不依赖连接会话时区；后续修改必须显式写入UTC updated_at，不隐式触发本地时间更新 |

用户名选择 `utf8mb4_0900_as_ci`：例如 dev_student 与 DEV_STUDENT 冲突，但带重音名称不同。此处是供 A/C 评审的具体数据库口径，不宣称此前 PRD 已明确这一细节；如需调整必须在 V2 首次正式合并/执行前达成一致，执行后不得回写历史迁移。

数据库检查限制基本摘要格式，实际生成和验证用 BCrypt，不把前缀约束当成完整密码安全证明。本轮开发初始化密码至少12字符、UTF-8最多72字节，防止BCrypt输入截断；这不是代 A 决定所有未来登录/注册表单规则。

查询示意（只给服务端认证使用，须使用参数绑定）：

```sql
SELECT user_id, username, password_hash, role_code, account_status
FROM app_user WHERE username = ?;
```

现有 PasswordEncoder 是 BCryptPasswordEncoder，摘要不带 `{bcrypt}` 委托前缀；A 若改为 DelegatingPasswordEncoder，需显式兼容，不直接更换编码器使现有摘要不可认证。使用 Spring 的 roles(...) 构造权限时会加 ROLE_，不要对数据库代码重复添加前缀。

## 本机账号初始化

先按 README 准备独立 MySQL 8.4 和数据库账号。默认脚本从忽略目录 `.local/mysql/runtime.json` 及 Windows 用户加密凭据读取连接；或成套使用 DB_URL、DB_USERNAME、DB_PASSWORD 环境变量。不能混用一部分环境配置和一部分本地配置；CLI只接受显式本机 localhost/127.0.0.1 目标。

```powershell
# 默认隐藏输入三类密码，不回显；已经有本机加密凭据则复用。
./scripts/Initialize-DevAccounts.ps1

# 自动化准备：首次生成随机密码，以当前Windows用户加密保存，不打印。
./scripts/Initialize-DevAccounts.ps1 -GeneratePasswords
```

工具先打包后端，随后启动独立CLI进程执行 Flyway 并初始化账号，不启动HTTP。已有最新JAR可加 `-SkipBuild`；依赖缓存完整可加 `-Offline`，可用 `-MavenRepository` 指定本机缓存。命令行参数不传密码，秘密只传入子进程环境；子进程诊断不直接输出，避免配置泄漏。

| 开发用户名（非秘密） | 角色 |
| --- | --- |
| dev_student | STUDENT |
| dev_manager | CLUB_MANAGER |
| dev_admin | ADMIN |

本机副本保存在 `.local/credentials/dev-accounts/default/student.xml`、`manager.xml`、`admin.xml`，仅当前Windows用户可解密，不跨电脑复制。可以用 `-CredentialSet` 选择不同的本机凭据组；不要在同一个目标库上用新随机组尝试重置已有账号。

若测试需要读取随机密码，可在本人本地将加密凭据赋给测试进程环境，不打印、不录屏、不上传：

```powershell
$credential = Import-Clixml ./.local/credentials/dev-accounts/default/student.xml
$env:TEST_STUDENT_PASSWORD = $credential.GetNetworkCredential().Password
# A 的测试运行完后清除进程变量
$env:TEST_STUDENT_PASSWORD = $null
```

同一凭据组使用本机排他文件锁，覆盖读取、生成和数据库初始化全过程；并发调用明确失败，避免互相覆盖凭据。重复执行使用原凭据校验账号，保留userId、摘要和时间；密码/角色不匹配或账号停用时失败，不覆盖、不提权、不重新启用。三个账号的插入在同一事务中，后一个冲突时前面的新增回滚。新密码先保存本机加密副本，再执行数据库操作，避免初始化失败后丢失随机密码；这不是密码重置功能，排查时不得盲目删除旧数据或凭据。

## A 的接续边界

A 在 UserDetailsService 中接上述参数化查询，用 BCrypt 校验密码，建立真实 Principal/Session，并在 1.2 提供统一 CurrentUser。角色和状态从数据库读取，不从前端取值；学生、负责人、管理员开发账号不是生产账号。账号停用对旧Session的生效时机仍待 Q-12，不由初始化脚本决定。

V2 目前没有社团表、负责人归属表、活动或报名表。CLUB_MANAGER 的角色不等于已经有社团归属；跨社团资源授权待 1.2/1.3 实施，不先在用户表增加未经协调的 club_id。

## 独立验证

```powershell
./scripts/Test-AccountDatabase.ps1 -MySqlHome '本机MySQL8.4程序目录'
```

该命令启动全新本机实例/随机端口，账号测试只接受 `b_login_db_` 随机后缀库；从V1升V2，运行数据库约束/摘要/幂等/冲突回滚/UTC时间测试及原MVC测试，再真实调用打包CLI和PowerShell初始化脚本两次。执行后关闭实例，证据和加密凭据留在忽略目录，不重置原开发库。缺少显式数据库测试环境时，普通Maven测试会跳过这些MySQL项，不能当成真实数据库验证。

Flyway 当前依赖在 MySQL8.4 上会输出“最新验证支持版本为8.1”的兼容性提示；本轮保留既有依赖，通过实际迁移验证记录结果，不隐瞒提示也不把它等同于完整版本兼容/NFR验收。未来升级依赖另行评审。

本轮只交付数据库准备，Story1.1的登录验收不能据此标完成；B编写的部分按分工交C评审，A接续实现认证及页面。

本轮隔离验证结果：9 项真实 MySQL 数据库测试和 3 项 MVC 基础测试全部通过、无跳过；打包 CLI、安全初始化脚本、重复执行保持不变和凭据组并发互斥检查通过。结果见 [验证摘要](verification/B-login-database/summary.json)，原始 Maven 输出见 [构建记录](verification/B-login-database/maven-output.txt)。这些证据来自 B 本机，不替代 C 独立复现。
