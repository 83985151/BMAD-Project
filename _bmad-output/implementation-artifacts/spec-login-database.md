---
title: Story 1.1 的最小用户角色数据库准备
type: feature
created: 2026-11-08
status: done
route: oneshot
---

<frozen-after-approval>

## Intent

本人按 A 的明确请求为故事1.1交付 V2 用户/角色迁移、三类开发账号安全初始化、字段及唯一性契约和 README，供 A 接续数据库认证。V1 不改；不实现登录、Session、CSRF、注册、账号管理及账号停用撤销时机；不将整个故事标完成。

从本次成功获取的 main f5d2037528b2346691bedcd29da11e2db7ee091f 创建 feat/B-login-database，不包含未推送活动锁分支。用户明确指定 V2，仅在隔离库实际执行并验证，不触碰现有缺少凭据的开发库。一个用户引用一个已知角色；用户名大小写不敏感、重音敏感唯一，字段长度64；该具体数据库口径交 A/C 评审。密码仅 BCrypt，开发初始化显式执行，重复执行校验既有账号、不静默重置；停用账号不自动恢复。角色代码沿用 A 的 STUDENT/CLUB_MANAGER/ADMIN，账号状态 ACTIVE/DISABLED 仅存储，不推导旧Session撤销策略。

数据库实测覆盖迁移升级/重跑、主键/唯一/外键及约束、密码摘要匹配与错误密码、幂等/冲突/回滚和UTC时间。安全脚本使用子进程环境传密码、本地DPAPI凭据，不输出明文或摘要。测试通过并独立复核后建立本地提交，按用户请求推送独立分支并创建PR；不自动合并。

</frozen-after-approval>

## Implementation Notes

- 沿用已安装 BMAD build 工作流。原活动锁提交 b093a8abde5c22d4046d3176dbb46c9b26f21ca7 独立保留。

- 已完成 V2、显式开发账号初始化、数据库契约、README 和隔离 MySQL 验证脚本。V1 保持原样；当前开发库未执行迁移，整个 Story 1.1 仍未完成。
- 2026-11-08 最终验证：真实 MySQL 8.4.13 数据库测试 9 项、原 MVC 测试 3 项全部通过且无跳过；打包 CLI 初始化、重复执行稳定性、凭据组并发互斥反向检查通过。证据见 docs/verification/B-login-database/summary.json 和 maven-output.txt。
- 独立代码复核发现 1 项 P2：首次并发初始化同一凭据组时可能覆盖本机密码文件。已在读取或生成凭据之前取得组级排他文件锁，并持有至 CLI 完成；异常释放。追加真实脚本互斥检查，复核确认该项关闭，无新增问题。
- 此处 done 仅指本次最小数据库准备任务完成；成员 C 的正式评审、A 的登录实现及整条故事验收均不由此替代。
