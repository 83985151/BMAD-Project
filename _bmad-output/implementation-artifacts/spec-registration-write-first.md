---
title: '首次报名原子写入切片'
type: 'feature'
created: '2026-11-09'
status: 'done'
route: 'oneshot'
review_loop_iteration: 0
---
<frozen-after-approval>
## Intent
依据用户已批准的最小方案，在待审 PR #12 的 V4 分支提交 16caef09a301c7ab9e0d337d302cb0c572c77f97 上建立独立分支 feat/C-registration-write。实现首次有效/候补报名、合法同轮重复只读返回、异常整体回滚；不实现重报、取消、递补、HTTP、身份或页面。复用真实 B 活动锁、BusinessTime、现有判断策略、同一数据源 READ_COMMITTED 事务。不修改 V1～V4。不提交、推送或改变故事/冲刺状态。
未知活动生命周期不得写入；完整映射未定时显式返回接入缺口。首次 round/version=1 仅 C 本次提案，待 A 评审。真实隔离 MySQL 验证四表原子写、重复快照不变、分阶段故障和最后名额竞争，保存无秘密证据。PR #12 不视为已合并或定稿。
</frozen-after-approval>
## Implementation Notes
本子任务目标单一；无新增迁移、外部业务数据变化或公开接口。采用 oneshot 路线。已有契约 U1/U3/U4 和 B 活动锁作为边界；未知生命周期通过默认未决映射停止写入。内部可信用户输入不替代认证；测试夹具不代表身份、状态规则完整联调。
拟新增 application/RegistrationWriteService.java（含内部命令、结果、映射边界）、persistence/JdbcRegistrationRepository.java、RegistrationWriteMySqlTest.java、隔离脚本及说明/证据。持久化意图由现有 RegistrationFacts 类型映射，不额外引入通用规则框架。仅子任务规格记录进度，不关联故事完成状态。

已完成独立代码分支和上述两项生产类；生产没有LifecycleMapping默认放行实现，未定映射显式停止。首次1/1提案写入当前/历史/请求，候补游标同事务。新脚本独立发布至C-registration-write，不覆盖V4旧证据。真实MySQL最终28项通过，实例b63b7892d3f1已停止且环境恢复，证据见docs/verification/C-registration-write。首次20项中4项测试夹具故障失败已如实保留，修复后23项通过再补强为28项。未实现后续故事/HTTP/身份；无提交推送。此处done仅限本切片本地工作，不是故事3.1完成、A评审通过或PR12合并。

## Review Triage Log
| 发现 | 判定与处置 | 证据 |
| --- | --- | --- |
| 执行依赖未完整纳入哈希 | medium，patch：补Decision、活动快照/接口/状态、pom、公共脚本及Maven设置 | 新脚本verificationFiles；最终摘要可核验 |
| 迁移仅执行后哈希 | medium，patch：V1～V4加入执行前后统一核对 | 运行前verificationSources及运行后比较，拒绝变化 |
| 成功写入仅行数/返回断言 | medium，patch：assertFirstFields完整字段匹配 | 三表身份、轮次、状态、动作、时间、前置条件和序号 |
| 新请求字节实现缺少验证 | medium，patch：精确查询、UTF8边界及非法标识拒绝 | 两项新MySQL测试四表不变断言 |
| 同标识异参接线缺少验证 | medium，patch：新增只读拒绝测试 | REQUEST_MISMATCH及前后快照相等 |
| 本切片锁后跨截止未覆盖 | medium，patch：真实锁等待后推进Clock | 查询匹配等待/持锁连接与活动1，锁后拒绝且四表空 |
| 取消活动首次请求未覆盖 | medium，patch：新增无当前记录拒绝写测试 | EVENT_CANCELLED且四表快照不变 |

独立复核人只读回看确认7项均落实；未替代A正式代码评审。最后检查源码哈希匹配、迁移无差异、git diff --check通过。

## 本轮复核修订记录
以上冻结意图及先前测试保留为当时历史。当前基线为07b615d052ae2e2827b97ed3e0471bcb913af011，PR #12已合并；写入切片仍待A正式评审。本轮仅补逐学生返回ID/状态与数据库匹配、同人CREATED/EXISTING及四表不重复断言、新增非零游标失败后恢复1和后续成功取得2的测试，并同步说明/定向脚本数量与证据。B未确认生命周期映射，生产默认停止及夹具边界不变。不改生产源码/迁移/故事状态，不提交推送。实际定向结果：新隔离实例8251f5ed267e、MySQL8.4.13、29项通过，0失败/错误/跳过，完整脚本退出0。正式证据已更新至docs/verification/C-registration-write；此前28项证据留在本轮隔离目录previous-evidence。基线07b615d052ae2e2827b97ed3e0471bcb913af011，哈希匹配、实例停止、环境恢复及清理检查成功；未运行无关回归。

| 本轮复核项 | 处置与实际验证 |
| --- | --- |
| 并发返回未逐学生对数据库 | 已补ID、状态、候补键匹配，以及创建决策与状态一致；本轮定向通过 |
| 同人并发返回语义断言不足 | 已补恰有一CREATED、一EXISTING、完整记录相同、三表各1且游标0；本轮定向通过 |
| 非零游标回滚未覆盖 | 新增已有序号1、关联写后失败、四表快照相等、后续成功取2；本轮定向通过 |
| 当前状态仍写PR12待审 | 在历史起点之外追加已合并及当前07b615d基线；B生命周期映射仍未确认 |

## 2026-11-10 已合并生命周期依赖接入

用户本轮授权在保留未提交代码前提下同步main，已备份至.local/registration-write-before-lifecycle并仅快进至b2bfbde43f389a2cdc1c91c3e4688323dac12c1b。生产生命周期改用真实B的cancelledForRegistration，不再C测试映射；未知状态抛异常停止。社团边界ClubEligibility无生产默认实现，只对新增检查，缺失/不可用无写入；合法重复不被此缺口误拒绝。未开放HTTP、未扩展重报/取消/递补，不改变故事或冲刺状态。

真实隔离MySQL最终34项全通过、0失败/错误/跳过，实例e7714eb99f6b，摘要及原始日志更新于docs/verification/C-registration-write；实例停止、环境恢复和清理成功。先前首轮因尾空格夹具违反V3而1项报错，改DRAFT后复测，不改迁移。此前历史和旧证据保留；未提交推送。
