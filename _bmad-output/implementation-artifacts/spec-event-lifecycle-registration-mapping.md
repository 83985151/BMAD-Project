---
title: '报名接入的活动生命周期最小映射'
type: 'feature'
created: '2026-11-10'
status: 'done'
route: 'oneshot'
baseline_commit: '07b615d052ae2e2827b97ed3e0471bcb913af011'
review_loop_iteration: 0
context: []
---
<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">
## Intent

C要求补齐活动状态映射供报名接入，用户已接受独立提案中的四个代码PENDING_REVIEW/REJECTED/PUBLISHED/CANCELLED。实现明确的状态代码及报名入口识别：仅PUBLISHED映射未取消、CANCELLED映射活动取消；待审核、驳回和所有未知/暂不支持代码停止报名处理。保持既有关闭、截止、社团停用、合法同轮重试和旧轮次规则；不增加草稿/结束入口或决定其转换，不实现活动创建/审核/取消写入口，也不写C的生产报名服务。
</frozen-after-approval>

## Implementation Notes

维护人：谭园园（角色B）。用户两次回复接受，允许实施已审最小映射；没有新的用户可感知规则选择或不可逆操作。基于本地origin/main建立feat/B-event-lifecycle，独立于社团功能提交及PR11。已有过渡record的构造器/code()/equals保持兼容，新增四个精确常量和cancelledForRegistration()，非PUBLISHED/CANCELLED抛出专用内部异常，保留原始code，不trim或大小写转换，不定义HTTP码。

只改event状态对象、新内部异常、新纯映射/与C纯策略组合测试及接入文档。C代码不改；没有迁移/数据库操作、界面或远程操作。测试精确及非规范代码、首次/重报、满额候补、关闭与截止及有效同轮只读返回、取消不回放成功。普通识别返回false仅代表已发布且未取消，不等于可新增；其余资格由C在真实事务组合。单位测试不冒称真实MySQL、生产写入或完整业务测试通过。用户本人接受并非A/C已共同确认；交付附供A/C核对的说明。


实际实现：EventLifecycle新增四个精确常量和cancelledForRegistration()，保留原record兼容；非发布/取消由EventRegistrationStateException阻止。完成18项映射、9项纯策略组合及67项C原策略针对性测试，共94项通过、无跳过。新增契约文档并同步活动锁说明、README、project-context；无数据库、迁移或C生产逻辑变更。独立内审完成前不标done；业务方案由用户接受，A/C团队核对仍待。


## Review Triage Log

| 来源 | 判定 | 核实与处理 |
| --- | --- | --- |
| blind-1 Q-11来源和旧待定句冲突 | medium / patch | 当前origin/main确有旧U5待定句；契约补PR11与0b3875f原文来源，C契约末尾和project-context追加替代说明，Q-12仍保留 |
| blind-2 停用和同轮重试顺序 | medium / patch | 单说禁止新报名可能被提前校验误用；显式写同轮有效/候补/已转正重试只读返回，再对新增/重报查社团启用；无生产服务新增 |
| blind-3 空值异常类型 | low / patch | null/空白在record构造已抛IllegalArgumentException，不是门禁专用异常；表格补构造与识别的区分，原有4项空值测试通过 |
| blind-4 运行证据缺来源 | low / patch | 初版摘要缺可对应执行的元数据；最终JSON补实际命令、XML时间/路径、完成时间、原始Maven输出及6文件SHA256 |
| blind-5 候补及不同键重试组合缺口 | medium / patch | 新组合最初只含有效原标识；扩展有效/候补/已转正乘同键/不同合法键6种，比较完整当前记录，保留轮次/版本/时间/队列序号；全部通过 |

最终验证为99项（18映射、14组合、67原策略），无失败/错误/跳过。人工复核门禁仅精确PUBLISHED/CANCELLED返回，未知代码停止；没有数据库、迁移、C生产逻辑或远程操作。所有本轮发现均作直接修正，没有新增延期项。规格done仅代表此项本地补充已完成，不改变活动/报名故事或PR11的团队状态。
