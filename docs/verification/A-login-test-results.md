# Story 1.1 A-login 验证记录

验证日期：2026-11-09（Asia/Shanghai）  
分支：`feat/A-login`  
环境：Windows 10、Java 17、Maven 3.9.9、Node 24.18.0、MySQL 8.4.13

## 后端测试

命令：

```powershell
cd backend
mvn -gs ../tools/maven-central-settings.xml -s ../tools/maven-central-settings.xml test
```

结果：

```text
Tests run: 84, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

覆盖范围包括正确/错误密码、不存在账号、缺失字段、三种角色、客户端伪造角色、DISABLED 账号、CSRF、Session 复用和退出失效。真实 MySQL 隔离套件 9 项全部通过，覆盖 V1→V2、账号约束、BCrypt 摘要、初始化幂等和回滚检查。

## 前端构建

命令：

```powershell
cd frontend
npm.cmd ci
npm.cmd run build
```

结果：`vite build` 成功。

## 本机运行联调

- MySQL 8.4.13：`127.0.0.1:3307`
- Spring Boot API：`http://127.0.0.1:8080`
- Vue/Vite：`http://127.0.0.1:5173`
- CSRF 获取成功
- `dev_student` 登录成功并返回数据库角色 `STUDENT`
- 登录后 `/api/auth/me` 可复用 Session
- 退出后原 Session 返回 `401`

密码和数据库凭据未写入本文件、代码或 Git。
