# Story4.1 / 4.2 验收证据集中核对

核对日期：2026-11-25；主线固定为 `339ee352c1b1b912c3e10878a455410f9c3b4bd5`。B只做静态证据/源码与在线评审回执核对，新增产品测试0；不以代码合并替代整故事签收，不把旧结果归为当前主线重跑。

## 结论与责任

- 两个故事均由A实施，B按A→B流程评审和登记。不是交给C补做两个故事，也不需要A重新确认已冻结业务契约。
- PR69已合并：实现 `7df3a868c6cfaeaf989dd6b842e5d42b6fdf0d72`，合并 `839fd7f6878661d50d83d3a507eb171adead1156`。本次API查到reviews为空，评论仅有[B原集中修改意见](https://github.com/83985151/BMAD-Project/pull/69#issuecomment-6999495208)与[A修复回复](https://github.com/83985151/BMAD-Project/pull/69#issuecomment-6999694343)，未定位最终B APPROVE回执；这是归档边界，不据此反推代码有错或否认已合并事实。
- PR72已获[B正式APPROVED](https://github.com/83985151/BMAD-Project/pull/72#pullrequestreview-5986972896)，固定实现 `3628231795443b988fcbf17d785246f40189f341`，合并 `c778781e4d4c71a2adccfd2254ef0a05a830f695`。[B增量回复](https://github.com/83985151/BMAD-Project/pull/72#issuecomment-7029224563)明确批准实现范围，保留故事in-progress，不能据此补造整故事ACCEPT。
- Story4.1的真实下架后HTTP/DB读取链仍为确定的未归档项；Story4.2应优先映射已有审计/写服务证据，而不是重做分页专项。两个故事继续in-progress，本次不新增验收门槛。

## Story4.1：七条AC

| AC | 盘点状态（不是正式签收） | 已有覆盖 | 固定入口/源码符号 | 必须保留的边界及下一步 |
| --- | --- | --- | --- | --- |
| AC1 | TECHNICAL_EVIDENCE_AVAILABLE | 跨社团/停用社团/未知生命周期/字段由MySQL3项及MVC覆盖 | PR69固定实现；docs/story41-admin-global-events-local-results.md | 既有报告与测试来源，非本轮HTTP执行 |
| AC2 | TECHNICAL_EVIDENCE_AVAILABLE | 组合筛选、字面LIKE、大小写/重音、生命周期尾空白已补 | PR69作者修复评论6999694343；AdminGlobalEventMySqlTest.filtersAndPaginatesByNumericId | 3/3为作者历史执行；未发现要求重跑该矩阵的依据 |
| AC3 | TECHNICAL_EVIDENCE_AVAILABLE | 数值ID100/5分页及前端筛选/游标消费已有覆盖 | AdminGlobalEventMySqlTest.filtersAndPaginatesByNumericId；AdminGlobalEvents.test.js | 静态/自动化覆盖不冒充真人浏览器 |
| AC4 | TECHNICAL_EVIDENCE_AVAILABLE | ADMIN先鉴权、字段最小化及404边界已有MVC/源码证据 | AdminGlobalEventMvcTest.protectsBeforeQuery/returnsFrozenFields/blankAndMissingDetail | MVC为受控身份；不冒充真实Session HTTP |
| AC5 | EVIDENCE_GAP | App预选第二活动及重复页签修复可复用；真实下架后HTTP列表/详情与DB对照仍未归档 | PR69 B评论6999495208及作者回复6999694343；docs/story41-admin-global-events-local-results.md | 下架服务历史通过不能替代新增全局查询链路；A先查已有执行材料，确无才补一条定向链 |
| AC6 | TECHNICAL_EVIDENCE_AVAILABLE | 匿名401/学生负责人403、鉴权先解析已有MVC与服务端角色核对 | AdminGlobalEventMvcTest.protectsBeforeQuery；AdminGlobalEventService | 不把组件或MockMvc写成真实跨标签/Session验收 |
| AC7 | PARTIAL | 已提交状态读取与活动全业务列前后快照有DB证据；真实下架后的HTTP/DB同批对照仍缺 | AdminGlobalEventMySqlTest.queriesAreReadOnly；docs/story41-admin-global-events-local-results.md | 既有MySQL只比较club_event全业务列，不能写成全部报名/审核/审计表全字段快照；优先与AC5同一链闭合 |

原报告入口：[Story4.1本地记录](../../story41-admin-global-events-local-results.md)。MySQL3/3、MVC6/6、修复后下架集成组件9/9均为作者历史记录；原完整回归的条件跳过不算真实MySQL通过。忽略目录 `.local/verification/story-4-1-mysql.json` 尚不是可跨机读取的仓库证据。

## Story4.2：五条AC

| AC | 盘点状态（不是正式签收） | 已有覆盖 | 固定入口/源码符号 | 必须保留的边界及下一步 |
| --- | --- | --- | --- | --- |
| AC1 | TECHNICAL_EVIDENCE_AVAILABLE | 多审核/下架记录及来源详情有原MySQL证据；真实管理员处置来源另有HTTP | PR72固定实现及docs/story42-admin-audit-local-results.md；PR79/80 docs/verification/C-story43-signoff-20261123/signoff-matrix.md | 原EVENT查询以直接SQL夹具为主；不能称全部来自本轮真实审核/驳回/下架HTTP |
| AC2 | TECHNICAL_EVIDENCE_AVAILABLE | 55条同来源同毫秒跨50边界、to排除/from包含已获B复核；4.3补v2/混合57记录 | PR72 review5986972896/comment7029224563；AdminRemediationHttpMySqlTest.auditV2MixedSourcesAndOldCursorRejected | 各自原版本/运行分别引用，不把旧游标静默重解释或要求重跑旧分页专项 |
| AC3 | TECHNICAL_EVIDENCE_AVAILABLE | ADMIN鉴权优先与DTO最小披露，当前REGISTRATION内部原因只管理员可见 | AdminAuditRecordMvcTest.authorizationPrecedesParsingAndReading/returnsMinimalListAndSourceSpecificDetails；PR79/80隐私证据 | 不同层次证据不冒充统一最新main复验 |
| AC4 | EVIDENCE_MAPPING_REQUIRED | 查询专项已验证SQL事务提交/回滚/唯一约束；业务服务并发/回滚历史另存，尚需跨版本逐动作映射 | AdminAuditRecordMySqlTest.committedHistoryIsVisibleButRollbackAndDuplicateConstraintFailureLeaveNoFalseRecord；EventReviewMySqlTest；B-story28-main-acceptance；C-story43-remediation | 不能把直接SQL回滚证明成Story2.3/2.8写服务全流程重验；A整理已有成功/失败记录来源，B核对，确有缺口才定向补证 |
| AC5 | INCREMENT_EVIDENCE_AVAILABLE | REGISTRATION已真实接入，非永远预留空集；真实ADMIN_CANCEL到审计查询及v2排序有证据 | PR79固定560bb6163c46e3a3974bdc05309b724712bf9576；PR80正式签收AC6；docs/verification/C-story43-signoff-20261123/signoff-matrix.md | 4.3 AC6签收不能自动扩大为4.2五条全部签收；4.2正式依赖4.1保持不变 |

原报告入口：[Story4.2本地记录](../../story42-admin-audit-local-results.md)。PR72的6/6为原EVENT专项；[4.3矩阵](../C-story43-signoff-20261123/signoff-matrix.md)、[HTTP22摘要](../C-story43-remediation/http-delivery/summary.json)及[A在PR80的正式签收](https://github.com/83985151/BMAD-Project/pull/80#pullrequestreview-6023002297)可复用其各自真实REGISTRATION/v2范围，不把22执行与其他77定向相加为独立验收用例。

## 给A的一次性交接材料（未自动发送）

请按已冻结契约集中整理两个故事的最终AC映射和已有原始证据：

1. 4.1优先查是否已有一次真实管理员下架成功后，调用`/api/admin/events`及`/api/admin/events/{id}`并与同批DB状态核对的记录。若有，仅补固定版本、执行人、脱敏HTTP/DB和清理入口；确实未做时，才由A补最小同链定向执行，同时服务于AC5/AC7，不重跑全量、不让C接替作者测试。
2. 4.2按原审核/驳回/下架服务成功、回滚/竞争失败记录映射AC1/AC4；引用PR72查询证据与PR79/80真实REGISTRATION增量完成AC5映射。先交已有材料，不能把直接SQL夹具称真实写服务闭环，也不必为已通过的55条并列分页再跑一次。
3. 历史源码/JAR/overlay、作者及执行范围分别保留；本机忽略摘要如仍是唯一来源，只提交脱敏摘要及必要原始输出，不交凭据或整库。若某原始记录已不可获取，写明缺失，不补造。
4. B收到同批材料后作出AC范围的最终验收/缺口结论并统一登记；只剩明确验收证据问题时处理该问题，不重复确认业务契约。Q-05、跨机复现和其他项目材料分开管理。

[结构化盘点](summary.json)与[固定评审回执](review-receipts.json)可供交叉核对。下次推进依据上面明确材料，不泛化要求所有历史浏览器、网络或压力组合全部重跑。
