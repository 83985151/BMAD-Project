# Story 4.1 管理员全局活动查询：本地验证记录

验证日期：2026-11-19（Asia/Shanghai）
分支：`feat/A-story41-admin-global-events`
基线：`ebba26135bd1b71a3316eeb2f6ba1f44d0c8d62f`

## 已实现范围

- `GET /api/admin/events`：ADMIN 全局只读列表，五项筛选、字面 LIKE 转义、固定 ID 游标和 100 条上限。
- `GET /api/admin/events/{eventId}`：管理详情，不返回报名、审计、操作者或编辑令牌。
- Vue 管理员全局活动页：筛选、分页、详情、空态、错误、未知生命周期展示及既有下架导航。
- 无 Flyway 迁移；未修改审核、报名或下架写事务。

## 实际执行结果

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| Story 4.1 MVC | Maven 3.9.9，`-Dtest=AdminGlobalEventMvcTest test`，项目 `-gs/-s` | 6 项通过，0 失败，0 错误 |
| 后端完整回归 | Maven 3.9.9 `test`，项目 `-gs/-s` | 498 项发现；224 项执行通过，274 项按环境条件跳过；0 失败，0 错误 |
| 前端完整回归 | `npm.cmd test -- --run` | 26 个文件、324 项通过 |
| 前端生产构建 | `npm.cmd run build` | 通过，31 个模块转换完成 |
| Story 4.1 MySQL | `pwsh -NoProfile -File scripts/Test-AdminGlobalEventsMySql.ps1` | MySQL 8.4.13 隔离库，3 项通过，0 失败/错误/跳过；随机库已删除 |

MySQL 测试实际覆盖停用社团、未知生命周期、可空字段、公开取消原因、关键词大小写与重音规则、`%_!` 字面匹配、组合筛选、数值 ID 排序、100/5 游标分页及查询前后全部活动业务列快照不变。脱敏摘要保存在忽略目录 `.local/verification/story-4-1-mysql.json`。

## 失败与修复记录

1. 初次 MVC 运行因详情 `@PathVariable` 未显式命名而出现 3 个错误；补充 `@PathVariable("eventId")` 后 5/5 通过。
2. 管理员页签替代多个组件同时渲染后，旧前端测试仍依赖旧加载顺序；改为显式进入对应页签并更新请求序列后完整 322/322 通过。
3. 初次 MySQL 专项的夹具社团名也包含 `%_!`，导致关键词命中整社团而非单活动；分离社团名与活动标题夹具后 3/3 通过。该失败是测试预期问题，查询实现未放宽。
4. 复核发现鉴权顺序、Unicode 空白、分页失败重试和下架目标清理边界；修复并新增 1 项 MVC、2 项前端测试后，完整后端 498 项发现、前端 324/324 与 MySQL 3/3 均通过。

## 尚未完成

- 未执行真人浏览器验收。
- 本轮未重新执行一次真实下架写入后的 HTTP 查询联调；既有下架服务未改，当前只验证导航复用与管理查询读取数据库已提交状态。
- 尚未提交、推送或创建 PR；B 尚未评审。因此 Story 4.1 与 Sprint 状态保持 `in-progress`，不标记 `done`。
- Q-05、Q-16 未关闭；本实现不处理 Story 4.2 或 4.3。
